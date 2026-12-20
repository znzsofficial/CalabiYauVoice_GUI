// Used only in the isolated checkout prepared by prepare.py. The board itself is production code.
package com.nekolaska.calabiyau

import android.content.Intent
import android.os.Bundle
import android.webkit.CookieManager
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import com.nekolaska.calabiyau.core.cache.OfflineCache
import com.nekolaska.calabiyau.core.navigation.MessageBoardScreen
import com.nekolaska.calabiyau.core.preferences.AppPrefs
import com.nekolaska.calabiyau.core.ui.AppTheme
import com.nekolaska.calabiyau.core.ui.LocalSnackbarHostState

class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        installSplashScreen()
        super.onCreate(savedInstanceState)
        check(BuildConfig.DEBUG && packageName.endsWith(".acceptance"))
        enableEdgeToEdge()
        AppPrefs.init(this)
        OfflineCache.init(this)
        intent.getStringExtra("theme")?.let {
            AppPrefs.themeMode = if (it == "light") AppPrefs.THEME_LIGHT else AppPrefs.THEME_DARK
            AppPrefs.amoledDark = it == "amoled"
        }
        if (savedInstanceState == null) selectAccount(intent)
        setContent {
            AppTheme {
                val host = remember { SnackbarHostState() }
                CompositionLocalProvider(LocalSnackbarHostState provides host) {
                    Box(Modifier.fillMaxSize()) {
                        MessageBoardScreen { finish() }
                        SnackbarHost(host, Modifier.align(Alignment.BottomCenter))
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        selectAccount(intent)
    }

    private fun selectAccount(intent: Intent) {
        val actor = intent.getStringExtra("actor") ?: return
        val cookie = when (actor) {
            "Alice", "Bob" -> "fixture=$actor"
            "guest" -> "fixture=; Max-Age=0"
            else -> error("Unknown fixture")
        }
        CookieManager.getInstance().apply {
            setCookie("http://127.0.0.1:18796", "$cookie; Path=/")
            flush()
        }
    }
}
