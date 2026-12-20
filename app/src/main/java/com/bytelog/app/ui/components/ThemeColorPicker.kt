package com.bytelog.app.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.bytelog.app.ui.theme.SeedScheme
import com.bytelog.app.ui.theme.ThemeColor
import com.bytelog.app.ui.theme.supportsDeviceColors

/**
 * Theme colour: wallpaper, Salt's own, or any colour picked from the swatches or
 * the hue and vividness sliders. The whole app (and the widgets) re-colour from the one choice.
 */
@Composable
fun ThemeColorPicker(color: ThemeColor, onColor: (ThemeColor) -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text("Theme colour", color = cs.onSurface, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        val custom = color as? ThemeColor.Custom
        val builtIn = color == ThemeColor.Default || (!supportsDeviceColors && custom == null)
        val options = buildList {
            if (supportsDeviceColors) add(Triple("Device", color == ThemeColor.Device, ThemeColor.Device))
            add(Triple("Built-in", builtIn, ThemeColor.Default))
            add(Triple("Custom", custom != null, custom ?: ThemeColor.Custom(ThemeColor.Presets.first())))
        }
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            options.forEachIndexed { i, (label, selected, value) ->
                val bg by animateColorAsState(if (selected) cs.primary else cs.surfaceContainerHigh, label = "tc_bg")
                val outer = 20.dp; val inner = 6.dp
                val shape = when (i) {
                    0 -> RoundedCornerShape(topStart = outer, bottomStart = outer, topEnd = inner, bottomEnd = inner)
                    options.lastIndex -> RoundedCornerShape(topStart = inner, bottomStart = inner, topEnd = outer, bottomEnd = outer)
                    else -> RoundedCornerShape(inner)
                }
                Box(
                    Modifier.weight(1f).height(44.dp).pressBounce(0.94f).clip(if (selected) RoundedCornerShape(outer) else shape).background(bg)
                        .semantics { role = Role.RadioButton; this.selected = selected }
                        .clickable { onColor(value) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(label, color = if (selected) cs.onPrimary else cs.onSurface, fontSize = 14.sp,
                        fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium)
                }
            }
        }
        Text(
            when (if (builtIn) ThemeColor.Default else color) {
                ThemeColor.Device -> "Colours from your wallpaper."
                ThemeColor.Default -> "Salt’s built-in tomato accent."
                is ThemeColor.Custom -> "Your colour, with matching tones for every surface."
            } + if (!supportsDeviceColors) " Wallpaper colours need Android 12 or later." else "",
            color = cs.onSurfaceVariant, fontSize = 12.sp
        )
        // Swatches: one tap picks a colour
        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            items(ThemeColor.Presets) { argb ->
                val c = Color(argb)
                val on = custom?.argb == argb
                Box(
                    Modifier
                        .size(36.dp)
                        .clip(CircleShape)
                        .background(c)
                        .border(if (on) 3.dp else 0.dp, if (on) cs.onSurface else Color.Transparent, CircleShape)
                        .semantics { contentDescription = "Theme colour #%06X".format(argb and 0xFFFFFF); role = Role.RadioButton; selected = on }
                        .clickable { onColor(ThemeColor.Custom(argb)) },
                    contentAlignment = Alignment.Center
                ) {
                    if (on) Icon(Icons.Default.Check, null, tint = if (c.luminance() > 0.5f) Color.Black else Color.White, modifier = Modifier.size(18.dp))
                }
            }
        }
        AnimatedVisibility(custom != null) {
            if (custom != null) CustomColorSliders(custom.argb) { onColor(ThemeColor.Custom(it)) }
        }
    }
}

/** Hue and vividness sliders; the theme updates when a slider is let go, the preview while dragging. */
@Composable
private fun CustomColorSliders(argb: Int, onPick: (Int) -> Unit) {
    val cs = MaterialTheme.colorScheme
    val start = remember(argb) { SeedScheme.seedOf(Color(argb)) }
    var hue by remember { mutableFloatStateOf(start.hue) }
    var vivid by remember { mutableFloatStateOf(((start.chroma - 8f) / 92f).coerceIn(0f, 1f)) }
    // Until a slider moves, the preview is exactly the picked colour (a swatch's own hex)
    var moved by remember { mutableStateOf(false) }
    // A swatch tap moves the sliders to the new colour
    LaunchedEffect(argb) { hue = start.hue; vivid = ((start.chroma - 8f) / 92f).coerceIn(0f, 1f); moved = false }
    val preview = if (moved) SeedScheme.fromHue(hue, vivid) else Color(argb)
    Column(Modifier.fillMaxWidth().padding(top = 4.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(40.dp).clip(RoundedCornerShape(14.dp)).background(preview))
            Spacer(Modifier.width(10.dp))
            Column {
                Text("Pick any colour", color = cs.onSurface, fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
                Text("#%06X".format(preview.toArgb() and 0xFFFFFF), color = cs.onSurfaceVariant, fontSize = 12.sp)
            }
        }
        GradientSlider(
            label = "Hue", value = hue / 360f,
            stops = (0..12).map { SeedScheme.fromHue(it * 30f, vivid.coerceAtLeast(0.5f)) },
            thumb = preview,
            onChange = { hue = it * 360f; moved = true }, onDone = { onPick(SeedScheme.fromHue(hue, vivid).toArgb()) }
        )
        GradientSlider(
            label = "Vividness", value = vivid,
            stops = listOf(SeedScheme.fromHue(hue, 0f), SeedScheme.fromHue(hue, 1f)),
            thumb = preview,
            onChange = { vivid = it; moved = true }, onDone = { onPick(SeedScheme.fromHue(hue, vivid).toArgb()) }
        )
    }
}

@Composable
private fun GradientSlider(label: String, value: Float, stops: List<Color>, thumb: Color, onChange: (Float) -> Unit, onDone: () -> Unit) {
    Box(Modifier.fillMaxWidth().height(36.dp), contentAlignment = Alignment.Center) {
        Box(Modifier.fillMaxWidth().padding(horizontal = 10.dp).height(12.dp).clip(CircleShape).background(Brush.horizontalGradient(stops)))
        Slider(
            value = value, onValueChange = onChange, onValueChangeFinished = onDone,
            colors = SliderDefaults.colors(thumbColor = thumb, activeTrackColor = Color.Transparent, inactiveTrackColor = Color.Transparent,
                activeTickColor = Color.Transparent, inactiveTickColor = Color.Transparent),
            modifier = Modifier.fillMaxWidth().semantics { contentDescription = label }
        )
    }
}
