package com.peekit.feature.onboarding

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.hilt.navigation.compose.hiltViewModel
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import coil3.compose.AsyncImage
import com.peekit.core.data.media.MediaStoreScanner
import com.peekit.core.data.model.FolderSummary
import com.peekit.core.data.prefs.UserPreferencesRepository
import com.peekit.core.data.scope.LibraryLoad
import com.peekit.core.data.scope.LibraryScope
import com.peekit.core.data.scope.LibrarySnapshot
import com.peekit.core.data.scope.ProcessingSpeed
import com.peekit.core.data.scope.TimeEstimate
import com.peekit.core.ui.components.PeekitPrimaryButton
import com.peekit.core.ui.components.StateNoticeCard
import com.peekit.core.ui.theme.PeekitColors
import com.peekit.core.ui.theme.PeekitRadius
import dagger.hilt.android.lifecycle.HiltViewModel
import javax.inject.Inject
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class FoldersUiState(
    val loading: Boolean = true,
    val folders: List<FolderSummary> = emptyList(),
    val selectedNames: Set<String> = emptySet(),
    val chargeOnlyVideos: Boolean = true,
    val includeEverything: Boolean = false,
    val snapshot: LibrarySnapshot? = null,
    val speed: ProcessingSpeed = ProcessingSpeed(),
    val loadError: String? = null,
) {
    /** Files and time for each choice, in the folders that are switched on. */
    fun load(everything: Boolean): LibraryLoad =
        if (selectedNames.isEmpty()) LibraryLoad() else snapshot?.load(selectedNames, everything) ?: LibraryLoad()

    fun estimate(everything: Boolean): TimeEstimate = TimeEstimate.of(load(everything), speed)
}

@HiltViewModel
class FoldersViewModel @Inject constructor(
    private val scanner: MediaStoreScanner,
    private val preferencesRepository: UserPreferencesRepository,
) : ViewModel() {

    private val _state = MutableStateFlow(FoldersUiState())
    val state: StateFlow<FoldersUiState> = _state

    fun load() {
        viewModelScope.launch {
            _state.update { it.copy(loading = true, loadError = null) }
            val prefs = preferencesRepository.settingsFlow.first()
            val folders = runCatching { scanner.loadFolderSummaries() }.getOrElse { error ->
                _state.update {
                    it.copy(
                        loading = false,
                        folders = emptyList(),
                        selectedNames = emptySet(),
                        loadError = error.message ?: "Could not read folders from this phone.",
                    )
                }
                return@launch
            }
            val snapshot = scanner.loadSnapshot()
            val speed = preferencesRepository.speedFlow.first()
            val initialSelection = if (prefs.selectedFolders.isNotEmpty()) {
                prefs.selectedFolders.intersect(folders.map { it.name }.toSet())
            } else {
                folders.map { it.name }.toSet()
            }
            _state.update {
                it.copy(
                    loading = false,
                    folders = folders,
                    selectedNames = initialSelection,
                    chargeOnlyVideos = prefs.chargeOnlyVideos,
                    includeEverything = prefs.includeEverything,
                    snapshot = snapshot,
                    speed = speed,
                    loadError = null,
                )
            }
        }
    }

    fun toggleFolder(name: String) {
        _state.update { s ->
            val next = s.selectedNames.toMutableSet()
            if (!next.add(name)) next.remove(name)
            s.copy(selectedNames = next)
        }
    }

    fun setIncludeEverything(everything: Boolean) {
        _state.update { it.copy(includeEverything = everything) }
    }

    fun saveAndContinue(processNow: Boolean, onDone: (Boolean) -> Unit) {
        viewModelScope.launch {
            val s = _state.value
            preferencesRepository.setIncludeEverything(s.includeEverything)
            preferencesRepository.completeOnboarding(
                selectedFolders = s.selectedNames,
                chargeOnlyVideos = s.chargeOnlyVideos,
            )
            onDone(processNow)
        }
    }
}

/**
 * Step 2 of 2: Choose real folders from MediaStore.
 * Per spec, Google Drive is intentionally omitted from v1.
 */
@Composable
fun ChooseFoldersScreen(
    isPartialAccess: Boolean,
    onFinished: (processNow: Boolean) -> Unit,
    viewModel: FoldersViewModel = hiltViewModel(),
) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        viewModel.load()
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PeekitColors.Ground),
    ) {
        LazyColumn(
            modifier = Modifier.weight(1f),
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 24.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            item {
                Text(
                    text = "Step 2 of 2",
                    style = MaterialTheme.typography.labelMedium,
                    color = PeekitColors.MutedText,
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = "Choose what to search",
                    style = MaterialTheme.typography.displayMedium,
                    color = PeekitColors.Ink,
                )
            }

            if (isPartialAccess) {
                item {
                    StateNoticeCard(
                        title = "Partial media access",
                        message = "Showing folders for the videos and images you granted access to.",
                        icon = Icons.Outlined.Folder,
                    )
                }
            }

            if (state.loading) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 40.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        CircularProgressIndicator(color = PeekitColors.Cobalt)
                    }
                }
            } else if (state.loadError != null) {
                item {
                    StateNoticeCard(
                        title = "Could not load folders",
                        message = state.loadError ?: "Could not read folders from this phone.",
                        icon = Icons.Outlined.Folder,
                        actionLabel = "Try again",
                        onAction = { viewModel.load() },
                    )
                }
            } else if (state.folders.isEmpty()) {
                item {
                    StateNoticeCard(
                        title = "No folders found yet",
                        message = "No videos or images were returned under the current media permission.",
                        icon = Icons.Outlined.Folder,
                    )
                }
            } else {
                items(state.folders, key = { it.name }) { folder ->
                    FolderRow(
                        folder = folder,
                        selected = folder.name in state.selectedNames,
                        onToggle = { viewModel.toggleFolder(folder.name) },
                    )
                }
            }

            item { Spacer(modifier = Modifier.height(8.dp)) }
        }

        Surface(
            color = PeekitColors.SurfaceWhite,
            border = BorderStroke(1.dp, PeekitColors.CardBorder),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                val latest = remember(state) { state.load(everything = false) }
                val all = remember(state) { state.load(everything = true) }
                if (all != latest) {
                    ScopeChoice(
                        title = "Latest ${LibraryScope.LATEST_PHOTOS} photos and ${LibraryScope.LATEST_VIDEOS} videos",
                        detail = "Ready soonest: ${state.estimate(everything = false).label()}",
                        selected = !state.includeEverything,
                        onSelect = { viewModel.setIncludeEverything(false) },
                    )
                    ScopeChoice(
                        title = "Everything, ${"%,d".format(all.photos + all.videos)} files",
                        detail = "Takes longer: ${state.estimate(everything = true).label()}",
                        selected = state.includeEverything,
                        onSelect = { viewModel.setIncludeEverything(true) },
                    )
                    Text(
                        text = if (state.estimate(everything = true).measured) {
                            "Both are free. Times are from the speed of this phone."
                        } else {
                            "Both are free. Times are a first guess, and you can change this later in Library."
                        },
                        style = MaterialTheme.typography.bodySmall,
                        color = PeekitColors.MutedText,
                    )
                }
                val n = state.selectedNames.size
                PeekitPrimaryButton(
                    text = when (n) {
                        0 -> if (state.folders.isEmpty()) "Continue" else "Choose a folder"
                        1 -> "Start with 1 folder"
                        else -> "Start with $n folders"
                    },
                    onClick = { viewModel.saveAndContinue(processNow = true, onDone = onFinished) },
                    enabled = !state.loading && (n > 0 || state.folders.isEmpty()),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
        }
    }
}

@Composable
private fun ScopeChoice(title: String, detail: String, selected: Boolean, onSelect: () -> Unit) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(PeekitRadius.ThumbnailCompact))
            .background(if (selected) PeekitColors.PaleBlue else PeekitColors.Wash)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onSelect)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = PeekitColors.Ink)
            Text(detail, style = MaterialTheme.typography.bodyMedium, color = PeekitColors.MutedText)
        }
        Icon(
            imageVector = if (selected) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
            contentDescription = null,
            tint = if (selected) PeekitColors.Cobalt else PeekitColors.MutedText,
        )
    }
}

@Composable
private fun FolderRow(
    folder: FolderSummary,
    selected: Boolean,
    onToggle: () -> Unit,
) {
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(PeekitRadius.Card))
            .clickable(role = Role.Checkbox, onClick = onToggle),
        color = if (selected) PeekitColors.PaleBlue else PeekitColors.SurfaceWhite,
        shape = RoundedCornerShape(PeekitRadius.Card),
        border = BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) PeekitColors.Cobalt else PeekitColors.CardBorder,
        ),
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(14.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            if (folder.latestThumbnailUri != null) {
                AsyncImage(
                    model = folder.latestThumbnailUri,
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(PeekitRadius.ThumbnailCompact))
                        .background(PeekitColors.Ground),
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(56.dp)
                        .clip(RoundedCornerShape(PeekitRadius.ThumbnailCompact))
                        .background(PeekitColors.Ground),
                    contentAlignment = Alignment.Center,
                ) {
                    Icon(Icons.Outlined.Folder, contentDescription = null, tint = PeekitColors.MutedText)
                }
            }
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = folder.name,
                    style = MaterialTheme.typography.titleMedium,
                    color = PeekitColors.Ink,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
                Text(
                    text = buildString {
                        if (folder.videoCount > 0) append("${folder.videoCount} ${if (folder.videoCount == 1) "video" else "videos"}")
                        if (folder.videoCount > 0 && folder.imageCount > 0) append(", ")
                        if (folder.imageCount > 0) append("${folder.imageCount} ${if (folder.imageCount == 1) "photo" else "photos"}")
                    }.ifBlank { "0 items" },
                    style = MaterialTheme.typography.bodySmall,
                    color = PeekitColors.MutedText,
                )
            }
            Icon(
                imageVector = if (selected) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                contentDescription = null,
                tint = if (selected) PeekitColors.Cobalt else PeekitColors.MutedText,
                modifier = Modifier.size(26.dp),
            )
        }
    }
}
