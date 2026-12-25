package com.peekit.feature.settings

import android.app.Activity
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ArrowBack
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.Policy
import androidx.compose.material.icons.outlined.Restore
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.peekit.core.data.billing.FreeTierPolicy
import com.peekit.core.data.db.IndexJobDao
import com.peekit.core.data.db.MediaDao
import com.peekit.core.data.db.PeekitDatabase
import com.peekit.core.data.db.RecentSearchDao
import com.peekit.core.data.db.SavedLinkDao
import com.peekit.core.data.db.ScreenTextDao
import com.peekit.core.data.db.SpeechSegmentDao
import com.peekit.core.data.model.SpeechModelOption
import com.peekit.core.data.prefs.UserPreferencesRepository
import com.peekit.core.data.prefs.UserSettings
import com.peekit.core.ui.R as UiR
import com.peekit.core.ui.components.PeekitArt
import com.peekit.core.ui.components.PeekitPrimaryButton
import com.peekit.core.ui.components.PeekitSecondaryButton
import com.peekit.core.ui.components.PrivacyBadge
import com.peekit.core.ui.components.formatFileSize
import com.peekit.core.ui.theme.PeekitColors
import com.peekit.core.ui.theme.PeekitRadius
import com.peekit.engine.speech.InstalledModelStatus
import com.peekit.engine.speech.WhisperModelManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlin.math.roundToInt
import javax.inject.Inject

data class SettingsUiState(
    val settings: UserSettings = UserSettings(),
    val modelStatuses: List<InstalledModelStatus> = emptyList(),
    val indexSizeBytes: Long = 0L,
    val billing: BillingUiState = BillingUiState(),
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferencesRepository: UserPreferencesRepository,
    private val modelManager: WhisperModelManager,
    private val billingManager: BillingManager,
    private val mediaDao: MediaDao,
    private val indexJobDao: IndexJobDao,
    private val speechSegmentDao: SpeechSegmentDao,
    private val screenTextDao: ScreenTextDao,
    private val savedLinkDao: SavedLinkDao,
    private val recentSearchDao: RecentSearchDao,
) : ViewModel() {

    private val refreshTick = MutableStateFlow(0)

    val uiState: StateFlow<SettingsUiState> = combine(
        preferencesRepository.settingsFlow,
        billingManager.state,
        refreshTick,
    ) { settings, billing, _ ->
        val dbFile = context.getDatabasePath(PeekitDatabase.DATABASE_NAME)
        val dbSize = if (dbFile.exists()) dbFile.length() else 0L
        SettingsUiState(
            settings = settings,
            modelStatuses = modelManager.allStatuses(),
            indexSizeBytes = dbSize,
            billing = billing.copy(isUnlocked = billing.isUnlocked || settings.isUnlockedOffline),
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState(),
    )

    fun connectBilling() = billingManager.startConnection()
    fun launchUnlock(activity: Activity) = billingManager.launchUnlockFlow(activity)
    fun restorePurchases() = billingManager.restorePurchases()

    fun setChargeOnly(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setChargeOnlyVideos(enabled) }
    }

    fun setAutoIndexing(enabled: Boolean) {
        viewModelScope.launch { preferencesRepository.setAutoIndexingEnabled(enabled) }
    }

    fun setPreferredLanguage(code: String) {
        viewModelScope.launch { preferencesRepository.setPreferredLanguage(code) }
    }

    fun setSpeechModel(model: SpeechModelOption) {
        viewModelScope.launch { preferencesRepository.setSpeechModel(model) }
    }

    fun clearIndex() {
        viewModelScope.launch {
            speechSegmentDao.deleteAllWords()
            speechSegmentDao.deleteAll()
            screenTextDao.deleteAll()
            indexJobDao.deleteAll()
            mediaDao.deleteAll()
            savedLinkDao.deleteAll()
            recentSearchDao.deleteAll()
            refreshTick.value++
        }
    }
}

/**
 * Settings screen (Section 10).
 * Visual search row is intentionally omitted from v1 UI.
 */
@Composable
fun SettingsScreen(
    onOpenFolders: () -> Unit,
    onOpenUnlock: () -> Unit,
    onReplayWelcome: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showClearDialog by remember { mutableStateOf(false) }
    var showPrivacyDialog by remember { mutableStateOf(false) }
    var showLicensesDialog by remember { mutableStateOf(false) }

    LaunchedEffect(Unit) { viewModel.connectBilling() }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(PeekitColors.Ground),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text(
                text = "Settings",
                style = MaterialTheme.typography.displayMedium,
                color = PeekitColors.Ink,
            )
        }

        item {
            Surface(
                modifier = Modifier.fillMaxWidth(),
                color = PeekitColors.Yellow,
                shape = RoundedCornerShape(28.dp),
            ) {
                Column(
                    modifier = Modifier.padding(20.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        text = if (state.billing.isUnlocked) "You're unlocked" else "You're on the free plan",
                        style = MaterialTheme.typography.headlineMedium,
                        color = PeekitColors.Ink,
                    )
                    Text(
                        text = if (state.billing.isUnlocked) {
                            "Every video on this phone is searchable."
                        } else {
                            "All your images and your ${FreeTierPolicy.FREE_VIDEO_LIMIT} latest videos"
                        },
                        style = MaterialTheme.typography.bodyLarge,
                        color = PeekitColors.Ink,
                    )
                    if (!state.billing.isUnlocked) {
                        PeekitPrimaryButton(
                            text = "Unlock all videos",
                            onClick = onOpenUnlock,
                            modifier = Modifier.fillMaxWidth(),
                        )
                    }
                }
            }
        }

        // On-device models (real sizes only; Visual search row intentionally excluded)
        item {
            SettingsCard(title = "On-device models") {
                Text(
                    text = "They work even in airplane mode. Search index: ${formatFileSize(state.indexSizeBytes)}",
                    style = MaterialTheme.typography.bodySmall,
                    color = PeekitColors.MutedText,
                )
                Spacer(modifier = Modifier.height(6.dp))
                state.modelStatuses.forEach { st ->
                    val selected = state.settings.speechModel == st.option
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(PeekitRadius.ThumbnailCompact))
                            .background(if (selected) PeekitColors.PaleBlue else PeekitColors.Ground)
                            .clickable { viewModel.setSpeechModel(st.option) }
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(
                                text = if (st.option == SpeechModelOption.TINY) "Faster" else "More accurate",
                                style = MaterialTheme.typography.titleMedium,
                                color = PeekitColors.Ink,
                            )
                            Text(
                                text = when {
                                    !st.nativeReady -> "Native whisper.cpp not bundled"
                                    st.isPresent -> "Ready · ${formatFileSize(st.actualSizeBytes)}"
                                    else -> "Not installed (${formatFileSize(st.option.approximateBytes)} expected)"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (st.isPresent && st.nativeReady) PeekitColors.DeepCobalt else PeekitColors.MutedText,
                            )
                        }
                        if (selected) {
                            Icon(Icons.Outlined.CheckCircle, contentDescription = "Selected", tint = PeekitColors.Cobalt)
                        }
                    }
                }
                Text(
                    text = "Text recognition (OCR): Bundled ML Kit (Latin & Devanagari). Tamil script OCR is not supported.",
                    style = MaterialTheme.typography.bodySmall,
                    color = PeekitColors.MutedText,
                )
            }
        }

        // Indexing rules
        item {
            SettingsCard(title = "Processing") {
                ToggleRow(
                    title = "Only when plugged in",
                    subtitle = "Images are always processed",
                    checked = state.settings.chargeOnlyVideos,
                    onCheckedChange = viewModel::setChargeOnly,
                )
                ToggleRow(
                    title = "Add new files automatically",
                    subtitle = "Watches the folders you picked",
                    checked = state.settings.autoIndexingEnabled,
                    onCheckedChange = viewModel::setAutoIndexing,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(PeekitRadius.ThumbnailCompact))
                        .clickable(onClick = onOpenFolders)
                        .padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Folder, contentDescription = null, tint = PeekitColors.Cobalt)
                        Column {
                            Text("Folders to search", style = MaterialTheme.typography.titleMedium, color = PeekitColors.Ink)
                            Text(
                                "${state.settings.selectedFolders.size} selected",
                                style = MaterialTheme.typography.bodySmall,
                                color = PeekitColors.MutedText,
                            )
                        }
                    }
                    Text("Edit", style = MaterialTheme.typography.labelLarge, color = PeekitColors.Cobalt)
                }
            }
        }

        // Preferred language
        item {
            SettingsCard(title = "Preferred speech language") {
                val options = listOf(
                    "auto" to "Auto-detect (English & Hindi)",
                    "en" to "English",
                    "hi" to "Hindi",
                    "ta" to "Tamil (experimental)",
                )
                options.forEach { (code, label) ->
                    val selected = state.settings.preferredLanguage == code
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(PeekitRadius.ThumbnailCompact))
                            .background(if (selected) PeekitColors.PaleBlue else PeekitColors.Ground)
                            .clickable { viewModel.setPreferredLanguage(code) }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(label, style = MaterialTheme.typography.bodyMedium, color = PeekitColors.Ink)
                        if (selected) Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = PeekitColors.Cobalt)
                    }
                }
            }
        }

        // Purchases & Data
        item {
            SettingsCard(title = "Data & privacy") {
                ActionRow(Icons.Outlined.Restore, "Restore purchase") { viewModel.restorePurchases() }
                ActionRow(Icons.Outlined.Policy, "Privacy policy") { showPrivacyDialog = true }
                ActionRow(Icons.Outlined.Policy, "Open-source licences") { showLicensesDialog = true }
                ActionRow(Icons.Outlined.DeleteOutline, "Clear search index", tint = PeekitColors.ErrorRed) {
                    showClearDialog = true
                }
                ActionRow(Icons.Outlined.Policy, "Replay the welcome") { onReplayWelcome() }
            }
        }

        item { Spacer(modifier = Modifier.height(16.dp)) }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("Clear search index?") },
            text = { Text("This deletes saved transcripts, on-screen text, saved links, and recent searches from ${stringResource(UiR.string.app_name)}. Your original photos and videos are never touched.") },
            confirmButton = {
                TextButton(onClick = { viewModel.clearIndex(); showClearDialog = false }) {
                    Text("Clear", color = PeekitColors.ErrorRed)
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) { Text("Cancel") }
            },
        )
    }

    if (showPrivacyDialog) {
        AlertDialog(
            onDismissRequest = { showPrivacyDialog = false },
            title = { Text("Privacy") },
            text = { Text(stringResource(UiR.string.privacy_local_statement) + "\n\nNo account, no cloud AI, no analytics, and no URL scraping. Index data is excluded from Android cloud backup.") },
            confirmButton = {
                TextButton(onClick = { showPrivacyDialog = false }) { Text("Done") }
            },
        )
    }

    if (showLicensesDialog) {
        AlertDialog(
            onDismissRequest = { showLicensesDialog = false },
            title = { Text("Open-source licences") },
            text = {
                Text("whisper.cpp (MIT)\nOpenAI Whisper tiny/base weights (MIT)\nFigtree font (SIL OFL 1.1)\nAndroidX, Compose, Room, WorkManager, Media3, Hilt, Coil 3 (Apache 2.0)\nML Kit Text Recognition v2 (Google ML Kit Terms)")
            },
            confirmButton = {
                TextButton(onClick = { showLicensesDialog = false }) { Text("Done") }
            },
        )
    }
}

@Composable
fun UnlockScreen(
    onBack: () -> Unit,
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val activity = context as? Activity
    val reducedMotion = com.peekit.core.ui.character.rememberReducedMotion()
    val sheetOffset = remember { androidx.compose.animation.core.Animatable(if (reducedMotion) 0f else 80f) }
    val scope = rememberCoroutineScope()

    LaunchedEffect(Unit) {
        viewModel.connectBilling()
        if (!reducedMotion) {
            sheetOffset.animateTo(0f, com.peekit.core.ui.motion.PeekitSprings.unlockSheet())
        }
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(PeekitColors.Ink.copy(alpha = 0.45f))
            .clickable(onClick = onBack),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .offset { IntOffset(0, sheetOffset.value.roundToInt()) }
                .clip(RoundedCornerShape(topStart = PeekitRadius.Sheet, topEnd = PeekitRadius.Sheet))
                .background(PeekitColors.Ground)
                .clickable(enabled = false, onClick = {})
                .pointerInput(Unit) {
                    detectVerticalDragGestures(
                        onVerticalDrag = { _, dragAmount ->
                            scope.launch { sheetOffset.snapTo((sheetOffset.value + dragAmount).coerceAtLeast(0f)) }
                        },
                        onDragEnd = {
                            scope.launch {
                                if (sheetOffset.value > 120f) onBack()
                                else sheetOffset.animateTo(0f, com.peekit.core.ui.motion.PeekitSprings.unlockSheet())
                            }
                        },
                    )
                }
                .padding(horizontal = 24.dp, vertical = 12.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Box(
                modifier = Modifier
                    .size(width = 42.dp, height = 5.dp)
                    .clip(RoundedCornerShape(99.dp))
                    .background(PeekitColors.Line),
            )
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(168.dp),
                contentAlignment = Alignment.BottomCenter,
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    PeekitArt(name = "paint", contentDescription = null, modifier = Modifier.weight(1f).height(132.dp))
                    PeekitArt(name = "pasta", contentDescription = null, modifier = Modifier.weight(1f).height(148.dp))
                    PeekitArt(name = "router", contentDescription = null, modifier = Modifier.weight(1f).height(132.dp))
                }
                com.peekit.core.ui.character.PeekitCharacter(
                    mood = com.peekit.core.ui.character.CharacterMood.HAPPY,
                    size = 72.dp,
                    reducedMotion = reducedMotion,
                    modifier = Modifier.align(Alignment.BottomCenter),
                )
            }
            Text(
                text = "Search all your\nvideos",
                style = MaterialTheme.typography.displayMedium,
                color = PeekitColors.Ink,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Text(
                text = "Your images and ${FreeTierPolicy.FREE_VIDEO_LIMIT} latest videos stay free. Unlock every older video with one payment. No subscription.",
                style = MaterialTheme.typography.bodyLarge,
                color = PeekitColors.MutedText,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            state.billing.statusMessage?.let { msg ->
                Text(msg, style = MaterialTheme.typography.bodySmall, color = PeekitColors.DeepCobalt)
            }
            if (state.billing.isUnlocked) {
                PeekitPrimaryButton(
                    text = "Already unlocked",
                    onClick = onBack,
                    onDarkOrCobalt = true,
                    modifier = Modifier.fillMaxWidth(),
                )
            } else {
                val buttonLabel = state.billing.formattedPrice?.let { "Unlock for $it" }
                    ?: "Unlock (loading price...)"
                PeekitPrimaryButton(
                    text = buttonLabel,
                    onClick = { activity?.let { viewModel.launchUnlock(it) } },
                    onDarkOrCobalt = true,
                    enabled = !state.billing.purchasePending,
                    modifier = Modifier.fillMaxWidth(),
                )
                Text(
                    text = "Not now",
                    style = MaterialTheme.typography.titleMedium,
                    color = PeekitColors.Cobalt,
                    modifier = Modifier
                        .clickable(onClick = onBack)
                        .padding(vertical = 12.dp),
                )
                Text(
                    text = "Restore purchase",
                    style = MaterialTheme.typography.bodyMedium,
                    color = PeekitColors.MutedText,
                    modifier = Modifier
                        .clickable { viewModel.restorePurchases() }
                        .padding(bottom = 12.dp),
                )
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    content: @Composable () -> Unit,
) {
    Surface(
        modifier = Modifier.fillMaxWidth(),
        color = PeekitColors.SurfaceWhite,
        shape = RoundedCornerShape(PeekitRadius.Card),
        border = BorderStroke(1.dp, PeekitColors.CardBorder),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = PeekitColors.Ink)
            content()
        }
    }
}

@Composable
private fun ToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = PeekitColors.Ink)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = PeekitColors.MutedText)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = PeekitColors.SurfaceWhite,
                checkedTrackColor = PeekitColors.Cobalt,
            ),
        )
    }
}

@Composable
private fun ActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: androidx.compose.ui.graphics.Color = PeekitColors.Ink,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(PeekitRadius.ThumbnailCompact))
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = tint)
        Text(label, style = MaterialTheme.typography.titleMedium, color = tint)
    }
}
