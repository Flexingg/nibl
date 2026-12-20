package com.bytelog.app.ui.splash

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.*
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.drawscope.*
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.*
import androidx.compose.ui.text.font.FontWeight
import com.bytelog.app.Brand
import com.bytelog.app.ui.diary.BlobShape
import com.bytelog.app.ui.diary.blobPath
import com.bytelog.app.ui.theme.LocalReduceMotion
import com.bytelog.app.ui.theme.SaltDisplay
import kotlin.math.*

private const val DURATION_MS = 1720
private const val REVEAL = 1.12f
private const val FLIGHT = 0.36f
private const val PI_F = PI.toFloat()
private val Cream = Color(0xFFFFF7E8)
private val Purple = Color(0xFFBF9AFF)
private val Mint = Color(0xFF92F4C7)
private val Grain = BlobShape.SQUIRCLE.radii()
private val Flower = BlobShape.FLOWER8.radii()
private val LettersX = floatArrayOf(265f, 379f, 466f, 533f)
private val Glints = listOf(Offset(190f, 820f), Offset(536f, 675f), Offset(718f, 823f), Offset(249f, 715f))

// Only installed during launch. Keep the real button laid out but hidden under its animated twin.
internal val LocalSplashFab = compositionLocalOf<MutableState<LayoutCoordinates?>?> { null }

@Composable
internal fun Modifier.splashLanding(): Modifier {
    val landing = LocalSplashFab.current ?: return this
    return onGloballyPositioned { landing.value = it }.alpha(0f)
}

private fun ease(value: Float): Float {
    val p = value.coerceIn(0f, 1f)
    return p * p * (3 - 2 * p)
}

private fun springAt(t: Float, decay: Float, frequency: Float) =
    1f - exp(-decay * t) * (cos(frequency * t) + decay / frequency * sin(frequency * t))

/** The last grain springs off the underline, opens the live app and becomes the diary's add button. */
@Composable
fun AnimatedSplashScreen(onSplashFinished: () -> Unit) {
    val reduce = LocalReduceMotion.current
    val clock = remember { Animatable(0f) }
    val onFinish by rememberUpdatedState(onSplashFinished)
    var finished by remember { mutableStateOf(false) }
    fun finish() {
        if (!finished) {
            finished = true
            onFinish()
        }
    }
    LaunchedEffect(reduce) {
        // Bound the lifetime of the touch-blocking overlay even if animation frames stall.
        if (!reduce) kotlinx.coroutines.withTimeoutOrNull(2500L) {
            clock.animateTo(DURATION_MS / 1000f, tween(DURATION_MS, easing = LinearEasing))
        }
        finish()
    }
    if (finished || reduce) return
    val landing = LocalSplashFab.current
    val colors = MaterialTheme.colorScheme
    val measurer = rememberTextMeasurer()
    // The wordmark is artwork in the same 800-unit coordinate system as the illustration.
    val textSize = with(LocalDensity.current) { 178f.toSp() }
    val letters = remember(measurer, textSize) {
        val style = TextStyle(fontFamily = SaltDisplay, fontWeight = FontWeight.ExtraBold, fontSize = textSize)
        "Salt".map { measurer.measure(it.toString(), style) }
    }
    // Once the grain lands, only its decorative spring remains. Let the actual controls
    // own the entire gesture, including a hold that continues after the splash leaves.
    val landed by remember(landing) {
        derivedStateOf { clock.value >= REVEAL + FLIGHT && landing?.value?.isAttached == true }
    }
    val input = if (landed) Modifier else Modifier
        .semantics { contentDescription = "${Brand.APP}. Tap to skip" }
        .clickable(remember { MutableInteractionSource() }, indication = null, onClick = ::finish)
    Canvas(Modifier.fillMaxSize().then(input)) {
        val t = clock.value
        val unit = min(size.width / 800f, size.height / 860f)
        if (unit <= 0f) return@Canvas
        val origin = center - Offset(400f, 860f) * unit
        val revealCenter = origin + Offset(648f, 930f) * unit
        val radius = hypot(max(revealCenter.x, size.width - revealCenter.x),
            max(revealCenter.y, size.height - revealCenter.y)) * ease((t - REVEAL) / 0.50f)
        val opening = Path().apply { if (radius > 0) addOval(Rect(revealCenter, radius)) }
        clipPath(opening, ClipOp.Difference) {
            drawRect(Brush.radialGradient(listOf(Color(0xFF2B1D41), Color(0xFF110D1A)), center, size.maxDimension * 0.54f))
            withTransform({ translate(origin.x, origin.y); scale(unit, unit, Offset.Zero) }) {
                if (t < 0.56f) drawShaker(t)
                drawWordmark(t, letters)
            }
        }
        val target = landing?.value?.takeIf { it.isAttached }?.boundsInRoot()?.takeUnless { it.isEmpty }
        val end = target?.let { (it.center - origin) / unit }
        withTransform({ translate(origin.x, origin.y); scale(unit, unit, Offset.Zero) }) {
            drawCrystal(t, end, target?.width?.div(2.18f * unit) ?: 0f, colors.primary, colors.onPrimary)
        }
    }
}

private fun DrawScope.drawShaker(t: Float) {
    val exit = ease((t - 0.34f) / 0.22f)
    val pop = springAt(t, 13f, 25f)
    val s = 0.42f * pop * (1f - exit * 0.3f)
    if (s <= 0f) return
    val edge = Purple.copy(alpha = 1f - exit)
    val ink = Color(0xFF38274E).copy(alpha = 1f - exit)
    val leaf = Mint.copy(alpha = 1f - exit)
    val angle = 31f + 18f * exp(-((t - 0.18f) / 0.048f).pow(2)) - 7f * exp(-((t - 0.255f) / 0.055f).pow(2))
    withTransform({
        translate(462f, 694f - 75f * exit + 35f * (1f - pop))
        rotate(angle, Offset.Zero)
        scale(s, s, Offset.Zero)
    }) {
        drawRoundRect(ink, Offset(-126f, -229f), Size(252f, 313f), CornerRadius(65f))
        drawRoundRect(edge, Offset(-126f, -229f), Size(252f, 313f), CornerRadius(65f), style = Stroke(18f))
        drawRoundRect(ink, Offset(-102f, 78f), Size(204f, 44f), CornerRadius(14f))
        drawRoundRect(edge, Offset(-102f, 78f), Size(204f, 44f), CornerRadius(14f), style = Stroke(16f))
        drawRoundRect(edge, Offset(-137f, 112f), Size(274f, 98f), CornerRadius(43f))
        for (i in -1..1) drawCircle(ink, 12f, Offset(62f * i, 161f))
        drawLine(edge, Offset(-91f, -139f), Offset(-91f, -30f), 9f, StrokeCap.Round)
        drawPath(Path().apply {
            moveTo(-26f, -54f)
            cubicTo(-82f, -124f, 6f, -145f, 40f, -156f)
            cubicTo(54f, -100f, 39f, -42f, -14f, -54f)
            lineTo(20f, -120f)
            close()
        }, leaf)
        drawLine(leaf, Offset(-27f, -36f), Offset(0f, -91f), 9f, StrokeCap.Round)
    }
}

private fun wave(t: Float, x: Float): Float {
    val dt = t - 0.48f
    val sag = if (dt < 0f) 0f else 59f * exp(-9f * dt) * sin(32f * dt)
    val ripple = sin(x * 4 * PI_F - 14 * t) * (5 + 14 * exp(-6 * abs(dt)))
    return 958f + (sag + ripple) * cos(PI_F * x / 2).pow(2)
}

private fun DrawScope.drawWordmark(t: Float, letters: List<TextLayoutResult>) {
    val reach = ease((t - 0.035f) / 0.25f)
    if (reach > 0f) {
        val path = Path()
        for (i in -70..70) {
            val x = reach * i / 70
            if (i == -70) path.moveTo(400 + 214 * x, wave(t, x))
            else path.lineTo(400 + 214 * x, wave(t, x))
        }
        drawPath(path, lerp(Purple, Mint, ease((t - 0.48f) / 0.21f)), style = Stroke(12f, cap = StrokeCap.Round))
    }
    letters.forEachIndexed { i, letter ->
        val dt = t - 0.56f - 0.035f * i
        if (dt > 0f) {
            val rest = 1f - springAt(dt, 12f, 26f)
            withTransform({
                translate(LettersX[i], 840 + rest * 79)
                rotate((8 - 5 * i) * rest, Offset.Zero)
                scale(1f - 0.08f * rest, 1f - 0.4f * rest, Offset.Zero)
            }) {
                drawText(letter, Cream.copy(alpha = ease(dt / 0.075f)), Offset(-letter.size.width / 2f, 64f - letter.firstBaseline))
            }
        }
    }
    Glints.forEachIndexed { i, pos ->
        val p = ((t - 0.55f - i * 0.023f) / 0.53f).coerceIn(0f, 1f)
        val r = (if (i < 2) 18f else 10f) * sin(PI_F * p)
        if (r > 0f) translate(pos.x, pos.y + 78f * (1 - p).pow(2)) {
            drawPath(Path().apply {
                moveTo(0f, -r); quadraticBezierTo(0f, 0f, r, 0f); quadraticBezierTo(0f, 0f, 0f, r)
                quadraticBezierTo(0f, 0f, -r, 0f); quadraticBezierTo(0f, 0f, 0f, -r)
            }, if (i % 2 == 0) Purple else Mint)
        }
    }
    val p = (t - 0.505f) / 0.44f
    if (p in 0f..1f) for (i in 0..3) {
        val x = 400 + (if (i % 2 == 0) 1 else -1) * (90 + i * 26) * p
        val y = 964 - (55 + i * 19) * 4 * p * (1 - p)
        val r = (5 + i % 3) * sin(PI_F * p)
        if (r > 0f) drawRoundRect(if (i % 3 == 0) Cream else Purple, Offset(x - r, y - r), Size(2*r, 2*r), CornerRadius(2f))
    }
}

private fun DrawScope.drawCrystal(t: Float, end: Offset?, endRadius: Float, accent: Color, ink: Color) {
    if (t <= 0.205f) return
    val pos: Offset
    val radius: Float
    val turns: Float
    when {
        t < 0.48f -> {
            val p = (t - 0.205f) / 0.275f
            pos = Offset(381 + 19 * p, 758 + 176 * p * p)
            radius = 25 * ease(p * 3.5f)
            turns = p * 0.76f
        }
        t < 0.585f -> {
            pos = Offset(400f, wave(t, 0f) - 25)
            radius = 25f
            turns = 0.76f
        }
        t < REVEAL -> {
            val p = (t - 0.585f) / (REVEAL - 0.585f)
            pos = Offset(400 + 248 * (1 - (1 - p).pow(3)), 930 - 247 * 4 * p * (1 - p))
            radius = 25 + 10 * sin(PI_F * p)
            turns = 0.76f + 1.5f * p
        }
        else -> {
            // Shortcuts can open a screen without an add button. Let the grain dissolve there.
            if (end == null) {
                drawCircle(Cream, 25 * (1 - ease((t - REVEAL) / 0.10f)), Offset(648f, 930f))
                return
            }
            val dt = t - REVEAL
            val p = ease(dt / FLIGHT)
            val settle = (dt - FLIGHT).coerceAtLeast(0f)
            val hop = sin(31 * settle) * exp(-14 * settle)
            pos = Offset(648f, 930f) * (1 - p) + end * p + Offset(24f, -94f) * sin(PI_F * p) - Offset(0f, 18f * hop)
            radius = 25 + (endRadius - 25) * springAt(dt, 12f, 26f) + 6 * hop
            turns = 2.26f + 0.74f * p
        }
    }
    val f = ease((t - 1.09f) / 0.14f)
    val radii = FloatArray(Grain.size) { Grain[it] * (1 - f) + Flower[it] * f }
    rotate(turns * 180, pos) {
        drawPath(blobPath(radii, 0f, radius, pos), lerp(Cream, accent, f))
        if (f < 0.35f) {
            drawLine(Purple, pos + Offset(-0.4f, 0.1f) * radius, pos - Offset(0.2f, 0.4f) * radius, radius * 0.18f, StrokeCap.Round)
        } else {
            val arm = radius * 0.39f * ease((f - 0.35f) / 0.65f)
            drawLine(ink, pos - Offset(arm, 0f), pos + Offset(arm, 0f), radius * 0.1f)
            drawLine(ink, pos - Offset(0f, arm), pos + Offset(0f, arm), radius * 0.1f)
        }
    }
}
