package com.lightwars.ar

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import com.lightwars.ar.ar.ArAvailabilityChecker
import com.lightwars.ar.settings.GameSettings
import com.lightwars.ar.ui.StarterHomeScreen
import com.lightwars.ar.ui.theme.LightWarsTheme

/**
 * Starter host Activity for LightWars AR Offline.
 * Displays real ARCore availability status and modular package architecture readiness.
 */
class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()

        val arStatus = ArAvailabilityChecker.check(this)
        val settings = GameSettings()

        setContent {
            LightWarsTheme {
                StarterHomeScreen(
                    arStatus = arStatus,
                    settings = settings,
                    versionName = BuildConfig.VERSION_NAME
                )
            }
        }
    }
}
