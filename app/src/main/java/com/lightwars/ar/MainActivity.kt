package com.lightwars.ar

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.google.ar.core.ArCoreApk
import com.lightwars.ar.ar.ARSessionController
import com.lightwars.ar.ar.ArAvailabilityChecker
import com.lightwars.ar.ar.ArMode
import com.lightwars.ar.ar.NoArSimulationController
import com.lightwars.ar.settings.GameSettings
import com.lightwars.ar.ui.ArArenaScreen
import com.lightwars.ar.ui.StarterHomeScreen
import com.lightwars.ar.ui.theme.LightWarsTheme

/**
 * Landscape-locked host Activity for LightWars AR Offline.
 * Handles runtime CAMERA permission, optional ARCore install check, and No-AR simulation fallback.
 */
class MainActivity : ComponentActivity() {
    private var installRequested = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        hideSystemBars()

        val arStatus = ArAvailabilityChecker.check(this)
        val settings = GameSettings()
        val arController = ARSessionController(applicationContext)
        val simController = NoArSimulationController()

        setContent {
            LightWarsTheme {
                var currentMode by remember { mutableStateOf(ArMode.MENU) }
                var cameraNotice by remember { mutableStateOf<String?>(null) }

                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { granted ->
                    arController.onCameraPermissionChanged(granted)
                    if (granted) {
                        cameraNotice = null
                        if (ensureArCoreReady()) {
                            currentMode = ArMode.LIVE_AR
                        } else {
                            cameraNotice = "ARCore not installed yet — switched to No-AR Simulation."
                            currentMode = ArMode.SIMULATION_NO_AR
                        }
                    } else {
                        cameraNotice = "Camera permission denied — use No-AR Simulation Mode or grant access."
                    }
                }

                when (currentMode) {
                    ArMode.MENU -> StarterHomeScreen(
                        arStatus = arStatus,
                        settings = settings,
                        versionName = BuildConfig.VERSION_NAME,
                        cameraNotice = cameraNotice,
                        onEnterLiveAr = {
                            val granted = ContextCompat.checkSelfPermission(
                                this@MainActivity,
                                Manifest.permission.CAMERA
                            ) == PackageManager.PERMISSION_GRANTED
                            if (granted) {
                                arController.onCameraPermissionChanged(true)
                                if (ensureArCoreReady()) {
                                    cameraNotice = null
                                    currentMode = ArMode.LIVE_AR
                                } else {
                                    cameraNotice = "ARCore unavailable — running No-AR Simulation Mode."
                                    currentMode = ArMode.SIMULATION_NO_AR
                                }
                            } else {
                                permissionLauncher.launch(Manifest.permission.CAMERA)
                            }
                        },
                        onEnterSimulation = {
                            cameraNotice = null
                            currentMode = ArMode.SIMULATION_NO_AR
                        }
                    )

                    ArMode.LIVE_AR,
                    ArMode.SIMULATION_NO_AR -> ArArenaScreen(
                        mode = currentMode,
                        arController = arController,
                        simController = simController,
                        onExit = { currentMode = ArMode.MENU }
                    )
                }
            }
        }
    }

    private fun ensureArCoreReady(): Boolean {
        return try {
            when (ArCoreApk.getInstance().requestInstall(this, !installRequested)) {
                ArCoreApk.InstallStatus.INSTALLED -> true
                ArCoreApk.InstallStatus.INSTALL_REQUESTED -> {
                    installRequested = true
                    false
                }
            }
        } catch (_: Throwable) {
            false
        }
    }

    private fun hideSystemBars() {
        val controller = WindowCompat.getInsetsController(window, window.decorView)
        controller.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        controller.hide(WindowInsetsCompat.Type.systemBars())
    }
}
