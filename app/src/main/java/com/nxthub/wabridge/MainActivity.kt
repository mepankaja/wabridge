package com.nxthub.wabridge

import com.nxthub.wabridge.presentation.components.GlassBackground
import androidx.compose.ui.Modifier
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Box
import android.content.Intent
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.nxthub.wabridge.data.database.entities.AppSettings
import com.nxthub.wabridge.navigation.AppRoot
import com.nxthub.wabridge.presentation.settings.LoginScreen
import com.nxthub.wabridge.presentation.theme.WABridgeTheme
import com.nxthub.wabridge.utils.AuthManager

class MainActivity : ComponentActivity() {
    private val launchCampaign = mutableStateOf<Long?>(null)

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        handleIntent(intent)
        val app = application as WABridgeApp
        setContent {
            val settings by app.repository.settings.collectAsStateWithLifecycle(initialValue = AppSettings())
            var signedIn by remember { mutableStateOf(AuthManager.isSignedIn(this@MainActivity)) }
            WABridgeTheme(settings.themePref) {
                Box(Modifier.fillMaxSize()) {
                    GlassBackground()
                    if (signedIn) {
                        AppRoot(
                            launchCampaign = launchCampaign.value,
                            onLaunchConsumed = { launchCampaign.value = null },
                            onLogout = { signedIn = false }
                        )
                    } else {
                        LoginScreen(onSignedIn = { signedIn = true })
                    }
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        val id = intent?.getLongExtra(EXTRA_CAMPAIGN, -1L) ?: -1L
        if (id > 0) launchCampaign.value = id
    }

    companion object {
        const val EXTRA_CAMPAIGN = "campaignId"
    }
}
