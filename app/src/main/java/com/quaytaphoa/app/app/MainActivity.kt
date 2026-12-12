package com.quaytaphoa.app.app

import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import com.quaytaphoa.app.designsystem.QuayTapHoaTheme
import com.quaytaphoa.app.navigation.AppRoot

class MainActivity : ComponentActivity() {
    private var deepLinkShopId by mutableStateOf<String?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        deepLinkShopId = intent?.data?.getQueryParameter("shopId")
        val container = (application as QuayTapHoaApp).container
        setContent {
            val themeMode by container.prefs.themeMode.collectAsState(initial = "system")
            QuayTapHoaTheme(themeMode = themeMode) {
                Surface(modifier = Modifier.fillMaxSize()) {
                    AppRoot(container = container, deepLinkShopId = deepLinkShopId)
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        deepLinkShopId = intent.data?.getQueryParameter("shopId")
    }
}
