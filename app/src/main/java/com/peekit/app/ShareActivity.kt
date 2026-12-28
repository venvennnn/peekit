package com.peekit.app

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.OpenableColumns
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import com.peekit.core.data.db.IndexJobDao
import com.peekit.core.data.db.IndexJobEntity
import com.peekit.core.data.db.MediaDao
import com.peekit.core.data.db.MediaItemEntity
import com.peekit.core.data.db.SavedLinkDao
import com.peekit.core.data.db.SavedLinkEntity
import com.peekit.core.data.model.IndexStage
import com.peekit.core.data.model.IndexStatus
import com.peekit.core.data.model.MediaSource
import com.peekit.core.data.model.MediaType
import com.peekit.core.data.search.TextNormalizer
import com.peekit.core.ui.R as UiR
import com.peekit.core.ui.components.PeekitPrimaryButton
import com.peekit.core.ui.components.PeekitSecondaryButton
import com.peekit.core.ui.components.formatFileSize
import com.peekit.core.ui.theme.PeekitColors
import com.peekit.core.ui.theme.PeekitRadius
import com.peekit.core.ui.theme.PeekitTheme
import com.peekit.feature.processing.ProcessingScheduler
import dagger.hilt.android.AndroidEntryPoint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import javax.inject.Inject

/**
 * Lightweight translucent share-to-app sheet (Section 11).
 * - Does NOT launch the full app.
 * - For shared videos/images: copies to app storage before temporary permission expires, shows size,
 *   and queues for "While charging" or "Now".
 * - For links: saves URL + title/note ONLY (no fetching/scraping).
 */
@AndroidEntryPoint
class ShareActivity : ComponentActivity() {

    @Inject lateinit var mediaDao: MediaDao
    @Inject lateinit var indexJobDao: IndexJobDao
    @Inject lateinit var savedLinkDao: SavedLinkDao
    @Inject lateinit var scheduler: ProcessingScheduler

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val mime = intent?.type ?: ""
        val isLink = mime.startsWith("text/")
        val sharedText = if (isLink) intent?.getStringExtra(Intent.EXTRA_TEXT).orEmpty() else ""
        val sharedStream: Uri? = if (!isLink) {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                intent?.getParcelableExtra(Intent.EXTRA_STREAM, Uri::class.java)
            } else {
                @Suppress("DEPRECATION")
                intent?.getParcelableExtra(Intent.EXTRA_STREAM)
            }
        } else {
            null
        }

        val initialInfo = if (sharedStream != null) querySharedMeta(sharedStream) else null

        setContent {
            PeekitTheme {
                val scope = rememberCoroutineScope()
                var saving by remember { mutableStateOf(false) }
                var savedMessage by remember { mutableStateOf<String?>(null) }
                var titleInput by remember { mutableStateOf(intent?.getStringExtra(Intent.EXTRA_SUBJECT).orEmpty()) }
                var noteInput by remember { mutableStateOf("") }

                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(16.dp),
                    contentAlignment = Alignment.BottomCenter,
                ) {
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        color = PeekitColors.SurfaceWhite,
                        shape = RoundedCornerShape(PeekitRadius.Sheet),
                        border = BorderStroke(1.dp, PeekitColors.CardBorder),
                    ) {
                        Column(
                            modifier = Modifier.padding(24.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp),
                        ) {
                            Text(
                                text = "Save to ${stringResource(UiR.string.app_name)}",
                                style = MaterialTheme.typography.headlineMedium,
                                color = PeekitColors.Ink,
                            )

                            if (savedMessage != null) {
                                Text(
                                    text = savedMessage!!,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = PeekitColors.DeepCobalt,
                                )
                                PeekitPrimaryButton(
                                    text = "Done",
                                    onClick = { finish() },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            } else if (isLink && sharedText.isNotBlank()) {
                                Text(
                                    text = sharedText,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = PeekitColors.MutedText,
                                    maxLines = 2,
                                )
                                Surface(
                                    color = PeekitColors.PaleCoral,
                                    shape = RoundedCornerShape(PeekitRadius.ThumbnailCompact),
                                ) {
                                    Text(
                                        text = "Only the link is saved. To search inside the video, download it and share the file.",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = PeekitColors.Ink,
                                        modifier = Modifier.padding(12.dp),
                                    )
                                }
                                OutlinedTextField(
                                    value = titleInput,
                                    onValueChange = { titleInput = it },
                                    label = { Text("Title (optional)") },
                                    singleLine = true,
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                OutlinedTextField(
                                    value = noteInput,
                                    onValueChange = { noteInput = it },
                                    label = { Text("Note (searchable)") },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    PeekitSecondaryButton(
                                        text = "Cancel",
                                        onClick = { finish() },
                                        modifier = Modifier.weight(1f),
                                    )
                                    PeekitPrimaryButton(
                                        text = "Save link",
                                        enabled = !saving,
                                        onClick = {
                                            saving = true
                                            scope.launch {
                                                saveLink(sharedText, titleInput, noteInput)
                                                savedMessage = "Link saved and searchable."
                                                saving = false
                                            }
                                        },
                                        modifier = Modifier.weight(1f),
                                    )
                                }
                            } else if (sharedStream != null) {
                                val meta = initialInfo ?: SharedMeta("Shared file", 0L)
                                val isVideo = mime.startsWith("video/")
                                Text(
                                    text = meta.name,
                                    style = MaterialTheme.typography.titleMedium,
                                    color = PeekitColors.Ink,
                                )
                                Text(
                                    text = "${if (isVideo) "Video" else "Image"} · ${formatFileSize(meta.sizeBytes)} · copied to app storage",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = PeekitColors.MutedText,
                                )
                                PeekitPrimaryButton(
                                    text = "Now",
                                    enabled = !saving,
                                    onClick = {
                                        saving = true
                                        scope.launch {
                                            val saved = copyAndQueueMedia(sharedStream, meta, isVideo, processNow = true)
                                            savedMessage = if (saved) "Saved and started processing." else COPY_FAILED
                                            saving = false
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                PeekitSecondaryButton(
                                    text = "While charging",
                                    enabled = !saving,
                                    onClick = {
                                        saving = true
                                        scope.launch {
                                            val saved = copyAndQueueMedia(sharedStream, meta, isVideo, processNow = false)
                                            savedMessage = if (saved) "Saved. Processing will start while charging." else COPY_FAILED
                                            saving = false
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                                PeekitSecondaryButton(
                                    text = "Cancel",
                                    onClick = { finish() },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            } else {
                                Text(
                                    text = "Nothing shareable was received.",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = PeekitColors.MutedText,
                                )
                                PeekitSecondaryButton(
                                    text = "Close",
                                    onClick = { finish() },
                                    modifier = Modifier.fillMaxWidth(),
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    private suspend fun saveLink(rawText: String, title: String, note: String) = withContext(Dispatchers.IO) {
        val urlRegex = Regex("https?://\\S+")
        val url = urlRegex.find(rawText)?.value ?: rawText.trim()
        val combined = "$title $note $url"
        savedLinkDao.insert(
            SavedLinkEntity(
                url = url,
                title = title.ifBlank { url },
                note = note,
                latinText = TextNormalizer.toLatinTransliteration(combined),
                createdAtMs = System.currentTimeMillis(),
            )
        )
    }

    private suspend fun copyAndQueueMedia(
        uri: Uri,
        meta: SharedMeta,
        isVideo: Boolean,
        processNow: Boolean,
    ): Boolean = withContext(Dispatchers.IO) {
        val sharedDir = File(filesDir, "shared_media").apply { mkdirs() }
        val safeName = meta.name.replace(Regex("[^a-zA-Z0-9._-]"), "_")
        val destFile = File(sharedDir, "${System.currentTimeMillis()}_$safeName")

        val copied = try {
            contentResolver.openInputStream(uri)?.use { input ->
                destFile.outputStream().use { output -> input.copyTo(output) }
            } ?: 0L
        } catch (e: IOException) {
            0L
        } catch (e: SecurityException) {
            0L
        }
        if (copied <= 0L) {
            destFile.delete()
            return@withContext false
        }

        val nowSec = System.currentTimeMillis() / 1000L
        val type = if (isVideo) MediaType.VIDEO else MediaType.IMAGE
        val mediaId = mediaDao.insert(
            MediaItemEntity(
                mediaStoreId = null,
                volume = "shared",
                contentUri = destFile.toUri().toString(),
                name = meta.name,
                nameNormalized = TextNormalizer.toLatinTransliteration(meta.name),
                folder = "Shared",
                type = type,
                durationMs = 0L,
                sizeBytes = destFile.length(),
                dateAddedSec = nowSec,
                dateModifiedSec = nowSec,
                source = MediaSource.SHARED,
                available = true,
            )
        )
        if (mediaId > 0L) {
            indexJobDao.upsert(
                IndexJobEntity(
                    mediaId = mediaId,
                    stage = if (isVideo) IndexStage.SPEECH else IndexStage.OCR,
                    status = IndexStatus.WAITING,
                    engineVersion = com.peekit.core.data.prefs.ENGINE_VERSION,
                    updatedAtMs = System.currentTimeMillis(),
                )
            )
        }
        if (processNow) scheduler.processNow() else scheduler.processInBackground()
        true
    }

    private fun querySharedMeta(uri: Uri): SharedMeta {
        var name = "Shared media"
        var size = 0L
        runCatching {
            contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)
                ?.use { c ->
                    if (c.moveToFirst()) {
                        val nIdx = c.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        val sIdx = c.getColumnIndex(OpenableColumns.SIZE)
                        if (nIdx >= 0) name = c.getString(nIdx) ?: name
                        if (sIdx >= 0) size = c.getLong(sIdx)
                    }
                }
        }
        return SharedMeta(name, size)
    }

    private companion object {
        const val COPY_FAILED = "Could not copy this file. Check your free storage and share it again."
    }

    private data class SharedMeta(val name: String, val sizeBytes: Long)
}
