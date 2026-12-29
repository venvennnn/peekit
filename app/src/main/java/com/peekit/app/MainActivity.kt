package com.peekit.app

import android.Manifest
import android.app.Activity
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
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Scaffold
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.peekit.core.data.db.IndexJobDao
import com.peekit.core.data.prefs.ENGINE_VERSION
import com.peekit.core.data.prefs.UserPreferencesRepository
import com.peekit.core.ui.components.PeekitBottomBar
import com.peekit.core.ui.components.TopDestination
import com.peekit.core.ui.theme.PeekitColors
import com.peekit.core.ui.theme.PeekitTheme
import com.peekit.feature.onboarding.ChooseFoldersScreen
import com.peekit.feature.onboarding.MediaAccessLevel
import com.peekit.feature.onboarding.WelcomeScreen
import com.peekit.feature.onboarding.currentMediaAccessLevel
import com.peekit.feature.player.PlayerScreen
import com.peekit.feature.processing.ProcessingScheduler
import com.peekit.feature.processing.ProcessingScreen
import com.peekit.feature.processing.SpeedCheckScreen
import com.peekit.feature.search.SearchScreen
import com.peekit.feature.settings.SettingsScreen
import com.peekit.feature.year.YearLook
import com.peekit.feature.year.YearScreen
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject
import kotlinx.coroutines.flow.distinctUntilChanged

@AndroidEntryPoint
class MainActivity : ComponentActivity() {

    @Inject lateinit var preferencesRepository: UserPreferencesRepository
    @Inject lateinit var indexJobDao: IndexJobDao
    @Inject lateinit var processingScheduler: ProcessingScheduler

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            PeekitTheme {
                PeekitRoot(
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
    const val LIBRARY = "library"
    const val SETTINGS = "settings"
    const val YEAR = "year"
    const val SPEED_CHECK = "speed_check"
    const val PLAYER = "player/{mediaId}?startMs={startMs}&query={query}"

    fun player(mediaId: Long, startMs: Long, query: String): String =
        "player/$mediaId?startMs=$startMs&query=${Uri.encode(query)}"
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PeekitRoot(
    preferencesRepository: UserPreferencesRepository,
    indexJobDao: IndexJobDao,
    processingScheduler: ProcessingScheduler,
) {
    val context = LocalContext.current
    val navController = rememberNavController()
    val settings by preferencesRepository.settingsFlow.collectAsStateWithLifecycle(initialValue = null)
    val pendingFlow = remember(indexJobDao) { indexJobDao.observePendingCount().distinctUntilChanged() }
    val pendingCount by pendingFlow.collectAsStateWithLifecycle(initialValue = 0)
    var isPartialAccess by remember {
        mutableStateOf(currentMediaAccessLevel(context) == MediaAccessLevel.PARTIAL)
    }

    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
    ) { _ ->
        // Processing continues even if notification permission is refused.
        processingScheduler.processNow()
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
                processingScheduler.processNow()
            }
        } else {
            processingScheduler.processNow()
        }
    }

    val loadedSettings = settings ?: return Box(modifier = Modifier.fillMaxSize())
    LaunchedEffect(Unit) {
        // After an update that reads files better, start again without being asked.
        if (loadedSettings.onboardingComplete && indexJobDao.countFromOlderVersions(ENGINE_VERSION) > 0) {
            processingScheduler.processNow()
        }
    }
    // Decided once. Working it out again when a setting changed rebuilt the whole screen stack.
    val startDestination = rememberSaveable {
        if (loadedSettings.onboardingComplete && currentMediaAccessLevel(context) != MediaAccessLevel.NONE) {
            Routes.SEARCH
        } else {
            Routes.WELCOME
        }
    }

    val backStack by navController.currentBackStackEntryAsState()
    val currentRoute = backStack?.destination?.route ?: startDestination
    // While typing, the bar would sit on top of the keyboard and take the room results need.
    val showBottomBar = currentRoute in setOf(Routes.SEARCH, Routes.LIBRARY, Routes.SETTINGS) && !WindowInsets.isImeVisible

    // A second tap while a screen is closing must not close the one behind it too.
    val goBack: () -> Unit = {
        if (navController.currentBackStackEntry?.lifecycle?.currentState == Lifecycle.State.RESUMED) {
            navController.popBackStack()
        }
    }
    val open: (String) -> Unit = { route -> navController.navigate(route) { launchSingleTop = true } }

    // The strips behind the clock and the navigation buttons follow the screen that is open.
    var yearLook by remember { mutableStateOf(YearLook()) }
    val edge = when (currentRoute) {
        Routes.YEAR -> yearLook
        Routes.PLAYER -> YearLook(PeekitColors.Player, darkIcons = false)
        Routes.WELCOME -> YearLook(PeekitColors.Cobalt, darkIcons = false)
        else -> YearLook(PeekitColors.Ground, darkIcons = true)
    }
    val view = LocalView.current
    LaunchedEffect(edge.darkIcons) {
        val window = (view.context as? Activity)?.window ?: return@LaunchedEffect
        WindowCompat.getInsetsController(window, view).apply {
            isAppearanceLightStatusBars = edge.darkIcons
            isAppearanceLightNavigationBars = edge.darkIcons
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .background(edge.background)
            .windowInsetsPadding(WindowInsets.safeDrawing),
        containerColor = PeekitColors.Ground,
        bottomBar = {
            if (showBottomBar) {
                PeekitBottomBar(
                    currentRoute = currentRoute,
                    pendingCount = pendingCount,
                    onSelect = { dest ->
                        val target = when (dest) {
                            TopDestination.SEARCH -> Routes.SEARCH
                            TopDestination.LIBRARY -> Routes.LIBRARY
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
            enterTransition = { fadeIn(tween(140)) },
            exitTransition = { fadeOut(tween(100)) },
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            composable(Routes.WELCOME) {
                WelcomeScreen(
                    onContinue = { level ->
                        isPartialAccess = level == MediaAccessLevel.PARTIAL
                        open(Routes.FOLDERS)
                    },
                )
            }

            composable(Routes.FOLDERS) {
                ChooseFoldersScreen(
                    isPartialAccess = isPartialAccess,
                    onFinished = { processNow ->
                        if (processNow) startProcessNow() else processingScheduler.processInBackground()
                        navController.navigate(Routes.SEARCH) {
                            popUpTo(navController.graph.id) { inclusive = true }
                            launchSingleTop = true
                        }
                    },
                )
            }

            composable(Routes.SEARCH) {
                SearchScreen(
                    onOpenPlayer = { mediaId, startMs, query ->
                        open(Routes.player(mediaId, startMs, query))
                    },
                    onOpenProcessing = {
                        navController.navigate(Routes.LIBRARY) {
                            launchSingleTop = true
                        }
                    },
                    onProcessNow = startProcessNow,
                    onOpenYear = { open(Routes.YEAR) },
                    onOpenLink = { url ->
                        runCatching {
                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(url)))
                        }
                    },
                )
            }

            composable(Routes.LIBRARY) {
                ProcessingScreen(
                    onOpenYear = { open(Routes.YEAR) },
                    onOpenSpeedCheck = if (BuildConfig.DEBUG) {
                        { navController.navigate(Routes.SPEED_CHECK) }
                    } else {
                        null
                    },
                )
            }

            composable(Routes.SETTINGS) {
                SettingsScreen(
                    onOpenFolders = { open(Routes.FOLDERS) },
                    onReplayWelcome = { open(Routes.WELCOME) },
                )
            }

            composable(Routes.YEAR) {
                YearScreen(onClose = goBack, onLook = { yearLook = it })
            }

            if (BuildConfig.DEBUG) {
                composable(Routes.SPEED_CHECK) {
                    SpeedCheckScreen(onBack = goBack)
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
                    onBack = goBack,
                )
            }
        }
    }
}
