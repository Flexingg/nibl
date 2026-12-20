package com.bytelog.app.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.bytelog.app.ui.theme.ColorStyle
import com.bytelog.app.ui.theme.SaltSheet
import com.bytelog.app.ui.theme.ThemeColor
import com.bytelog.app.ui.theme.byteColorScheme

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun MaterialStylePicker(current: ColorStyle, source: ThemeColor, select: (ColorStyle) -> Unit) {
    var open by rememberSaveable { mutableStateOf(false) }
    val cs = MaterialTheme.colorScheme
    val dark = cs.surface.luminance() < 0.5f
    Row(
        Modifier.fillMaxWidth().pressBounce().clip(MaterialTheme.shapes.large)
            .background(if (current.isMaterial) cs.secondaryContainer else cs.surfaceContainerHigh)
            .clickable(role = Role.Button) { open = true }.padding(14.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (current.isMaterial) PaletteSample(cs) else Icon(Icons.Default.Palette, null, tint = cs.primary)
        Text(if (current.isMaterial) current.label else "Material styles", Modifier.weight(1f),
            style = MaterialTheme.typography.titleSmall,
            color = if (current.isMaterial) cs.onSecondaryContainer else cs.onSurface)
        Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, null)
    }
    if (!open) return
    SaltSheet({ open = false }, rememberModalBottomSheetState(skipPartiallyExpanded = true)) {
        Text("Material styles", Modifier.padding(horizontal = 20.dp, vertical = 12.dp),
            style = MaterialTheme.typography.headlineSmall)
        val styles = remember { ColorStyle.entries.filter { it.isMaterial } }
        LazyColumn(
            Modifier.fillMaxWidth().selectableGroup(),
            contentPadding = PaddingValues(start = 14.dp, end = 14.dp, bottom = 20.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            items(styles, key = { it.name }) { style ->
                val selected = current == style
                val preview = byteColorScheme(
                    darkTheme = dark, dynamicColor = source == ThemeColor.Device,
                    seedColor = (source as? ThemeColor.Custom)?.let { androidx.compose.ui.graphics.Color(it.argb) },
                    colorStyle = style
                )
                val ink = if (selected) cs.onPrimaryContainer else cs.onSurface
                Row(
                    Modifier.fillMaxWidth().pressBounce(0.98f).clip(MaterialTheme.shapes.large)
                        .background(if (selected) cs.primaryContainer else cs.surfaceContainer)
                        .selectable(selected, role = Role.RadioButton) { select(style); open = false }
                        .padding(16.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(14.dp)
                ) {
                    PaletteSample(preview)
                    Column(Modifier.weight(1f)) {
                        Text(style.label, style = MaterialTheme.typography.titleMedium, color = ink, fontWeight = FontWeight.SemiBold)
                        Text(style.description, style = MaterialTheme.typography.bodySmall,
                            color = if (selected) ink else cs.onSurfaceVariant)
                    }
                    if (selected) Icon(Icons.Default.Check, null, tint = ink)
                }
            }
        }
    }
}

/** Preview actual role colours, including the surface behind the three accents. */
@Composable
private fun PaletteSample(scheme: ColorScheme) {
    Canvas(Modifier.size(48.dp).background(scheme.surfaceContainerHighest, MaterialTheme.shapes.medium)
        .padding(6.dp).clip(CircleShape)) {
        drawRect(scheme.primary)
        val half = Size(size.width / 2, size.height / 2)
        drawRect(scheme.secondary, Offset(0f, half.height), half)
        drawRect(scheme.tertiary, Offset(half.width, half.height), half)
    }
}
