package com.momentiko.feature.onboarding

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.PermMedia
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.momentiko.core.ui.R as UiR
import com.momentiko.core.ui.components.MomentikoPrimaryButton
import com.momentiko.core.ui.components.MomentikoSecondaryButton
import com.momentiko.core.ui.components.PrivacyBadge
import com.momentiko.core.ui.components.StateNoticeCard
import com.momentiko.core.ui.theme.MomentikoColors
import com.momentiko.core.ui.theme.MomentikoRadius

enum class MediaAccessLevel {
    NONE,
    PARTIAL,
    FULL,
}

fun requiredMediaPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE -> arrayOf(
        Manifest.permission.READ_MEDIA_VIDEO,
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
    )
    Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU -> arrayOf(
        Manifest.permission.READ_MEDIA_VIDEO,
        Manifest.permission.READ_MEDIA_IMAGES,
    )
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

fun currentMediaAccessLevel(context: android.content.Context): MediaAccessLevel {
    return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
        val hasVideo = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED
        val hasImages = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
        val hasSelected = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) == PackageManager.PERMISSION_GRANTED
        when {
            hasVideo && hasImages -> MediaAccessLevel.FULL
            hasSelected || hasVideo || hasImages -> MediaAccessLevel.PARTIAL
            else -> MediaAccessLevel.NONE
        }
    } else if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        val hasVideo = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_VIDEO) == PackageManager.PERMISSION_GRANTED
        val hasImages = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_MEDIA_IMAGES) == PackageManager.PERMISSION_GRANTED
        if (hasVideo || hasImages) MediaAccessLevel.FULL else MediaAccessLevel.NONE
    } else {
        val hasExt = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_EXTERNAL_STORAGE) == PackageManager.PERMISSION_GRANTED
        if (hasExt) MediaAccessLevel.FULL else MediaAccessLevel.NONE
    }
}

@Composable
fun WelcomeScreen(
    onContinue: (MediaAccessLevel) -> Unit,
) {
    val context = LocalContext.current
    var accessLevel by remember { mutableStateOf(currentMediaAccessLevel(context)) }
    var deniedOnce by remember { mutableStateOf(false) }

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { _ ->
        val updated = currentMediaAccessLevel(context)
        accessLevel = updated
        if (updated == MediaAccessLevel.NONE) {
            deniedOnce = true
        } else {
            onContinue(updated)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(MomentikoColors.Ground)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 28.dp),
        verticalArrangement = Arrangement.spacedBy(20.dp),
    ) {
        Text(
            text = "Step 1 of 2",
            style = MaterialTheme.typography.labelMedium,
            color = MomentikoColors.MutedText,
        )

        WelcomeIllustration(
            modifier = Modifier
                .fillMaxWidth()
                .height(210.dp),
        )

        Text(
            text = "Search inside your videos and screenshots",
            style = MaterialTheme.typography.displayMedium,
            color = MomentikoColors.Ink,
        )

        Text(
            text = "${stringResource(UiR.string.app_name)} takes you to the exact second a word was said or shown.",
            style = MaterialTheme.typography.bodyLarge,
            color = MomentikoColors.MutedText,
        )

        Surface(
            color = MomentikoColors.PaleMint,
            shape = RoundedCornerShape(MomentikoRadius.Card),
            border = BorderStroke(1.dp, MomentikoColors.Mint),
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp),
            ) {
                PrivacyBadge()
                Text(
                    text = stringResource(UiR.string.privacy_local_statement),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MomentikoColors.Ink,
                )
            }
        }

        if (deniedOnce) {
            StateNoticeCard(
                title = "Media access is needed to search your library",
                message = "You can allow all videos and images, or choose selected items on Android 14+. Nothing leaves this phone.",
                icon = Icons.Outlined.PermMedia,
            )
        } else if (accessLevel == MediaAccessLevel.PARTIAL) {
            StateNoticeCard(
                title = "Partial access granted",
                message = "Only the videos and images you selected will be indexed. You can change your selection anytime.",
                icon = Icons.Outlined.Lock,
                actionLabel = "Continue with selected",
                onAction = { onContinue(MediaAccessLevel.PARTIAL) },
            )
        }

        Spacer(modifier = Modifier.weight(1f))

        MomentikoPrimaryButton(
            text = if (accessLevel == MediaAccessLevel.PARTIAL) "Change selected media" else "Allow access to media",
            onClick = { launcher.launch(requiredMediaPermissions()) },
            modifier = Modifier.fillMaxWidth(),
        )
        if (accessLevel == MediaAccessLevel.FULL) {
            MomentikoSecondaryButton(
                text = "Continue",
                onClick = { onContinue(MediaAccessLevel.FULL) },
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

@Composable
private fun WelcomeIllustration(modifier: Modifier = Modifier) {
    Surface(
        modifier = modifier,
        color = MomentikoColors.Ink,
        shape = RoundedCornerShape(MomentikoRadius.Panel),
    ) {
        Box(contentAlignment = Alignment.Center) {
            Canvas(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(140.dp)
                    .padding(horizontal = 28.dp),
            ) {
                val barCount = 18
                val step = size.width / barCount
                val heights = listOf(0.24f, 0.42f, 0.65f, 0.35f, 0.50f, 0.85f, 0.95f, 0.62f, 0.38f, 0.72f, 0.46f, 0.28f, 0.58f, 0.78f, 0.44f, 0.32f, 0.52f, 0.30f)
                val mid = size.height / 2f
                for (i in 0 until barCount) {
                    val h = size.height * heights[i]
                    val x = i * step + step * 0.2f
                    val color = when {
                        i in 5..6 -> MomentikoColors.Yellow
                        i in 12..13 -> MomentikoColors.Coral
                        i < 5 -> MomentikoColors.Cobalt
                        else -> MomentikoColors.InkBorder
                    }
                    drawRoundRect(
                        color = color,
                        topLeft = Offset(x, mid - h / 2f),
                        size = Size(step * 0.58f, h),
                        cornerRadius = CornerRadius(6.dp.toPx(), 6.dp.toPx()),
                    )
                }
                // Yellow playhead line
                drawRoundRect(
                    color = MomentikoColors.Yellow,
                    topLeft = Offset(step * 6.0f, 0f),
                    size = Size(4.dp.toPx(), size.height),
                    cornerRadius = CornerRadius(2.dp.toPx(), 2.dp.toPx()),
                )
            }
        }
    }
}
