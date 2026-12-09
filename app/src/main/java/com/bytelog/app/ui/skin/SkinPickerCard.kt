package com.bytelog.app.ui.skin

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Style
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Settings card: choose the skin, each option drawn as a little preview of its home screen. */
@Composable
fun SkinPickerCard(skin: AppSkin, onSkin: (AppSkin) -> Unit, modifier: Modifier = Modifier) {
    val cs = MaterialTheme.colorScheme
    com.bytelog.app.ui.components.CollapsibleCard("Skin", Icons.Default.Style, modifier, summary = skin.label, initiallyExpanded = true, spacing = 12.dp) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            AppSkin.entries.forEach { s ->
                val on = s == skin
                val border by animateColorAsState(if (on) cs.primary else cs.outlineVariant, label = "skin_border")
                val corner by animateDpAsState(if (on) 28.dp else 18.dp, spring(dampingRatio = 0.6f, stiffness = 380f), label = "skin_corner")
                Column(
                    Modifier.weight(1f).clip(RoundedCornerShape(corner)).border(if (on) 2.dp else 1.dp, border, RoundedCornerShape(corner))
                        .semantics { role = Role.RadioButton; this.selected = on }
                        .clickable { onSkin(s) }.padding(8.dp)
                ) {
                    Box(Modifier.fillMaxWidth().aspectRatio(0.62f).clip(RoundedCornerShape(14.dp))) {
                        Canvas(Modifier.fillMaxSize()) { drawPreview(s) }
                    }
                    Spacer(Modifier.height(8.dp))
                    Text(s.label, color = cs.onSurface, fontSize = 14.sp, fontWeight = if (on) FontWeight.Bold else FontWeight.Medium, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
                }
            }
        }
        Text(skin.tagline + ". Every skin has every feature; only the way it looks and feels changes.", color = cs.onSurfaceVariant, fontSize = 12.sp)
    }
}

private fun DrawScope.drawPreview(s: AppSkin) {
    val w = size.width; val h = size.height
    fun rr(x: Float, y: Float, rw: Float, rh: Float, c: Color, r: Float = 8f) = drawRoundRect(c, Offset(x * w, y * h), Size(rw * w, rh * h), CornerRadius(r * density))
    when (s) {
        AppSkin.CLASSIC -> {
            drawRect(Color(0xFFF2F3F5))
            drawCircle(Color(0x33CC3B17), w * 0.6f, Offset(w * 0.1f, h * 0.1f))
            drawCircle(Color(0xFFCC3B17), w * 0.2f, Offset(w * 0.5f, h * 0.2f), style = androidx.compose.ui.graphics.drawscope.Stroke(5f * density))
            for (i in 0..3) rr(0.08f, 0.4f + i * 0.13f, 0.84f, 0.1f, Color.White, 6f)
            drawCircle(Color(0xFFCC3B17), w * 0.09f, Offset(w * 0.8f, h * 0.9f))
        }
        AppSkin.EXPRESSIVE -> {
            drawRect(Color(0xFFFEF7FF))
            rr(0.06f, 0.08f, 0.88f, 0.28f, Color(0xFFEADDFF), 14f)
            val c = Offset(w * 0.32f, h * 0.22f); val r = w * 0.15f
            val path = Path()
            for (i in 0..72) {
                val a = i / 72f * 2 * PI.toFloat()
                val rr2 = r * (1 + 0.08f * cos(9 * a))
                val p = Offset(c.x + cos(a) * rr2, c.y + sin(a) * rr2)
                if (i == 0) path.moveTo(p.x, p.y) else path.lineTo(p.x, p.y)
            }
            drawPath(path, Color(0xFF6750A4))
            rr(0.06f, 0.4f, 0.28f, 0.12f, Color(0xFFECE6F0)); rr(0.36f, 0.4f, 0.28f, 0.12f, Color(0xFFECE6F0)); rr(0.66f, 0.4f, 0.28f, 0.12f, Color(0xFFECE6F0))
            rr(0.06f, 0.56f, 0.88f, 0.08f, Color(0xFFECE6F0), 10f); rr(0.06f, 0.655f, 0.88f, 0.06f, Color(0xFFF3EDF7), 3f)
            rr(0.1f, 0.8f, 0.55f, 0.07f, Color(0xFFEADDFF), 20f); rr(0.7f, 0.79f, 0.16f, 0.09f, Color(0xFF6750A4), 6f)
            rr(0f, 0.91f, 1f, 0.09f, Color(0xFFF3EDF7), 0f)
        }
        AppSkin.LIQUID -> {
            drawRect(Color(0xFFFEF7FF))
            rr(0.06f, 0.06f, 0.88f, 0.08f, Color(0xFFF3EDF7), 20f)
            val vy = 0.18f; val vh = 0.5f
            rr(0.06f, vy, 0.42f, vh, Color(0x73FFDAD6), 14f); rr(0.06f, vy + vh * 0.5f, 0.42f, vh * 0.5f, Color(0xB8FF8A80), 14f)
            rr(0.52f, vy, 0.42f, vh, Color(0x8CEADDFF), 14f); rr(0.52f, vy + vh * 0.3f, 0.42f, vh * 0.7f, Color(0xBFB39DDB), 14f)
            rr(0.06f, 0.72f, 0.42f, 0.05f, Color(0x66FFCC80), 20f); rr(0.52f, 0.72f, 0.42f, 0.05f, Color(0x66F48FB1), 20f)
            rr(0.06f, 0.8f, 0.88f, 0.14f, Color(0xB3D8F3F8), 16f); rr(0.06f, 0.8f, 0.55f, 0.14f, Color(0x8C4DD0E1), 16f)
        }
    }
}
