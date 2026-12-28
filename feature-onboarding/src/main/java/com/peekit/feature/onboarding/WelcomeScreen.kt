package com.peekit.feature.onboarding

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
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
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import com.peekit.core.ui.character.CharacterMood
import com.peekit.core.ui.character.PeekitCharacter
import com.peekit.core.ui.character.rememberReducedMotion
import com.peekit.core.ui.components.PeekitArt
import com.peekit.core.ui.components.PeekitPrimaryButton
import com.peekit.core.ui.components.PeekitSecondaryButton
import com.peekit.core.ui.components.StateNoticeCard
import com.peekit.core.ui.theme.PeekitColors
import com.peekit.core.ui.theme.PeekitRadius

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
    val reducedMotion = rememberReducedMotion()

    val launcher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestMultiplePermissions(),
    ) { grants ->
        val updated = currentMediaAccessLevel(context)
        accessLevel = updated
        val grantedFromDialog = grants.values.any { it }
        if (updated == MediaAccessLevel.NONE && !grantedFromDialog) {
            deniedOnce = true
        } else {
            onContinue(if (updated == MediaAccessLevel.NONE) MediaAccessLevel.PARTIAL else updated)
        }
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(PeekitColors.Cobalt)
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 24.dp, vertical = 20.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(250.dp),
            contentAlignment = Alignment.BottomCenter,
        ) {
            PeekitArt(
                name = "call",
                contentDescription = null,
                modifier = Modifier
                    .fillMaxWidth()
                    .height(210.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .align(Alignment.TopCenter),
            )
            PeekitCharacter(
                mood = CharacterMood.HAPPY,
                size = 84.dp,
                reducedMotion = reducedMotion,
                modifier = Modifier.align(Alignment.BottomCenter),
            )
        }

        Spacer(modifier = Modifier.height(8.dp))
        WelcomeWave()
        Spacer(modifier = Modifier.height(10.dp))
        Box(
            modifier = Modifier
                .clip(RoundedCornerShape(18.dp))
                .background(PeekitColors.Ground)
                .padding(horizontal = 18.dp, vertical = 8.dp),
        ) {
            Text(
                text = "deposit",
                style = MaterialTheme.typography.titleLarge,
                color = PeekitColors.Ink,
            )
        }

        Spacer(modifier = Modifier.height(28.dp))
        Text(
            text = "Find the moment",
            style = MaterialTheme.typography.displayLarge,
            color = PeekitColors.Ground,
            textAlign = TextAlign.Center,
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Type a word. Go straight to the second it was said or shown.",
            style = MaterialTheme.typography.bodyLarge,
            color = PeekitColors.PaleBlue,
            textAlign = TextAlign.Center,
        )

        Spacer(modifier = Modifier.height(24.dp))

        if (deniedOnce) {
            StateNoticeCard(
                title = "Media access is needed to search your library",
                message = "You can allow all videos and images, or choose selected items on Android 14+. Nothing leaves this phone.",
                icon = Icons.Outlined.Lock,
            )
            Spacer(modifier = Modifier.height(16.dp))
        } else if (accessLevel == MediaAccessLevel.PARTIAL) {
            StateNoticeCard(
                title = "Partial access granted",
                message = "Only the videos and images you selected will be indexed. You can change your selection anytime.",
                icon = Icons.Outlined.Lock,
                actionLabel = "Continue with selected",
                onAction = { onContinue(MediaAccessLevel.PARTIAL) },
            )
            Spacer(modifier = Modifier.height(16.dp))
        }

        PeekitPrimaryButton(
            text = "Choose folders",
            onClick = {
                if (accessLevel == MediaAccessLevel.NONE) {
                    launcher.launch(requiredMediaPermissions())
                } else {
                    onContinue(accessLevel)
                }
            },
            onDarkOrCobalt = true,
            modifier = Modifier.fillMaxWidth(),
        )
        if (accessLevel != MediaAccessLevel.NONE) {
            Spacer(modifier = Modifier.height(10.dp))
            PeekitSecondaryButton(
                text = if (accessLevel == MediaAccessLevel.PARTIAL) "Change selected media" else "Change media access",
                onClick = { launcher.launch(requiredMediaPermissions()) },
                modifier = Modifier.fillMaxWidth(),
            )
        }

        Spacer(modifier = Modifier.height(18.dp))
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(Icons.Outlined.Lock, contentDescription = null, tint = PeekitColors.Ground, modifier = Modifier.size(16.dp))
            Text(
                text = "Your files never leave this device",
                style = MaterialTheme.typography.bodyMedium,
                color = PeekitColors.Ground,
            )
        }
    }
}

@Composable
private fun WelcomeWave() {
    Canvas(
        modifier = Modifier
            .fillMaxWidth()
            .height(36.dp),
    ) {
        val bars = 28
        val step = size.width / bars
        val mid = size.height / 2f
        val heights = floatArrayOf(
            0.28f, 0.46f, 0.62f, 0.38f, 0.72f, 0.54f, 0.88f, 0.41f, 0.66f, 0.33f,
            0.79f, 0.51f, 0.44f, 0.91f, 0.58f, 0.36f, 0.70f, 0.48f, 0.82f, 0.40f,
            0.63f, 0.29f, 0.55f, 0.74f, 0.47f, 0.35f, 0.60f, 0.31f,
        )
        for (i in 0 until bars) {
            val h = size.height * heights[i]
            val x = i * step + step * 0.28f
            drawRoundRect(
                color = if (i < 16) PeekitColors.Ground else PeekitColors.PaleBlue.copy(alpha = 0.45f),
                topLeft = Offset(x, mid - h / 2f),
                size = Size(step * 0.38f, h),
                cornerRadius = CornerRadius(8f, 8f),
            )
        }
        drawRoundRect(
            color = PeekitColors.Yellow,
            topLeft = Offset(step * 15.2f, 0f),
            size = Size(5.dp.toPx(), size.height),
            cornerRadius = CornerRadius(4f, 4f),
        )
    }
}
