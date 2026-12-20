package util

import okhttp3.ConnectionPool
import okhttp3.OkHttpClient

/** Clients for the download site share sockets only. Each service owns its dispatch and retry policy. */
object SiteHttp {
    private val pool = ConnectionPool()

    fun builder(): OkHttpClient.Builder = OkHttpClient.Builder().connectionPool(pool)
}
