package com.momentiko.app

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.momentiko.core.data.db.IndexJobDao
import com.momentiko.core.data.prefs.UserPreferencesRepository
import com.momentiko.core.ui.components.MomentikoBottomBar
import com.momentiko.core.ui.components.TopDestination
import com.momentiko.core.ui.theme.MomentikoColors
import com.momentiko.core.ui.theme.MomentikoTheme
import com.momentiko.feature.onboarding.ChooseFoldersScreen
import com.momentiko.feature.onboarding.MediaAccessLevel
import com.momentiko.feature.onboarding.WelcomeScreen
import com.momentiko.feature.onboarding.currentMediaAccessLevel
import com.momentiko.feature.player.PlayerScreen
import com.momentiko.feature.processing.ProcessingScreen
import com.momentiko.feature.processing.ProcessingScheduler
import com.momentiko.feature.processing.SpeedCheckScreen
import com.momentiko.feature.search.SearchScreen
import com.momentiko.feature.settings.SettingsScreen
import com.momentiko.feature.settings.UnlockScreen
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var preferencesRepository: UserPreferencesRepository
    @Inject lateinit var indexJobDao: IndexJobDao
    @Inject lateinit var processingScheduler: ProcessingScheduler

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MomentikoTheme {
                MomentikoRoot(
                    preferencesRepository = preferencesRepository,
                    indexJobDao = indexJobDao,
                    processingScheduler = processingScheduler,
                )
            }
        }
    }
}

private object Routes {
    const val WELCOME = "welcome"
    const val FOLDERS = "folders"
    const val SEARCH = "search"
    const val PROCESSING = "processing"
    const val SETTINGS = "settings"
    const val UNLOCK = "unlock"
    const val SPEED_CHECK = "speed_check"
    const val PLAYER = "player/{mediaId}?startMs={startMs}&query={query}"

    fun player(mediaId: Long, startMs: Long, query: String): String =
        "player/$mediaId?startMs=$startMs&query=${Uri.encode(query)}"
}

@Composable
private fun MomentikoRoot(
    preferencesRepository: UserPreferencesRepository,
    indexJobDao: IndexJobDao,
    processingScheduler: ProcessingScheduler,
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val settings by preferencesRepository.settingsFlow.collectAsStateWithLifecycle(initialValue = null)
    val pendingCount by indexJobDao.observePendingCount().collectAsStateWithLifecycle(initialValue = 0)
    var isPartialAccess by remember {
        mutableStateOf(currentMediaAccessLevel(context) == MediaAccessLevel.PARTIAL)
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ ->
        // Processing continues even if notification permission is refused.
        processingScheduler.enqueueDiscoveryAndProcessing(overrideCharging = true, chargeOnlyVideos = false)
    }

    val startProcessNow: () -> Unit = {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                context,
                Manifest.permission.POST_NOTIFICATIONS,
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            } else {
                processingScheduler.enqueueDiscoveryAndProcessing(overrideCharging = true, chargeOnlyVideos = false)
            }
        } else {
            processingScheduler.enqueueDiscoveryAndProcessing(overrideCharging = true, chargeOnlyVideos = false)
        }
    }

    val loadedSettings = settings ?: return Box(modifier = Modifier.fillMaxSize())
    val startDestination = if (
        loadedSettings.onboardingComplete && currentMediaAccessLevel(context) != MediaAccessLevel.NONE
    ) {
        Routes.SEARCH
    } else {
        Routes.WELCOME
    }

    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route ?: startDestination
    val showBottomBar = currentRoute in setOf(Routes.SEARCH, Routes.PROCESSING, Routes.SETTINGS)

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .windowInsetsPadding(WindowInsets.safeDrawing),
        containerColor = MomentikoColors.Ground,
        bottomBar = {
            if (showBottomBar) {
                MomentikoBottomBar(
                    currentRoute = currentRoute,
                    pendingCount = pendingCount,
                    onSelect = { dest ->
                        val target = when (dest) {
                            TopDestination.SEARCH -> Routes.SEARCH
                            TopDestination.PROCESSING -> Routes.PROCESSING
                            TopDestination.SETTINGS -> Routes.SETTINGS
                        }
                        if (target != currentRoute) {
                            navController.navigate(target) {
                                popUpTo(Routes.SEARCH) { saveState = true }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    },
                )
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = startDestination,
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            composable(Routes.WELCOME) {
                WelcomeScreen(
                    onContinue = { level ->
                        isPartialAccess = level == MediaAccessLevel.PARTIAL
                        navController.navigate(Routes.FOLDERS)
                    },
                )
            }

            composable(Routes.FOLDERS) {
                ChooseFoldersScreen(
                    isPartialAccess = isPartialAccess,
                    onFinished = { processNow ->
                        processingScheduler.enqueueImageOnlyQuickPass()
                        if (processNow) {
                            startProcessNow()
                        } else {
                            processingScheduler.enqueueDiscoveryAndProcessing(
                                overrideCharging = false,
                                chargeOnlyVideos = true,
                            )
                        }
                        navController.navigate(Routes.SEARCH) {
                            popUpTo(0) { inclusive = true }
                        }
                    },
                )
            }

            composable(Routes.SEARCH) {
                SearchScreen(
                    onOpenPlayer = { mediaId, startMs, query ->
                        navController.navigate(Routes.player(mediaId, startMs, query))
                    },
                    onOpenProcessing = {
                        navController.navigate(Routes.PROCESSING) {
                            launchSingleTop = true
                        }
                    },
                    onProcessNow = startProcessNow,
                    onOpenUnlock = { navController.navigate(Routes.UNLOCK) },
                    onOpenLink = { url ->
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }
                    },
                )
            }

            composable(Routes.PROCESSING) {
                ProcessingScreen(
                    onOpenUnlock = { navController.navigate(Routes.UNLOCK) },
                    onOpenSpeedCheck = if (BuildConfig.DEBUG) {
                        { navController.navigate(Routes.SPEED_CHECK) }
                    } else {
                        null
                    },
                )
            }

            composable(Routes.SETTINGS) {
                SettingsScreen(
                    onOpenFolders = { navController.navigate(Routes.FOLDERS) },
                    onOpenUnlock = { navController.navigate(Routes.UNLOCK) },
                )
            }

            composable(Routes.UNLOCK) {
                UnlockScreen(onBack = { navController.popBackStack() })
            }

            if (BuildConfig.DEBUG) {
                composable(Routes.SPEED_CHECK) {
                    SpeedCheckScreen(onBack = { navController.popBackStack() })
                }
            }

            composable(
                route = Routes.PLAYER,
                arguments = listOf(
                    navArgument("mediaId") { type = NavType.LongType },
                    navArgument("startMs") {
                        type = NavType.LongType
                        defaultValue = 0L
                    },
                    navArgument("query") {
                        type = NavType.StringType
                        defaultValue = ""
                    },
                ),
            ) { entry ->
                val mediaId = entry.arguments?.getLong("mediaId") ?: return@composable
                val startMs = entry.arguments?.getLong("startMs") ?: 0L
                val query = entry.arguments?.getString("query") ?: ""
                PlayerScreen(
                    mediaId = mediaId,
                    startMs = startMs,
                    query = query,
                    onBack = { navController.popBackStack() },
                )
            }
        }
    }
}
