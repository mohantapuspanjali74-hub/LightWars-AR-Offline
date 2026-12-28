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
import com.lightwars.ar.ai.DroneWaveManager
import com.lightwars.ar.ar.ARSessionController
import com.lightwars.ar.ar.ArAvailabilityChecker
import com.lightwars.ar.ar.ArMode
import com.lightwars.ar.ar.NoArSimulationController
import com.lightwars.ar.audio.SynthSoundEngine
import com.lightwars.ar.combat.CombatController
import com.lightwars.ar.combat.HapticsController
import com.lightwars.ar.network.HybridLanEngine
import com.lightwars.ar.network.LanDiscoveryManager
import com.lightwars.ar.network.PlayerPosePacket
import com.lightwars.ar.settings.GameSettings
import com.lightwars.ar.ui.ArArenaScreen
import com.lightwars.ar.ui.LanLobbyScreen
import com.lightwars.ar.ui.StarterHomeScreen
import com.lightwars.ar.ui.theme.LightWarsTheme
import com.lightwars.ar.weapons.WeaponController
import kotlin.math.atan2

private enum class AppDestination { MENU, LOBBY, LIVE_AR, SIM_AR }

/**
 * Landscape-locked host Activity for LightWars AR Offline.
 * Coordinates AR session, offline LAN engine, weapons, combat, AI drones, haptics, and synth audio.
 */
class MainActivity : ComponentActivity() {
    private var installRequested = false
    private lateinit var lanEngine: HybridLanEngine
    private lateinit var discoveryManager: LanDiscoveryManager
    private lateinit var soundEngine: SynthSoundEngine
    private lateinit var haptics: HapticsController

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        hideSystemBars()

        val arStatus = ArAvailabilityChecker.check(this)
        val settings = GameSettings()
        val arController = ARSessionController(applicationContext)
        val simController = NoArSimulationController()
        val weaponController = WeaponController()
        val combatController = CombatController(callsign = settings.playerCallsign)
        val droneManager = DroneWaveManager()
        discoveryManager = LanDiscoveryManager(applicationContext)
        lanEngine = HybridLanEngine(localPlayerNameInitial = settings.playerCallsign)
        soundEngine = SynthSoundEngine(applicationContext)
        haptics = HapticsController(applicationContext, enabled = settings.hapticsEnabled)

        lanEngine.setPoseProvider {
            val arPose = arController.uiState.value.cameraPoseShared
            val simPose = simController.uiState.value.cameraPoseShared
            val pose = if (arController.uiState.value.isSessionActive) arPose else simPose
            val yaw = atan2(-pose.forward.x, -pose.forward.z)
            val pitch = atan2(pose.forward.y, 1f)
            PlayerPosePacket(
                playerId = lanEngine.localPlayerId,
                position = pose.position,
                yawRadians = yaw,
                pitchRadians = pitch,
                isFiring = false
            )
        }

        setContent {
            LightWarsTheme {
                var destination by remember { mutableStateOf(AppDestination.MENU) }
                var cameraNotice by remember { mutableStateOf<String?>(null) }

                val permissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestPermission()
                ) { granted ->
                    arController.onCameraPermissionChanged(granted)
                    if (granted) {
                        cameraNotice = null
                        if (ensureArCoreReady()) {
                            destination = AppDestination.LIVE_AR
                        } else {
                            cameraNotice = "ARCore not installed yet — switched to No-AR Simulation."
                            destination = AppDestination.SIM_AR
                        }
                    } else {
                        cameraNotice = "Camera permission denied — use No-AR Simulation Mode or grant access."
                    }
                }

                val launchLiveAr: () -> Unit = {
                    val granted = ContextCompat.checkSelfPermission(
                        this@MainActivity,
                        Manifest.permission.CAMERA
                    ) == PackageManager.PERMISSION_GRANTED
                    if (granted) {
                        arController.onCameraPermissionChanged(true)
                        if (ensureArCoreReady()) {
                            cameraNotice = null
                            destination = AppDestination.LIVE_AR
                        } else {
                            cameraNotice = "ARCore unavailable — running No-AR Simulation Mode."
                            destination = AppDestination.SIM_AR
                        }
                    } else {
                        permissionLauncher.launch(Manifest.permission.CAMERA)
                    }
                }

                when (destination) {
                    AppDestination.MENU -> StarterHomeScreen(
                        arStatus = arStatus,
                        settings = settings,
                        versionName = BuildConfig.VERSION_NAME,
                        cameraNotice = cameraNotice,
                        onEnterLiveAr = launchLiveAr,
                        onEnterSimulation = {
                            cameraNotice = null
                            destination = AppDestination.SIM_AR
                        },
                        onOpenLobby = {
                            cameraNotice = null
                            destination = AppDestination.LOBBY
                        }
                    )

                    AppDestination.LOBBY -> LanLobbyScreen(
                        lanEngine = lanEngine,
                        discoveryManager = discoveryManager,
                        defaultPlayerName = settings.playerCallsign,
                        onBack = { destination = AppDestination.MENU },
                        onEnterArena = { useSim ->
                            if (useSim) destination = AppDestination.SIM_AR else launchLiveAr()
                        }
                    )

                    AppDestination.LIVE_AR -> ArArenaScreen(
                        mode = ArMode.LIVE_AR,
                        arController = arController,
                        simController = simController,
                        lanEngine = lanEngine,
                        weaponController = weaponController,
                        combatController = combatController,
                        droneManager = droneManager,
                        soundEngine = soundEngine,
                        haptics = haptics,
                        onExit = { destination = AppDestination.MENU }
                    )

                    AppDestination.SIM_AR -> ArArenaScreen(
                        mode = ArMode.SIMULATION_NO_AR,
                        arController = arController,
                        simController = simController,
                        lanEngine = lanEngine,
                        weaponController = weaponController,
                        combatController = combatController,
                        droneManager = droneManager,
                        soundEngine = soundEngine,
                        haptics = haptics,
                        onExit = { destination = AppDestination.MENU }
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        discoveryManager.stopAll()
        lanEngine.stop()
        lanEngine.matchManager.release()
        soundEngine.release()
        super.onDestroy()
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
