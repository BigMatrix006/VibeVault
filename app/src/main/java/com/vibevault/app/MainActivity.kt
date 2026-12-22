package com.vibevault.app

import android.os.Build
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.vibevault.app.ui.VibeVaultApp
import com.vibevault.app.ui.theme.VibeVaultTheme

class MainActivity : ComponentActivity() {
    override fun onResume() {
        super.onResume()
        // Re-check owned Play subscriptions on every resume (purchases can complete outside the app).
        runCatching {
            val billing = (application as VibeVaultApplication).container.playBillingManager
            billing.start()
            billing.refreshPurchases()
        }
    }

    override fun onDestroy() {
        // Release native offline playback resources when the app task is really finishing
        // (never on configuration-driven recreation, so playback survives rotation).
        if (isFinishing) {
            runCatching { (application as VibeVaultApplication).container.playbackController.release() }
        }
        super.onDestroy()
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT)
        )
        // Draw edge-to-edge into the display cutout on the short edges, so landscape ("side playing")
        // full-screen video reaches the camera cutout side instead of leaving a black side bar.
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            window.attributes = window.attributes.apply {
                layoutInDisplayCutoutMode =
                    WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
            }
        }
        val container = (application as VibeVaultApplication).container
        setContent {
            VibeVaultTheme {
                VibeVaultApp(container = container)
            }
        }
    }
}
