package com.lightwars.ar

import android.Manifest
import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.runtime.collectAsState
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
import com.lightwars.ar.network.NearbyConnectionsEngine
import com.lightwars.ar.network.NearbyPermissions
import com.lightwars.ar.network.PlayerPosePacket
import com.lightwars.ar.settings.SettingsRepository
import com.lightwars.ar.ui.ArArenaScreen
import com.lightwars.ar.ui.ArmoryScreen
import com.lightwars.ar.ui.HowToCalibrateScreen
import com.lightwars.ar.ui.HudLayoutEditorScreen
import com.lightwars.ar.ui.LanLobbyScreen
import com.lightwars.ar.ui.LobbyInitialTab
import com.lightwars.ar.ui.MainMenuScreen
import com.lightwars.ar.ui.SettingsScreen
import com.lightwars.ar.ui.SplashPermissionsScreen
import com.lightwars.ar.ui.theme.LightWarsTheme
import com.lightwars.ar.weapons.WeaponController
import com.lightwars.ar.weapons.WeaponId
import kotlin.math.atan2

private enum class AppDestination {
    SPLASH,
    MENU,
    LOBBY,
    ARMORY,
    CALIBRATE_GUIDE,
    SETTINGS,
    HUD_EDITOR,
    LIVE_AR,
    SIM_AR
}

/**
 * Landscape-locked host Activity wiring the complete navigation flow,
 * persistent SettingsRepository, hybrid BT+WiFi / LAN multiplayer, AR session, combat, drones, and synth audio.
 */
class MainActivity : ComponentActivity() {
    private var installRequested = false
    private lateinit var lanEngine: HybridLanEngine
    private lateinit var discoveryManager: LanDiscoveryManager
    private lateinit var nearbyEngine: NearbyConnectionsEngine
    private lateinit var soundEngine: SynthSoundEngine
    private lateinit var haptics: HapticsController
    private lateinit var settingsRepo: SettingsRepository

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        hideSystemBars()

        settingsRepo = SettingsRepository(applicationContext)
        val initialSettings = settingsRepo.current
        val arStatus = ArAvailabilityChecker.check(this)

        val arController = ARSessionController(applicationContext)
        val simController = NoArSimulationController()
        val weaponController = WeaponController()
        val combatController = CombatController(callsign = initialSettings.playerCallsign)
        val droneManager = DroneWaveManager()
        discoveryManager = LanDiscoveryManager(applicationContext)
        nearbyEngine = NearbyConnectionsEngine(applicationContext)
        lanEngine = HybridLanEngine(localPlayerNameInitial = initialSettings.playerCallsign)
        lanEngine.attachNearbyEngine(nearbyEngine)
        soundEngine = SynthSoundEngine(applicationContext)
        haptics = HapticsController(applicationContext, enabled = initialSettings.hapticsEnabled)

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
                val settings by settingsRepo.settings.collectAsState()
                var destination by remember { mutableStateOf(AppDestination.SPLASH) }
                var previousBeforeSettings by remember { mutableStateOf(AppDestination.MENU) }
                var previousBeforeHudEditor by remember { mutableStateOf(AppDestination.SETTINGS) }
                var lobbyTab by remember { mutableStateOf(LobbyInitialTab.HOST) }
                var defaultWeapon by remember { mutableStateOf(WeaponId.LIGHT_RIFLE) }

                var cameraGranted by remember { mutableStateOf(hasCameraPermission()) }
                var btWifiGranted by remember { mutableStateOf(NearbyPermissions.hasAllConnectionPermissions(this@MainActivity)) }

                val multiPermissionLauncher = rememberLauncherForActivityResult(
                    contract = ActivityResultContracts.RequestMultiplePermissions()
                ) { results ->
                    cameraGranted = results[Manifest.permission.CAMERA] == true || hasCameraPermission()
                    btWifiGranted = NearbyPermissions.hasAllConnectionPermissions(this@MainActivity)
                    arController.onCameraPermissionChanged(cameraGranted)
                }

                val launchArena: (Boolean) -> Unit = { forceSim ->
                    haptics.enabled = settings.hapticsEnabled
                    weaponController.selectWeapon(defaultWeapon)
                    if (!forceSim && cameraGranted && ensureArCoreReady()) {
                        destination = AppDestination.LIVE_AR
                    } else {
                        destination = AppDestination.SIM_AR
                    }
                }

                when (destination) {
                    AppDestination.SPLASH -> SplashPermissionsScreen(
                        cameraGranted = cameraGranted,
                        wifiReady = btWifiGranted,
                        arStatus = arStatus,
                        versionName = BuildConfig.VERSION_NAME,
                        onRequestPermissions = {
                            multiPermissionLauncher.launch(NearbyPermissions.requiredStartupPermissions())
                        },
                        onContinue = { destination = AppDestination.MENU }
                    )

                    AppDestination.MENU -> MainMenuScreen(
                        arStatus = arStatus,
                        settings = settings,
                        versionName = BuildConfig.VERSION_NAME,
                        onHostLan = {
                            lobbyTab = LobbyInitialTab.HOST
                            destination = AppDestination.LOBBY
                        },
                        onJoinLan = {
                            lobbyTab = LobbyInitialTab.JOIN
                            destination = AppDestination.LOBBY
                        },
                        onSoloWaves = {
                            lanEngine.startSoloDroneWaves(settings.playerCallsign)
                            droneManager.startWaves()
                            launchArena(false)
                        },
                        onOpenArmory = { destination = AppDestination.ARMORY },
                        onOpenCalibrateGuide = { destination = AppDestination.CALIBRATE_GUIDE },
                        onOpenSettings = {
                            previousBeforeSettings = AppDestination.MENU
                            destination = AppDestination.SETTINGS
                        }
                    )

                    AppDestination.LOBBY -> LanLobbyScreen(
                        lanEngine = lanEngine,
                        discoveryManager = discoveryManager,
                        nearbyEngine = nearbyEngine,
                        hasBtWifiPermissions = btWifiGranted,
                        onRequestBtWifiPermissions = {
                            multiPermissionLauncher.launch(NearbyPermissions.requiredConnectionPermissions())
                        },
                        defaultPlayerName = settings.playerCallsign,
                        initialTab = lobbyTab,
                        onBack = { destination = AppDestination.MENU },
                        onEnterArena = { useSim -> launchArena(useSim) }
                    )

                    AppDestination.ARMORY -> ArmoryScreen(
                        defaultWeapon = defaultWeapon,
                        onSelectDefault = { selected ->
                            defaultWeapon = selected
                            weaponController.selectWeapon(selected)
                        },
                        onBack = { destination = AppDestination.MENU }
                    )

                    AppDestination.CALIBRATE_GUIDE -> HowToCalibrateScreen(
                        onBack = { destination = AppDestination.MENU }
                    )

                    AppDestination.SETTINGS -> SettingsScreen(
                        settings = settings,
                        onUpdate = { transform ->
                            settingsRepo.update(transform)
                            haptics.enabled = settingsRepo.current.hapticsEnabled
                        },
                        onOpenHudEditor = {
                            previousBeforeHudEditor = AppDestination.SETTINGS
                            destination = AppDestination.HUD_EDITOR
                        },
                        onReset = {
                            settingsRepo.resetDefaults()
                            haptics.enabled = settingsRepo.current.hapticsEnabled
                        },
                        onBack = { destination = previousBeforeSettings }
                    )

                    AppDestination.HUD_EDITOR -> HudLayoutEditorScreen(
                        initialLayout = settings.hudLayout,
                        initialLeftHanded = settings.leftHandedHud,
                        globalHudOpacity = settings.clampedHudOpacity(),
                        onSave = { savedLayout, leftHanded ->
                            settingsRepo.update {
                                it.copy(hudLayout = savedLayout, leftHandedHud = leftHanded)
                            }
                            destination = previousBeforeHudEditor
                        },
                        onCancel = { destination = previousBeforeHudEditor }
                    )

                    AppDestination.LIVE_AR -> ArArenaScreen(
                        mode = ArMode.LIVE_AR,
                        settings = settings,
                        arController = arController,
                        simController = simController,
                        lanEngine = lanEngine,
                        weaponController = weaponController,
                        combatController = combatController,
                        droneManager = droneManager,
                        soundEngine = soundEngine,
                        haptics = haptics,
                        onOpenSettings = {
                            previousBeforeSettings = AppDestination.LIVE_AR
                            destination = AppDestination.SETTINGS
                        },
                        onOpenHudEditor = {
                            previousBeforeHudEditor = AppDestination.LIVE_AR
                            destination = AppDestination.HUD_EDITOR
                        },
                        onReturnToLobby = { destination = AppDestination.LOBBY },
                        onExitToMenu = { destination = AppDestination.MENU }
                    )

                    AppDestination.SIM_AR -> ArArenaScreen(
                        mode = ArMode.SIMULATION_NO_AR,
                        settings = settings,
                        arController = arController,
                        simController = simController,
                        lanEngine = lanEngine,
                        weaponController = weaponController,
                        combatController = combatController,
                        droneManager = droneManager,
                        soundEngine = soundEngine,
                        haptics = haptics,
                        onOpenSettings = {
                            previousBeforeSettings = AppDestination.SIM_AR
                            destination = AppDestination.SETTINGS
                        },
                        onOpenHudEditor = {
                            previousBeforeHudEditor = AppDestination.SIM_AR
                            destination = AppDestination.HUD_EDITOR
                        },
                        onReturnToLobby = { destination = AppDestination.LOBBY },
                        onExitToMenu = { destination = AppDestination.MENU }
                    )
                }
            }
        }
    }

    override fun onDestroy() {
        discoveryManager.release()
        nearbyEngine.release()
        lanEngine.release()
        soundEngine.release()
        super.onDestroy()
    }

    private fun hasCameraPermission(): Boolean =
        ContextCompat.checkSelfPermission(this, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED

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
