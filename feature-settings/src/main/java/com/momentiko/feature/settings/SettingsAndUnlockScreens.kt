package com.momentiko.feature.settings

import android.app.Activity
import android.content.Context
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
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
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.momentiko.core.data.billing.FreeTierPolicy
import com.momentiko.core.data.db.IndexJobDao
import com.momentiko.core.data.db.MediaDao
import com.momentiko.core.data.db.MomentikoDatabase
import com.momentiko.core.data.db.RecentSearchDao
import com.momentiko.core.data.db.SavedLinkDao
import com.momentiko.core.data.db.ScreenTextDao
import com.momentiko.core.data.db.SpeechSegmentDao
import com.momentiko.core.data.model.SpeechModelOption
import com.momentiko.core.data.prefs.UserPreferencesRepository
import com.momentiko.core.data.prefs.UserSettings
import com.momentiko.core.ui.R as UiR
import com.momentiko.core.ui.components.MomentikoPrimaryButton
import com.momentiko.core.ui.components.MomentikoSecondaryButton
import com.momentiko.core.ui.components.PrivacyBadge
import com.momentiko.core.ui.components.formatFileSize
import com.momentiko.core.ui.theme.MomentikoColors
import com.momentiko.core.ui.theme.MomentikoRadius
import com.momentiko.engine.speech.InstalledModelStatus
import com.momentiko.engine.speech.WhisperModelManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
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
        val dbFile = context.getDatabasePath(MomentikoDatabase.DATABASE_NAME)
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
            .background(MomentikoColors.Ground),
        contentPadding = PaddingValues(horizontal = 20.dp, vertical = 20.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        item {
            Text(
                text = "Settings",
                style = MaterialTheme.typography.displayMedium,
                color = MomentikoColors.Ink,
            )
        }

        // Free tier / Unlock summary card
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(MomentikoRadius.Card))
                    .clickable(enabled = !state.billing.isUnlocked, onClick = onOpenUnlock),
                color = if (state.billing.isUnlocked) MomentikoColors.PaleMint else MomentikoColors.Cobalt,
                shape = RoundedCornerShape(MomentikoRadius.Card),
            ) {
                Row(
                    modifier = Modifier.padding(20.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp),
                ) {
                    Icon(
                        imageVector = if (state.billing.isUnlocked) Icons.Outlined.CheckCircle else Icons.Outlined.LockOpen,
                        contentDescription = null,
                        tint = if (state.billing.isUnlocked) MomentikoColors.Ink else MomentikoColors.Yellow,
                        modifier = Modifier.size(28.dp),
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (state.billing.isUnlocked) "Unlimited unlocked" else "Free tier active",
                            style = MaterialTheme.typography.titleLarge,
                            color = if (state.billing.isUnlocked) MomentikoColors.Ink else MomentikoColors.SurfaceWhite,
                        )
                        Text(
                            text = if (state.billing.isUnlocked) {
                                "Searching all your images and every video."
                            } else {
                                "Searching all your images and your ${FreeTierPolicy.FREE_VIDEO_LIMIT} latest videos."
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = if (state.billing.isUnlocked) MomentikoColors.Ink else MomentikoColors.PaleBlue,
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
                    color = MomentikoColors.MutedText,
                )
                Spacer(modifier = Modifier.height(6.dp))
                state.modelStatuses.forEach { st ->
                    val selected = state.settings.speechModel == st.option
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(MomentikoRadius.ThumbnailCompact))
                            .background(if (selected) MomentikoColors.PaleBlue else MomentikoColors.Ground)
                            .clickable { viewModel.setSpeechModel(st.option) }
                            .padding(12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text(st.option.displayName, style = MaterialTheme.typography.titleMedium, color = MomentikoColors.Ink)
                            Text(
                                text = when {
                                    !st.nativeReady -> "Native whisper.cpp not bundled"
                                    st.isPresent -> "Ready · ${formatFileSize(st.actualSizeBytes)}"
                                    else -> "Not installed (${formatFileSize(st.option.approximateBytes)} expected)"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = if (st.isPresent && st.nativeReady) MomentikoColors.DeepCobalt else MomentikoColors.MutedText,
                            )
                        }
                        if (selected) {
                            Icon(Icons.Outlined.CheckCircle, contentDescription = "Selected", tint = MomentikoColors.Cobalt)
                        }
                    }
                }
                Text(
                    text = "Text recognition (OCR): Bundled ML Kit (Latin & Devanagari). Tamil script OCR is not supported.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MomentikoColors.MutedText,
                )
            }
        }

        // Indexing rules
        item {
            SettingsCard(title = "Indexing") {
                ToggleRow(
                    title = "Automatic indexing",
                    subtitle = "Scan chosen folders for new videos and images.",
                    checked = state.settings.autoIndexingEnabled,
                    onCheckedChange = viewModel::setAutoIndexing,
                )
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(MomentikoRadius.ThumbnailCompact))
                        .clickable(onClick = onOpenFolders)
                        .padding(vertical = 10.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(Icons.Outlined.Folder, contentDescription = null, tint = MomentikoColors.Cobalt)
                        Column {
                            Text("Folders to search", style = MaterialTheme.typography.titleMedium, color = MomentikoColors.Ink)
                            Text(
                                "${state.settings.selectedFolders.size} selected",
                                style = MaterialTheme.typography.bodySmall,
                                color = MomentikoColors.MutedText,
                            )
                        }
                    }
                    Text("Edit", style = MaterialTheme.typography.labelLarge, color = MomentikoColors.Cobalt)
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
                            .clip(RoundedCornerShape(MomentikoRadius.ThumbnailCompact))
                            .background(if (selected) MomentikoColors.PaleBlue else MomentikoColors.Ground)
                            .clickable { viewModel.setPreferredLanguage(code) }
                            .padding(horizontal = 12.dp, vertical = 12.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Text(label, style = MaterialTheme.typography.bodyMedium, color = MomentikoColors.Ink)
                        if (selected) Icon(Icons.Outlined.CheckCircle, contentDescription = null, tint = MomentikoColors.Cobalt)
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
                ActionRow(Icons.Outlined.DeleteOutline, "Clear search index", tint = MomentikoColors.ErrorRed) {
                    showClearDialog = true
                }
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
                    Text("Clear", color = MomentikoColors.ErrorRed)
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

    LaunchedEffect(Unit) { viewModel.connectBilling() }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MomentikoColors.Ink)
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.Outlined.ArrowBack, contentDescription = "Back", tint = MomentikoColors.SurfaceWhite)
        }
        PrivacyBadge(darkSurface = true)
        Text(
            text = "Unlock every video",
            style = MaterialTheme.typography.displayLarge,
            color = MomentikoColors.SurfaceWhite,
        )
        Text(
            text = "All your images and your ${FreeTierPolicy.FREE_VIDEO_LIMIT} latest videos are free to search. Unlock every video, once. No subscription.",
            style = MaterialTheme.typography.bodyLarge,
            color = MomentikoColors.PaleBlue,
        )

        Surface(
            color = MomentikoColors.InkSurface,
            shape = RoundedCornerShape(MomentikoRadius.Card),
            border = BorderStroke(1.dp, MomentikoColors.InkBorder),
            modifier = Modifier.fillMaxWidth(),
        ) {
            Column(modifier = Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text("Included permanently", style = MaterialTheme.typography.titleMedium, color = MomentikoColors.Yellow)
                Text("• Search every video, screen recording, and image on this phone", style = MaterialTheme.typography.bodyMedium, color = MomentikoColors.SurfaceWhite)
                Text("• Previously locked videos unlock immediately with no reprocessing", style = MaterialTheme.typography.bodyMedium, color = MomentikoColors.SurfaceWhite)
                Text("• Keeps working offline after purchase confirmation", style = MaterialTheme.typography.bodyMedium, color = MomentikoColors.SurfaceWhite)
            }
        }

        state.billing.statusMessage?.let { msg ->
            Text(msg, style = MaterialTheme.typography.bodySmall, color = MomentikoColors.Mint)
        }

        Spacer(modifier = Modifier.weight(1f))

        if (state.billing.isUnlocked) {
            MomentikoPrimaryButton(
                text = "Already unlocked",
                onClick = onBack,
                onDarkOrCobalt = true,
                modifier = Modifier.fillMaxWidth(),
            )
        } else {
            val buttonLabel = state.billing.formattedPrice?.let { "Unlock once for $it" }
                ?: "Unlock once (loading price...)"
            MomentikoPrimaryButton(
                text = buttonLabel,
                onClick = { activity?.let { viewModel.launchUnlock(it) } },
                onDarkOrCobalt = true,
                enabled = !state.billing.purchasePending,
                modifier = Modifier.fillMaxWidth(),
            )
            MomentikoSecondaryButton(
                text = "Restore purchase",
                onClick = { viewModel.restorePurchases() },
                modifier = Modifier.fillMaxWidth(),
            )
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
        color = MomentikoColors.SurfaceWhite,
        shape = RoundedCornerShape(MomentikoRadius.Card),
        border = BorderStroke(1.dp, MomentikoColors.CardBorder),
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Text(title, style = MaterialTheme.typography.titleLarge, color = MomentikoColors.Ink)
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
            Text(title, style = MaterialTheme.typography.titleMedium, color = MomentikoColors.Ink)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = MomentikoColors.MutedText)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MomentikoColors.SurfaceWhite,
                checkedTrackColor = MomentikoColors.Cobalt,
            ),
        )
    }
}

@Composable
private fun ActionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: androidx.compose.ui.graphics.Color = MomentikoColors.Ink,
    onClick: () -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(MomentikoRadius.ThumbnailCompact))
            .clickable(onClick = onClick)
            .padding(vertical = 12.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(icon, contentDescription = null, tint = tint)
        Text(label, style = MaterialTheme.typography.titleMedium, color = tint)
    }
}
