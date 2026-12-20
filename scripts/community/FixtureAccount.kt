package com.nekolaska.calabiyau

import android.app.Activity
import android.content.Intent
import android.net.ConnectivityManager
import android.webkit.CookieManager
import com.nekolaska.calabiyau.core.wiki.WikiAuthHelper

// This source is copied into a disposable build only.
internal fun Activity.selectFixtureAccount(intent: Intent) {
    check(BuildConfig.DEBUG && packageName.endsWith(".acceptance"))
    check(getSystemService(ConnectivityManager::class.java).activeNetwork == null) {
        "Disconnect the isolated emulator before running the fixture"
    }
    val cookie = when (val actor = intent.getStringExtra("actor") ?: return) {
        "Alice", "Bob" -> "fixture=$actor"
        "guest" -> "fixture=; Max-Age=0"
        else -> error("Unknown fixture")
    }
    CookieManager.getInstance().apply {
        setCookie("http://127.0.0.1:18796", "$cookie; Path=/")
        flush()
    }
    WikiAuthHelper.refreshCookies()
}
