package com.bytelog.app.ui.splash

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import com.bytelog.app.ui.theme.LocalReduceMotion
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/** Seconds of the splash's timeline. It plays in real time: about 2.6 s from opening Salt to the app. */
private const val DURATION = 2.6f

/** When the closing reveal starts; a tap skips straight here. */
private const val REVEAL = 2.15f

/** Fast out, long settle. */
private val FLOW = CubicBezierEasing(0.2f, 0.9f, 0.1f, 1f)

/** A value over time from (seconds, value) keyframes, eased between them; held before the first and after the last. */
private fun kf(t: Float, vararg k: Pair<Float, Float>): Float {
    if (t <= k.first().first) return k.first().second
    for (i in 1 until k.size) {
        val (t1, v1) = k[i]
        if (t <= t1) {
            val (t0, v0) = k[i - 1]
            val p = if (t1 == t0) 1f else FLOW.transform((t - t0) / (t1 - t0))
            return v0 + (v1 - v0) * p
        }
    }
    return k.last().second
}

// Salt's colours: the icon's deep plum and lavender, with cream for the word
private val PlumTop = Color(0xFF221733)
private val PlumBottom = Color(0xFF0F0B17)
private val Lavender = Color(0xFFAE88EC)
private val Lilac = Color(0xFFD9C7FF)
private val Cream = Color(0xFFFFF4E6)
private val Grain = Color(0xFFF7F2FF)

/** One grain of salt (or a leaf) thrown by a shake: when, and how fast, from the shaker's cap. */
private class Flake(val born: Float, val vx: Float, val vy: Float, val size: Float, val leaf: Boolean, val spin: Float)

private val FLAKES: List<Flake> = kotlin.random.Random(925).let { r ->
    listOf(0.86f, 1.12f, 1.38f).flatMap { shake ->
        List(16) { i ->
            Flake(
                born = shake + r.nextFloat() * 0.1f,
                vx = -210f + r.nextFloat() * 300f,
                vy = -40f + r.nextFloat() * 160f,
                size = 1.6f + r.nextFloat() * 2.2f,
                leaf = i % 6 == 0,
                spin = (r.nextFloat() - 0.5f) * 900f,
            )
        }
    }
}

/**
 * Salt's opening: a salt shaker drops in and lands with a squash, flips over and shakes three times. Salt and
 * little leaves spray out and bounce, and the letters of "Salt" tumble out one by one and land with a bounce.
 * The shaker hops upright, a leaf sprouts on the t, and a circle opens from the shaker into the app beneath, so
 * the first screen appears from it rather than after a cut. A tap anywhere skips to that reveal. Reduced motion
 * shows the finished picture briefly.
 */
@Composable
fun AnimatedSplashScreen(onSplashFinished: () -> Unit) {
    val reduceMotion = LocalReduceMotion.current
    val dark = isSystemInDarkTheme()
    // What the app's own background is, so the reveal opens onto it
    val appBackground = if (dark) Color(0xFF000000) else Color(0xFFF2F3F5)
    val time = remember { Animatable(0f) }
    val scope = rememberCoroutineScope()
    var finished by remember { mutableStateOf(false) }
    var skipping by remember { mutableStateOf(false) }
    fun finish() { if (!finished) { finished = true; onSplashFinished() } }

    LaunchedEffect(Unit) {
        if (reduceMotion) {
            time.snapTo(REVEAL)
            delay(450)
            time.snapTo(DURATION)
        } else {
            time.animateTo(DURATION, tween((DURATION * 1000).toInt(), easing = LinearEasing))
        }
        finish()
    }

    fun skip() {
        if (skipping || finished) return
        skipping = true
        scope.launch {
            if (reduceMotion) { time.snapTo(DURATION); finish(); return@launch }
            val from = maxOf(time.value, REVEAL)
            time.snapTo(from)
            time.animateTo(DURATION, tween(((DURATION - from) * 1000).toInt().coerceAtLeast(1), easing = LinearEasing))
            finish()
        }
    }

    val measurer = rememberTextMeasurer()
    val letterStyle = TextStyle(fontFamily = com.bytelog.app.ui.theme.SaltDisplay, color = Cream, fontSize = 64.sp, fontWeight = FontWeight.ExtraBold, letterSpacing = (-1).sp)
    val tagStyle = TextStyle(color = Lilac.copy(alpha = 0.8f), fontSize = 15.sp, fontWeight = FontWeight.Medium, letterSpacing = 0.4.sp)
    val letters = remember(measurer) { "Salt".map { measurer.measure(it.toString(), letterStyle) } }
    val tagline = remember(measurer) { measurer.measure("a pinch of tracking", tagStyle) }

    Canvas(
        Modifier.fillMaxSize()
            .pointerInput(Unit) { detectTapGestures { skip() } }
            .semantics { contentDescription = "${com.bytelog.app.Brand.APP}. Tap to skip" }
    ) {
        val t = time.value
        val dp = density
        val cx = size.width / 2f
        val cy = size.height * 0.47f

        // ----- backdrop: plum, with two soft lavender glows breathing -----
        drawRect(Brush.verticalGradient(listOf(PlumTop, PlumBottom)))
        val breathe = if (reduceMotion) 0f else sin(t * 2.4f) * 0.08f
        glow(Lavender.copy(alpha = 0.22f), Offset(cx - 120f * dp, cy - 220f * dp), 260f * dp * (1f + breathe))
        glow(Color(0x33FF8FB8), Offset(cx + 140f * dp, cy + 260f * dp), 240f * dp * (1f - breathe))

        // ----- the word: each letter tumbles from the cap and lands with a bounce -----
        val widths = letters.map { it.size.width.toFloat() }
        val total = widths.sum() - 3f * 2f * dp
        val baseline = cy + 46f * dp
        var x = cx - total / 2f

        // Where the shaker is and how it's turned, for the cap the salt comes out of
        val drop = -(1f - (t / 0.32f).coerceIn(0f, 1f).let { it * it })  // falling in, speeding up
        val landSquash = kf(t, 0.30f to 0f, 0.34f to 1f, 0.44f to -0.45f, 0.52f to 0.15f, 0.58f to 0f)
        val hop = kf(t, 1.62f to 0f, 1.74f to -26f, 1.86f to 0f, 1.92f to 0f) * dp
        val endSquash = kf(t, 1.84f to 0f, 1.87f to 0.7f, 1.95f to -0.3f, 2.02f to 0f)
        val shakeX = kf(t, 0.58f to 0f, 0.78f to 70f, 1.6f to 70f, 1.85f to 0f) * dp
        val shakeY = kf(t, 0.58f to 0f, 0.78f to -40f, 1.6f to -40f, 1.85f to 0f) * dp
        val wobble = if (t in 0.8f..1.58f) sin((t - 0.8f) / 0.26f * 2f * PI.toFloat()) * 14f else 0f
        val tilt = kf(t, 0.58f to 0f, 0.8f to -138f, 1.58f to -138f, 1.84f to 0f) + wobble
        val restY = cy - 96f * dp
        val sx0 = cx + shakeX
        val sy0 = restY + shakeY + drop * (restY + 140f * dp) + hop
        val scaleS = 0.82f
        val capLocal = Offset(0f, -76f * dp * scaleS)
        // The cap while pouring (tilted -138°, shifted up and right), where the salt and letters come from
        val pour = -138f * PI.toFloat() / 180f
        val pourCap = Offset(cx + 70f * dp - capLocal.y * sin(pour), restY - 40f * dp + capLocal.y * cos(pour))

        letters.forEachIndexed { i, layout ->
            val w = widths[i]
            val slot = Offset(x + w / 2f, baseline)
            x += w - 2f * dp
            val start = 0.92f + i * 0.17f
            val p = ((t - start) / 0.24f).coerceIn(0f, 1f)
            if (t < start && !reduceMotion) return@forEachIndexed
            // a little arc from the cap to its place, falling faster as it goes
            val from = pourCap
            val px = from.x + (slot.x - from.x) * p
            val py = from.y + (slot.y - from.y) * p * p - sin(p * PI.toFloat()) * 40f * dp
            val land = start + 0.24f
            val bounce = kf(t, land to 0f, land + 0.08f to -16f, land + 0.16f to 0f, land + 0.21f to -4f, land + 0.26f to 0f) * dp
            val sq = kf(t, land - 0.01f to 0f, land + 0.02f to 1f, land + 0.1f to -0.4f, land + 0.18f to 0f)
            val popIn = kf(t, start to 0.3f, land to 1f)
            val spin = (1f - p) * (if (i % 2 == 0) -160f else 140f)
            val pos = if (reduceMotion) slot else Offset(px, py + bounce)
            withTransform({
                rotate(if (reduceMotion) 0f else spin, pos)
                scale(popIn * (1f + 0.18f * sq), popIn * (1f - 0.22f * sq), pos)
            }) {
                drawText(layout, topLeft = Offset(pos.x - w / 2f, pos.y - layout.firstBaseline))
            }
            // a sprout on the t once everything has landed
            if (i == 3) {
                val grow = kf(t, 1.78f to 0f, 2.0f to 1f)
                if (grow > 0f) sprout(Offset(slot.x + 3f * dp, slot.y - layout.firstBaseline + 12f * dp), grow, dp)
            }
        }

        // ----- salt and leaves sprayed by each shake, bouncing on the word's line -----
        if (!reduceMotion) FLAKES.forEach { f ->
            val age = t - f.born
            if (age <= 0f || age > 0.95f) return@forEach
            val pos = fall(pourCap, f, age, baseline + 4f * dp, dp)
            val alpha = kf(age, 0f to 1f, 0.6f to 1f, 0.95f to 0f)
            if (f.leaf) {
                rotate(f.spin * age, pos) { leaf(pos, 5f * dp, Lavender.copy(alpha = alpha), 0f) }
            } else {
                drawCircle(Grain.copy(alpha = alpha), f.size * dp, pos)
            }
        }

        // ----- the shaker -----
        withTransform({
            translate(sx0, sy0)
            // squash on landings, from its base
            val sq = landSquash + endSquash
            // shrinks into the reveal's circle as it opens
            val gone = 1f - kf(t, REVEAL to 0f, REVEAL + 0.2f to 1f)
            scale(gone, gone, Offset.Zero)
            scale(scaleS * (1f + 0.16f * sq), scaleS * (1f - 0.2f * sq), Offset(0f, 70f * dp))
            rotate(tilt, Offset.Zero)
        }) { shaker(dp, t) }

        // ----- tagline -----
        val tag = kf(t, 1.75f to 0f, 2.0f to 1f)
        if (tag > 0f) {
            drawText(tagline, topLeft = Offset(cx - tagline.size.width / 2f, baseline + 34f * dp + (1f - tag) * 12f * dp), alpha = tag)
        }

        // ----- the reveal: a circle opens from the shaker onto the app -----
        val reveal = kf(t, REVEAL to 0f, DURATION to 1f)
        if (reveal > 0f) {
            val center = Offset(sx0, sy0)
            val far = hypot(maxOf(center.x, size.width - center.x), maxOf(center.y, size.height - center.y))
            val r = far * 1.05f * reveal
            drawCircle(Lavender.copy(alpha = 0.5f * (1f - reveal)), r + 14f * dp, center)
            drawCircle(appBackground, r, center)
        }
    }
}

/** Where a flake is [age] seconds after leaving the cap: thrown, pulled down, bouncing (losing most of it) on [floor]. */
private fun fall(from: Offset, f: Flake, age: Float, floor: Float, dp: Float): Offset {
    val g = 1900f * dp
    var px = from.x; var py = from.y
    var vx = f.vx * dp; var vy = f.vy * dp
    var left = age
    val step = 1f / 120f
    while (left > 0f) {
        val d = minOf(step, left)
        vy += g * d; px += vx * d; py += vy * d
        if (py > floor && vy > 0f) { py = floor; vy = -vy * 0.38f; vx *= 0.7f }
        left -= d
    }
    return Offset(px, py)
}

private fun DrawScope.glow(color: Color, center: Offset, radius: Float) {
    drawCircle(Brush.radialGradient(listOf(color, Color.Transparent), center, radius), radius, center)
}

/** A leaf: a pointed oval along [angle] degrees. */
private fun DrawScope.leaf(at: Offset, length: Float, color: Color, angle: Float) {
    val path = Path().apply {
        moveTo(at.x - length, at.y)
        quadraticTo(at.x, at.y - length * 0.75f, at.x + length, at.y)
        quadraticTo(at.x, at.y + length * 0.75f, at.x - length, at.y)
        close()
    }
    rotate(angle, at) { drawPath(path, color) }
}

/** A little stem with two leaves, grown [grow] of the way. */
private fun DrawScope.sprout(base: Offset, grow: Float, dp: Float) {
    val top = Offset(base.x + 4f * dp * grow, base.y - 22f * dp * grow)
    drawLine(Lavender, base, top, strokeWidth = 2.5f * dp)
    val l = kf(grow, 0.3f to 0f, 1f to 1f)
    if (l > 0f) {
        leaf(Offset(top.x - 6f * dp * l, top.y + 3f * dp), 7f * dp * l, Lavender, -30f)
        leaf(Offset(top.x + 7f * dp * l, top.y - 1f * dp), 8f * dp * l, Lilac, 25f)
    }
}

/** The shaker, centred on its middle, 150 dp tall: a glass body with a vine inside and a domed, holed cap. */
private fun DrawScope.shaker(dp: Float, t: Float) {
    fun r(l: Float, tp: Float, rt: Float, b: Float) = Rect(l * dp, tp * dp, rt * dp, b * dp)
    // soft shadow-glow
    drawCircle(Brush.radialGradient(listOf(Lavender.copy(alpha = 0.25f), Color.Transparent), Offset(0f, 10f * dp), 110f * dp), 110f * dp, Offset(0f, 10f * dp))
    // glass body
    val body = r(-40f, -42f, 40f, 72f)
    drawRoundRect(Lavender.copy(alpha = 0.16f), body.topLeft, body.size, CornerRadius(24f * dp))
    // the vine inside, swaying
    val sway = sin(t * 6f) * 3f
    val stem = Path().apply {
        moveTo(0f, 64f * dp)
        cubicTo(-14f * dp, 36f * dp, (14f + sway) * dp, 6f * dp, (2f + sway) * dp, -30f * dp)
    }
    drawPath(stem, Lavender, style = Stroke(3.5f * dp))
    leaf(Offset(-12f * dp, 38f * dp), 11f * dp, Lavender, -35f)
    leaf(Offset(12f * dp, 18f * dp), 11f * dp, Lilac, 30f)
    leaf(Offset((-8f + sway) * dp, -6f * dp), 10f * dp, Lavender, -40f)
    leaf(Offset((10f + sway) * dp, -24f * dp), 9f * dp, Lilac, 35f)
    drawRoundRect(Lavender, body.topLeft, body.size, CornerRadius(24f * dp), style = Stroke(4.5f * dp))
    // a glint
    drawLine(Color.White.copy(alpha = 0.55f), Offset(-28f * dp, -22f * dp), Offset(-28f * dp, 30f * dp), strokeWidth = 4f * dp,
        cap = androidx.compose.ui.graphics.StrokeCap.Round)
    // collar and domed cap
    val collar = r(-36f, -56f, 36f, -40f)
    drawRoundRect(Lavender, collar.topLeft, collar.size, CornerRadius(6f * dp))
    val dome = r(-32f, -78f, 32f, -52f)
    drawRoundRect(Lilac, dome.topLeft, dome.size, CornerRadius(16f * dp, 16f * dp))
    listOf(-16f to -68f, 0f to -71f, 16f to -68f, -8f to -61f, 8f to -61f).forEach { (hx, hy) ->
        drawCircle(PlumBottom, 2.8f * dp, Offset(hx * dp, hy * dp))
    }
}
