package com.bytelog.wear.ui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.wear.compose.material3.CircularProgressIndicator
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.LocalContentColor
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ProgressIndicatorDefaults
import androidx.wear.compose.material3.Text

/** Corner radius used for the large expressive metric tiles. */
val MetricTileShape: Shape = RoundedCornerShape(26.dp)

/** Arc that opens at the bottom, like the Fitbit "Focus metrics" readiness ring. */
private const val ArcStart = 125f
private const val ArcEnd = 55f

@Composable
private fun animatedProgress(target: Float): Float {
    val p by animateFloatAsState(
        targetValue = target.coerceIn(0f, 1f),
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 140f),
        label = "metricProgress"
    )
    return p
}

/**
 * A bold, tonal metric tile whose brighter [MetricTone.fill] band grows left-to-right with
 * [progress], so the tile itself doubles as the progress bar.
 */
@Composable
fun MetricTile(
    tone: MetricTone,
    progress: Float,
    modifier: Modifier = Modifier,
    shape: Shape = MetricTileShape,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null,
    contentAlignment: Alignment.Horizontal = Alignment.Start,
    content: @Composable ColumnScope.() -> Unit
) {
    val fraction = animatedProgress(progress)
    Box(
        modifier = modifier
            .clip(shape)
            .background(tone.container)
            .drawBehind {
                if (fraction > 0f) {
                    drawRect(color = tone.fill, size = Size(size.width * fraction, size.height))
                }
            }
            .then(
                if (onClick != null) {
                    Modifier.clickable(onClickLabel = onClickLabel, role = Role.Button, onClick = onClick)
                } else {
                    Modifier
                }
            )
    ) {
        CompositionLocalProvider(LocalContentColor provides tone.content) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                horizontalAlignment = contentAlignment,
                verticalArrangement = Arrangement.Center,
                content = content
            )
        }
    }
}

/**
 * Tall hero tile with an open-bottomed progress arc wrapped around an icon, and a big numeral
 * underneath (mirrors the readiness tile in Pixel Watch's Focus metrics).
 */
@Composable
fun RingMetricTile(
    tone: MetricTone,
    progress: Float,
    icon: ImageVector,
    value: String,
    label: String,
    modifier: Modifier = Modifier,
    badge: String? = null,
    onClick: (() -> Unit)? = null,
    onClickLabel: String? = null
) {
    val fraction = animatedProgress(progress)
    Box(
        modifier = modifier
            .clip(MetricTileShape)
            .background(tone.container)
            .then(
                if (onClick != null) {
                    Modifier.clickable(onClickLabel = onClickLabel, role = Role.Button, onClick = onClick)
                } else {
                    Modifier
                }
            )
    ) {
        CompositionLocalProvider(LocalContentColor provides tone.content) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(horizontal = 8.dp, vertical = 8.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.SpaceBetween
            ) {
                Box(
                    modifier = Modifier.size(54.dp),
                    contentAlignment = Alignment.Center
                ) {
                    CircularProgressIndicator(
                        progress = { fraction },
                        modifier = Modifier.fillMaxSize(),
                        startAngle = ArcStart,
                        endAngle = ArcEnd,
                        strokeWidth = 7.dp,
                        colors = ProgressIndicatorDefaults.colors(
                            indicatorColor = tone.accent,
                            trackColor = tone.fill
                        )
                    )
                    Icon(
                        imageVector = icon,
                        contentDescription = null,
                        tint = tone.content,
                        modifier = Modifier.size(22.dp)
                    )
                }
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        text = value,
                        style = MaterialTheme.typography.numeralSmall,
                        maxLines = 1
                    )
                    Text(
                        text = label,
                        style = MaterialTheme.typography.labelSmall,
                        color = tone.content.copy(alpha = 0.8f),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    if (badge != null) {
                        Text(
                            text = badge,
                            style = MaterialTheme.typography.labelSmall,
                            color = tone.content,
                            modifier = Modifier
                                .padding(top = 3.dp)
                                .clip(CircleShape)
                                .background(tone.fill)
                                .padding(horizontal = 7.dp, vertical = 1.dp),
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/** Icon + big value row used inside a [MetricTile]. */
@Composable
fun MetricValueRow(icon: ImageVector, value: String, iconTint: Color = LocalContentColor.current) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = iconTint,
            modifier = Modifier.size(18.dp)
        )
        Text(
            text = value,
            style = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Medium,
            maxLines = 1,
            modifier = Modifier.padding(start = 6.dp)
        )
    }
}

/** A small circular progress ring with a label in the middle; used for the macro trio. */
@Composable
fun MiniRing(
    tone: MetricTone,
    progress: Float,
    centerLabel: String,
    caption: String,
    modifier: Modifier = Modifier,
    size: Dp = 46.dp
) {
    val fraction = animatedProgress(progress)
    Column(modifier = modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            modifier = Modifier
                .size(size)
                .clip(CircleShape)
                .background(tone.container),
            contentAlignment = Alignment.Center
        ) {
            CircularProgressIndicator(
                progress = { fraction },
                modifier = Modifier.fillMaxSize().padding(3.dp),
                strokeWidth = 4.dp,
                colors = ProgressIndicatorDefaults.colors(
                    indicatorColor = tone.accent,
                    trackColor = tone.fill.copy(alpha = 0.6f)
                )
            )
            Text(
                text = centerLabel,
                style = MaterialTheme.typography.labelMedium,
                color = tone.content,
                maxLines = 1
            )
        }
        Text(
            text = caption,
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 3.dp),
            maxLines = 1
        )
    }
}

/** A filled circle holding an icon: the "avatar" used for list rows and confirmations. */
@Composable
fun IconBadge(
    icon: ImageVector,
    container: Color,
    content: Color,
    modifier: Modifier = Modifier,
    size: Dp = 32.dp,
    iconSize: Dp = 18.dp
) {
    Box(
        modifier = modifier
            .size(size)
            .clip(CircleShape)
            .background(container),
        contentAlignment = Alignment.Center
    ) {
        Icon(imageVector = icon, contentDescription = null, tint = content, modifier = Modifier.size(iconSize))
    }
}

/** Centered loading state: indeterminate M3 spinner plus a caption. */
@Composable
fun LoadingBlock(caption: String, modifier: Modifier = Modifier) {
    Column(
        modifier = modifier.padding(vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        CircularProgressIndicator(modifier = Modifier.size(36.dp))
        Text(
            text = caption,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}
