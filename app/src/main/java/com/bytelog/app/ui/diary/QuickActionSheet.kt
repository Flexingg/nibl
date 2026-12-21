package com.bytelog.app.ui.diary

import com.bytelog.app.ui.components.popIn
import com.bytelog.app.ui.components.pressBounce
import com.bytelog.app.ui.theme.cardMotif
import com.bytelog.app.ui.theme.FlowerShape
import com.bytelog.app.ui.theme.SheetGrip
import com.bytelog.app.ui.theme.SheetShape
import com.bytelog.app.ui.theme.LocalReduceMotion
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.dismiss
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.ui.graphics.lerp
import com.bytelog.app.ui.theme.LocalByteExtraColors
import com.bytelog.app.ui.theme.saltPanel
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.bytelog.app.data.repository.FabAction

@Composable
internal fun QuickActionSheet(items: List<FabMenuItem>, dismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val reduce = LocalReduceMotion.current
    val entrance = remember { Animatable(if (reduce) 0f else 1f) }
    val close by rememberUpdatedState(dismiss)
    val scroll = rememberScrollState()
    var drag by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(reduce) {
        if (reduce) entrance.snapTo(0f) else entrance.animateTo(0f, spring(0.65f, 580f))
    }
    // Stay in the activity window. Put the actions on screen on the first frame,
    // independent of animation progress or a modal sheet's measured anchors.
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.BottomCenter) {
        Box(Modifier.matchParentSize().background(colors.scrim.copy(alpha = 0.4f))
            .clickable(remember { MutableInteractionSource() }, indication = null,
                onClickLabel = "Close menu", onClick = dismiss))
        Surface(
            modifier = Modifier.widthIn(max = 640.dp).fillMaxWidth()
                .semantics {
                    paneTitle = "Quick actions"
                    dismiss { close(); true }
                }
                .pointerInput(scroll) {
                    // The scrollable list consumes even downward pulls at its top.
                    // Claim only a downward drag past slop, leaving taps and scrolling alone.
                    awaitEachGesture {
                        val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                        if (scroll.canScrollBackward) return@awaitEachGesture
                        val slop = viewConfiguration.touchSlop
                        var pulling = false
                        try {
                            while (true) {
                                val change = awaitPointerEvent(PointerEventPass.Initial).changes
                                    .firstOrNull { it.id == down.id } ?: break
                                if (!change.pressed) {
                                    if (drag > 64.dp.toPx()) close()
                                    break
                                }
                                val delta = change.position - down.position
                                if (!pulling) {
                                    if (delta.getDistance() < slop) continue
                                    if (delta.y <= kotlin.math.abs(delta.x)) break
                                    pulling = true
                                }
                                change.consume()
                                drag = (delta.y - slop).coerceAtLeast(0f)
                            }
                        } finally {
                            drag = 0f
                        }
                    }
                }
                .graphicsLayer { translationY = drag + entrance.value * 24.dp.toPx() },
            shape = SheetShape,
            color = colors.surfaceContainerLow,
            contentColor = colors.onSurface
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                SheetGrip()
                QuickActionItems(items, scroll, dismiss)
            }
        }
    }
}

@Composable
private fun QuickActionItems(items: List<FabMenuItem>, scroll: ScrollState, dismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    Column(
        Modifier.testTag("quick-actions").fillMaxWidth().verticalScroll(scroll).padding(16.dp, 8.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        val (primary, secondary) = items.partition { it.action in FabAction.primary }
        val shown = remember { mutableSetOf<Any>() }
        primary.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { item ->
                    val extra = LocalByteExtraColors.current
                    val accent = when (item.action) {
                        FabAction.SEARCH -> colors.primary
                        FabAction.PHOTO -> extra.water
                        FabAction.SCAN -> extra.carbs
                        FabAction.ASK -> extra.fat
                        else -> colors.secondary
                    }
                    Surface(
                        onClick = { dismiss(); item.onClick() },
                        modifier = Modifier.weight(1f).popIn(item.action, shown, 105L + primary.indexOf(item) * 55L).pressBounce(0.93f)
                            .saltPanel(accent, featured = true, motif = cardMotif(item.action.key)),
                        color = Color.Transparent, contentColor = colors.onSurface,
                        shape = MaterialTheme.shapes.extraLarge
                    ) {
                        Column(
                            Modifier.padding(10.dp, 12.dp),
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.spacedBy(6.dp)
                        ) {
                            Icon(item.icon, null, Modifier.size(48.dp)
                                .background(lerp(colors.surfaceContainer, accent, 0.06f), FlowerShape)
                                .padding(11.dp), tint = accent)
                            Text(item.label, style = MaterialTheme.typography.titleMedium, textAlign = TextAlign.Center)
                        }
                    }
                }
            }
        }
        Surface(modifier = Modifier.popIn("rows", shown, 310L), shape = MaterialTheme.shapes.large, color = colors.surfaceContainer) {
            Column {
                secondary.forEachIndexed { i, item ->
                    if (i > 0) HorizontalDivider(Modifier.padding(start = 64.dp), color = colors.outlineVariant)
                    Surface(modifier = Modifier.pressBounce(), onClick = { dismiss(); item.onClick() }, color = Color.Transparent) {
                        Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).padding(horizontal = 16.dp),
                            verticalAlignment = Alignment.CenterVertically) {
                            Icon(item.icon, null, Modifier.size(34.dp).background(colors.secondaryContainer, RoundedCornerShape(50)).padding(7.dp), tint = colors.onSecondaryContainer)
                            Spacer(Modifier.width(14.dp))
                            Text(item.label, style = MaterialTheme.typography.titleSmall)
                        }
                    }
                }
            }
        }
        Spacer(Modifier.height(4.dp))
    }
}
