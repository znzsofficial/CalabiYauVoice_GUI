package com.nekolaska.calabiyau.core.network

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map

/**
 * 网络连通性监测工具。
 * 提供实时网络状态 Flow 和快速同步检查方法。
 */
object NetworkMonitor {

    internal enum class Route {
        NONE, UNVALIDATED, VALIDATED;

        fun networkFirst(forceRefresh: Boolean) = this == VALIDATED || (forceRefresh && this == UNVALIDATED)
    }

    private fun NetworkCapabilities.route() = when {
        !hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) -> Route.NONE
        hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED) -> Route.VALIDATED
        else -> Route.UNVALIDATED
    }

    internal fun defaultRoute(context: Context): Route {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val network = cm.activeNetwork ?: return Route.NONE
        // Capabilities may not be available yet immediately after the default network changes.
        return cm.getNetworkCapabilities(network)?.route() ?: Route.UNVALIDATED
    }

    /**
     * 同步检查当前是否有网络连接。
     */
    fun isNetworkAvailable(context: Context): Boolean {
        return defaultRoute(context) == Route.VALIDATED
    }

    /**
     * 观察网络连接状态变化，返回 Flow<Boolean>。
     * true = 已连接，false = 未连接。
     */
    fun observeNetworkState(context: Context): Flow<Boolean> = observeRoutes(context, reportHandover = true)
        .map { it == Route.VALIDATED }.distinctUntilChanged().conflate()

    // A restored Internet route can reach the public Wiki even if Android's validation probe cannot.
    internal fun observeReadRoute(context: Context): Flow<Route> = observeRoutes(context, reportHandover = false)

    private fun observeRoutes(context: Context, reportHandover: Boolean): Flow<Route> = callbackFlow {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager

        // 发送初始状态
        trySend(defaultRoute(context))
        val state = DefaultNetworkState<Network>()

        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                val validated = state.available(network)
                // A handover is not a disconnect. Wait for capabilities on the new route.
                if (reportHandover && !validated) trySend(Route.UNVALIDATED)
            }

            override fun onLost(network: Network) {
                state.lost(network)?.let { trySend(Route.NONE) }
            }

            override fun onCapabilitiesChanged(
                network: Network,
                networkCapabilities: NetworkCapabilities
            ) {
                val route = networkCapabilities.route()
                state.capabilities(network, route == Route.VALIDATED)?.let { trySend(route) }
            }
        }

        cm.registerDefaultNetworkCallback(callback)

        awaitClose {
            cm.unregisterNetworkCallback(callback)
        }
    }.distinctUntilChanged()
}
