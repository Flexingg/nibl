package com.bytelog.app.ui.components

import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bytelog.app.data.repository.SettingsRepository
import com.bytelog.app.util.PhotoUploadQuality
import kotlinx.coroutines.launch

/** Settings card: how much detail photos keep when they're sent to an AI (chat, meal photos, labels, receipts). */
@Composable
fun PhotoQualityCard(settings: SettingsRepository, modifier: Modifier = Modifier) {
    val scope = rememberCoroutineScope()
    val current by settings.photoUploadQuality.collectAsState(initial = PhotoUploadQuality.DEFAULT)
    PhotoQualityCardContent(current, onChange = { scope.launch { settings.savePhotoUploadQuality(it) } }, modifier)
}

@Composable
fun PhotoQualityCardContent(current: PhotoUploadQuality, onChange: (PhotoUploadQuality) -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    CollapsibleCard("AI photo quality", Icons.Default.PhotoCamera, modifier, summary = current.description, spacing = 12.dp) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            val options = PhotoUploadQuality.entries
            options.forEachIndexed { i, q ->
                val selected = q == current
                val bg by animateColorAsState(if (selected) cs.secondaryContainer else cs.surfaceContainerHighest, label = "photo_q_bg")
                val outer = 20.dp; val inner = 6.dp
                val shape = when (i) {
                    0 -> RoundedCornerShape(topStart = outer, bottomStart = outer, topEnd = inner, bottomEnd = inner)
                    options.lastIndex -> RoundedCornerShape(topStart = inner, bottomStart = inner, topEnd = outer, bottomEnd = outer)
                    else -> RoundedCornerShape(inner)
                }
                Box(
                    Modifier.weight(1f).height(44.dp).pressBounce(0.94f).clip(if (selected) RoundedCornerShape(outer) else shape).background(bg)
                        .semantics { role = Role.RadioButton; this.selected = selected }
                        .clickable { onChange(q) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(q.label, color = if (selected) cs.onSecondaryContainer else cs.onSurface,
                        fontSize = 14.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium)
                }
            }
        }
        Text(
            "${current.description}. Photos you send to ${com.bytelog.app.Brand.pick("Sparky or the research assistant", "the AI")} (chat, meal photos, " +
                "nutrition labels, receipts) are resized to this before upload. Raise it if the AI can't read small print.",
            color = cs.onSurfaceVariant, fontSize = 12.sp
        )
    }
}
