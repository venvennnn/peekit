package com.peekit.core.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.PlayArrow
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.peekit.core.ui.theme.PeekitColors
import com.peekit.core.ui.theme.PeekitRadius

/** Opens the year in photos. */
@Composable
fun YearCard(onOpen: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(PeekitRadius.Card))
            .background(PeekitColors.Cobalt)
            .clickable(role = Role.Button, onClick = onOpen)
            .padding(18.dp)
            .testTag("year-card"),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        Column(modifier = Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text("Your year in photos", style = MaterialTheme.typography.titleLarge, color = PeekitColors.Ground)
            Text(
                "See your busiest day, your hour and your colour.",
                style = MaterialTheme.typography.bodyMedium,
                color = PeekitColors.Ground,
            )
        }
        Icon(
            Icons.Outlined.PlayArrow,
            contentDescription = null,
            tint = PeekitColors.Ink,
            modifier = Modifier
                .clip(RoundedCornerShape(14.dp))
                .background(PeekitColors.Yellow)
                .padding(10.dp)
                .size(26.dp),
        )
    }
}
