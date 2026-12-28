package com.peekit.feature.settings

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
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Policy
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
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
import com.peekit.core.ui.components.formatFileSize
import com.peekit.core.ui.theme.PeekitColors
import com.peekit.core.ui.theme.PeekitRadius
import com.peekit.engine.speech.InstalledModelStatus
import com.peekit.engine.speech.WhisperModelManager
import dagger.hilt.android.lifecycle.HiltViewModel
import dagger.hilt.android.qualifiers.ApplicationContext
import javax.inject.Inject
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class SettingsUiState(
    val settings: UserSettings = UserSettings(),
    val modelStatuses: List<InstalledModelStatus> = emptyList(),
    val indexSizeBytes: Long = 0L,
)

@HiltViewModel
class SettingsViewModel @Inject constructor(
    @ApplicationContext private val context: Context,
    private val preferencesRepository: UserPreferencesRepository,
    private val modelManager: WhisperModelManager,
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
        refreshTick,
    ) { settings, _ ->
        val dbFile = context.getDatabasePath(PeekitDatabase.DATABASE_NAME)
        val dbSize = if (dbFile.exists()) dbFile.length() else 0L
        SettingsUiState(
            settings = settings,
            modelStatuses = modelManager.allStatuses(),
            indexSizeBytes = dbSize,
        )
    }.flowOn(Dispatchers.IO).stateIn( // The first visit unpacks the speech models, which must not freeze the screen.
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5_000),
        initialValue = SettingsUiState(),
    )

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

/** The same address is in the Google Play listing. */
private const val PRIVACY_POLICY_URL = "https://peekit-website.vercel.app/privacy"

/**
 * Settings screen (Section 10).
 * Visual search row is intentionally omitted from v1 UI.
 */
@Composable
fun SettingsScreen(
    onOpenFolders: () -> Unit,
    onReplayWelcome: () -> Unit = {},
    viewModel: SettingsViewModel = hiltViewModel(),
) {
    val state by viewModel.uiState.collectAsStateWithLifecycle()
    var showClearDialog by remember { mutableStateOf(false) }
    var showPrivacyDialog by remember { mutableStateOf(false) }
    val uriHandler = LocalUriHandler.current
    var showLicensesDialog by remember { mutableStateOf(false) }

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
                        text = "Peekit is free",
                        style = MaterialTheme.typography.headlineMedium,
                        color = PeekitColors.Ink,
                    )
                    Text(
                        text = "All of it: every photo, every video, no ads and no account.",
                        style = MaterialTheme.typography.bodyLarge,
                        color = PeekitColors.Ink,
                    )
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
                                    !st.nativeReady -> "Not available on this phone"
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
                    subtitle = "Photos are read at any time. Process now also works on battery",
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
                                if (state.settings.selectedFolders.isEmpty()) "All folders" else "${state.settings.selectedFolders.size} selected",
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
            text = { Text(stringResource(UiR.string.privacy_local_statement) + "\n\nNo account, no ads and no cloud AI. Google's text reader, which is built in, may send Google technical details such as your phone model, but never your files or searches.") },
            dismissButton = {
                TextButton(onClick = { runCatching { uriHandler.openUri(PRIVACY_POLICY_URL) } }) { Text("Read the full policy") }
            },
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
