package com.turbolyon.app

import android.Manifest
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Home
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.turbolyon.app.ui.TurboViewModel
import com.turbolyon.app.ui.components.GlassBackground
import com.turbolyon.app.ui.components.GlassBottomDock
import com.turbolyon.app.ui.screens.HomeScreen
import com.turbolyon.app.ui.screens.MonitorScreen
import com.turbolyon.app.ui.screens.OnboardingScreen
import com.turbolyon.app.ui.screens.SettingsScreen
import com.turbolyon.app.ui.theme.TurboLyonTheme

class MainActivity : ComponentActivity() {

    private var onPermissionResult: (() -> Unit)? = null
    private var openDockPickerRequested = androidx.compose.runtime.mutableStateOf(false)

    private val notifPermissionLauncher =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) {
            onPermissionResult?.invoke()
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        if (intent?.getBooleanExtra(EXTRA_OPEN_DOCK_PICKER, false) == true) {
            openDockPickerRequested.value = true
        }

        setContent {
            TurboLyonTheme {
                TurboLyonRoot(
                    openDockPickerFlag = openDockPickerRequested.value,
                    onConsumeOpenDockPicker = { openDockPickerRequested.value = false },
                    onRequestNotifications = { callback ->
                        onPermissionResult = callback
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                            notifPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            callback()
                        }
                    }
                )
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        if (intent.getBooleanExtra(EXTRA_OPEN_DOCK_PICKER, false)) {
            openDockPickerRequested.value = true
        }
    }

    companion object {
        const val EXTRA_OPEN_DOCK_PICKER = "extra_open_dock_picker"
    }
}

@Composable
private fun TurboLyonRoot(
    openDockPickerFlag: Boolean,
    onConsumeOpenDockPicker: () -> Unit,
    onRequestNotifications: (() -> Unit) -> Unit,
    vm: TurboViewModel = viewModel()
) {
    val lifecycleOwner = LocalLifecycleOwner.current
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                vm.refreshPermissions()
                vm.refreshGames()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val telemetry by vm.telemetry.collectAsStateWithLifecycle()
    val pingHistory by vm.pingHistory.collectAsStateWithLifecycle()
    val speedHistory by vm.speedHistory.collectAsStateWithLifecycle()
    val tempHistory by vm.tempHistory.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val sessions by vm.sessions.collectAsStateWithLifecycle()
    val games by vm.games.collectAsStateWithLifecycle()
    val allApps by vm.allApps.collectAsStateWithLifecycle()
    val floatingDockPkgs by vm.floatingDockPkgs.collectAsStateWithLifecycle()
    val permissions by vm.permissions.collectAsStateWithLifecycle()
    val turboActive by vm.turboActive.collectAsStateWithLifecycle()

    var selectedTab by rememberSaveable { mutableIntStateOf(0) }

    androidx.compose.runtime.LaunchedEffect(openDockPickerFlag) {
        if (openDockPickerFlag) {
            selectedTab = 2
        }
    }

    val dockItems = listOf(
        Triple("Hub", Icons.Rounded.Home, 0),
        Triple("Monitor", Icons.Rounded.Speed, 1),
        Triple("Settings", Icons.Rounded.Settings, 2)
    )

    GlassBackground {
        if (!settings.onboardingDone) {
            OnboardingScreen(
                permissions = permissions,
                onRequestNotifications = {
                    onRequestNotifications { vm.refreshPermissions() }
                },
                onComplete = {
                    vm.updateSettings { it.copy(onboardingDone = true) }
                }
            )
        } else {
            val density = LocalDensity.current
            var dockHeightDp by remember { mutableStateOf(88.dp) }
            val navBottomDp = WindowInsets.navigationBars.asPaddingValues().calculateBottomPadding()
            val safeBottomContentPadding = dockHeightDp + navBottomDp + 24.dp

            Box(modifier = Modifier.fillMaxSize()) {
                AnimatedContent(
                    targetState = selectedTab,
                    transitionSpec = {
                        val direction = if (targetState > initialState) 1 else -1
                        (fadeIn(tween(260, easing = FastOutSlowInEasing)) +
                            slideInHorizontally(tween(280, easing = FastOutSlowInEasing)) { it / 6 * direction } +
                            scaleIn(initialScale = 0.96f, animationSpec = tween(260))) togetherWith
                            (fadeOut(tween(180)) +
                                slideOutHorizontally(tween(240, easing = FastOutSlowInEasing)) { -it / 8 * direction })
                    },
                    label = "tabSlideTransition"
                ) { tab ->
                    when (tab) {
                        0 -> HomeScreen(
                            telemetry = telemetry,
                            settings = settings,
                            games = games,
                            allApps = allApps,
                            turboActive = turboActive,
                            bottomContentPadding = safeBottomContentPadding,
                            onToggleTurbo = vm::toggleManualTurbo,
                            onSelectDefaultProfile = { profile ->
                                vm.updateSettings { it.copy(defaultProfile = profile) }
                            },
                            onSelectGameProfile = vm::setGameProfile,
                            onLaunchGame = vm::launchGame,
                            onTogglePin = vm::togglePin,
                            onOpenAppPicker = vm::loadAllAppsForPicker,
                            onToggleCustomApp = vm::toggleCustomGame
                        )
                        1 -> MonitorScreen(
                            telemetry = telemetry,
                            pingHistory = pingHistory,
                            speedHistory = speedHistory,
                            tempHistory = tempHistory,
                            sessions = sessions,
                            bottomContentPadding = safeBottomContentPadding,
                            onClearSessions = vm::clearSessions
                        )
                        else -> SettingsScreen(
                            settings = settings,
                            permissions = permissions,
                            allApps = allApps,
                            floatingDockPkgs = floatingDockPkgs,
                            openDockPickerOnStart = openDockPickerFlag,
                            bottomContentPadding = safeBottomContentPadding,
                            onConsumeOpenDockPicker = onConsumeOpenDockPicker,
                            onLoadAllApps = vm::loadAllAppsForPicker,
                            onToggleDockApp = vm::toggleFloatingDockApp,
                            onUpdateSettings = vm::updateSettings
                        )
                    }
                }

                GlassBottomDock(
                    items = dockItems,
                    selectedIndex = selectedTab,
                    onSelect = { selectedTab = it },
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .navigationBarsPadding()
                        .padding(horizontal = 24.dp, vertical = 14.dp)
                        .onSizeChanged { size ->
                            val measured = with(density) { size.height.toDp() }
                            if (measured > 0.dp) {
                                dockHeightDp = measured + 14.dp
                            }
                        }
                        .fillMaxWidth()
                )
            }
        }
    }
}
