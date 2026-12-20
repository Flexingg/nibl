package com.bytelog.app.ui.components

import androidx.compose.material.icons.filled.Palette
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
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
import com.bytelog.app.ui.theme.ThemeMode
import com.bytelog.app.ui.theme.ColorStyle
import androidx.compose.foundation.layout.heightIn
import com.bytelog.app.ui.theme.supportsDeviceColors

/** Settings card: light/dark/system, size, and the theme colour (wallpaper, built-in or picked). */
@Composable
fun AppearanceCard(
    mode: ThemeMode,
    themeColor: com.bytelog.app.ui.theme.ThemeColor,
    onMode: (ThemeMode) -> Unit,
    onThemeColor: (com.bytelog.app.ui.theme.ThemeColor) -> Unit,
    modifier: Modifier = Modifier,
    reduceTransparency: Boolean = false,
    onReduceTransparency: (Boolean) -> Unit = {},
    uiSize: com.bytelog.app.ui.theme.UiSize = com.bytelog.app.ui.theme.UiSize.DEFAULT,
    onUiSize: (com.bytelog.app.ui.theme.UiSize) -> Unit = {},
    colorStyle: ColorStyle = ColorStyle.BALANCED,
    onStyle: (ColorStyle) -> Unit = {}
) {
    val cs = MaterialTheme.colorScheme
    val summary = listOfNotNull(
        when (mode) { ThemeMode.SYSTEM -> "System theme"; ThemeMode.LIGHT -> "Light"; ThemeMode.DARK -> "Dark" },
        colorStyle.label,
        if (!colorStyle.usesSeed) null else when (themeColor) {
            com.bytelog.app.ui.theme.ThemeColor.Device -> if (supportsDeviceColors) "device colours" else null
            com.bytelog.app.ui.theme.ThemeColor.Default -> null
            is com.bytelog.app.ui.theme.ThemeColor.Custom -> "custom colour"
        },
        uiSize.label.takeIf { uiSize != com.bytelog.app.ui.theme.UiSize.DEFAULT }
    ).joinToString(" · ")
    CollapsibleCard("Appearance", androidx.compose.material.icons.Icons.Default.Palette, modifier, summary = summary, spacing = 12.dp) {
        // Connected segmented choice
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            val options = listOf(ThemeMode.SYSTEM to "System", ThemeMode.LIGHT to "Light", ThemeMode.DARK to "Dark")
            options.forEachIndexed { i, (m, label) ->
                val selected = m == mode
                val bg by animateColorAsState(if (selected) cs.primary else cs.surfaceContainerHigh, label = "mode_bg")
                val fg = if (selected) cs.onPrimary else cs.onSurface
                val outer = 20.dp; val inner = 6.dp
                val shape = when (i) {
                    0 -> RoundedCornerShape(topStart = outer, bottomStart = outer, topEnd = inner, bottomEnd = inner)
                    options.lastIndex -> RoundedCornerShape(topStart = inner, bottomStart = inner, topEnd = outer, bottomEnd = outer)
                    else -> RoundedCornerShape(inner)
                }
                Box(
                    Modifier
                        .weight(1f)
                        .height(44.dp)
                        .pressBounce(0.94f)
                        .clip(if (selected) RoundedCornerShape(outer) else shape)
                        .background(bg)
                        .semantics { role = Role.RadioButton; this.selected = selected }
                        .pressBounce(0.93f).clickable { onMode(m) },
                    contentAlignment = Alignment.Center
                ) {
                    Text(label, color = fg, fontSize = 14.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium)
                }
            }
        }
        // Size: how much fits on screen
        Text("Size", color = cs.onSurface, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
            val sizes = com.bytelog.app.ui.theme.UiSize.entries
            sizes.forEachIndexed { i, size ->
                val selected = size == uiSize
                val bg by animateColorAsState(if (selected) cs.primary else cs.surfaceContainerHigh, label = "size_bg")
                val outer = 20.dp; val inner = 6.dp
                val shape = when (i) {
                    0 -> RoundedCornerShape(topStart = outer, bottomStart = outer, topEnd = inner, bottomEnd = inner)
                    sizes.lastIndex -> RoundedCornerShape(topStart = inner, bottomStart = inner, topEnd = outer, bottomEnd = outer)
                    else -> RoundedCornerShape(inner)
                }
                Box(
                    Modifier.weight(1f).height(44.dp).pressBounce(0.94f).clip(if (selected) RoundedCornerShape(outer) else shape).background(bg)
                        .semantics { role = Role.RadioButton; this.selected = selected }
                        .clickable { onUiSize(size) },
                    contentAlignment = Alignment.Center
                ) {
                    // Each option is drawn at its own size, so the choice previews itself
                    Text(size.label, color = if (selected) cs.onPrimary else cs.onSurface,
                        fontSize = (14f * size.scale / uiSize.scale).sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium)
                }
            }
        }
        Text("Smaller sizes fit more on screen. Your phone's own text size still applies.", color = cs.onSurfaceVariant, fontSize = 12.sp)
        Text("Colour style", style = MaterialTheme.typography.titleMedium, color = cs.onSurface)
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
            ColorStyle.entries.filterNot { it.isMaterial }.forEach { style ->
                val selected = colorStyle == style
                Box(Modifier.weight(1f).heightIn(min = 48.dp).pressBounce()
                    .clip(RoundedCornerShape(if (selected) 26.dp else 14.dp))
                    .background(if (selected) cs.primary else cs.surfaceContainerHigh)
                    .semantics { this.selected = selected }
                    .clickable(role = Role.RadioButton) { onStyle(style) }.padding(vertical = 8.dp),
                    contentAlignment = Alignment.Center) {
                    Text(style.label, color = if (selected) cs.onPrimary else cs.onSurface,
                        fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
                }
            }
        }
        MaterialStylePicker(colorStyle, themeColor, onStyle)
        Text(colorStyle.description, color = cs.onSurfaceVariant, style = MaterialTheme.typography.bodySmall)
        if (colorStyle.usesSeed) ThemeColorPicker(themeColor, onThemeColor)
        Row(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(16.dp)).clickable { onReduceTransparency(!reduceTransparency) }.padding(vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text("Reduce transparency", color = cs.onSurface, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
                Text("Solid bars and menus instead of frosted glass. Easier to read.", color = cs.onSurfaceVariant, fontSize = 12.sp)
            }
            Switch(checked = reduceTransparency, onCheckedChange = onReduceTransparency)
        }
    }
}
