package com.bytelog.wear.ui

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.FitnessCenter
import androidx.compose.material.icons.rounded.LocalFireDepartment
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Sync
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.Button
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.bytelog.wear.R
import com.bytelog.wear.shared.WearTodaySummary
import kotlin.math.roundToInt

@Composable
fun HomeScreen(
    summary: WearTodaySummary,
    phoneConnected: Boolean,
    waterJustLogged: Boolean,
    onAskAssistantVoice: () -> Unit,
    onLogFoodVoice: () -> Unit,
    onAddWater: () -> Unit,
    onRefresh: () -> Unit
) {
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()

    ScreenScaffold(
        scrollState = listState,
        edgeButton = {
            EdgeButton(
                onClick = onLogFoodVoice,
                buttonSize = EdgeButtonSize.Medium
            ) {
                Icon(
                    imageVector = Icons.Rounded.Mic,
                    contentDescription = null,
                    modifier = Modifier.size(20.dp)
                )
                Text("Log food", modifier = Modifier.padding(start = 6.dp))
            }
        }
    ) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // Header: brand mark + title, like the system "Focus metrics" tile header
            item {
                ListHeader(
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec)
                ) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Image(
                            painter = painterResource(R.drawable.ic_salt_logo),
                            contentDescription = null,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = "Today",
                            style = MaterialTheme.typography.titleMedium,
                            modifier = Modifier.padding(start = 6.dp)
                        )
                    }
                }
            }

            // Hero grid: calorie ring tile + protein & water progress tiles
            item {
                TodayMetricsGrid(
                    summary = summary,
                    waterJustLogged = waterJustLogged,
                    onAddWater = onAddWater,
                    modifier = Modifier.transformedHeight(this, spec)
                )
            }

            // Ask the assistant: voice questions, in its own expressive purple
            item {
                Button(
                    onClick = onAskAssistantVoice,
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = NiblTones.Assistant.container,
                        contentColor = NiblTones.Assistant.content,
                        secondaryContentColor = NiblTones.Assistant.accent,
                        iconColor = NiblTones.Assistant.accent
                    ),
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.AutoAwesome,
                            contentDescription = null
                        )
                    },
                    secondaryLabel = {
                        Text("Voice AI & quick log", maxLines = 1, overflow = TextOverflow.Ellipsis)
                    },
                    label = { Text(androidx.compose.ui.res.stringResource(com.bytelog.wear.R.string.ask_assistant), maxLines = 1) }
                )
            }

            // Macro trio
            item {
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .transformedHeight(this, spec)
                        .clip(MetricTileShape)
                        .background(MaterialTheme.colorScheme.surfaceContainer)
                        .padding(vertical = 10.dp)
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        MiniRing(
                            tone = NiblTones.Protein,
                            progress = ratio(summary.protein, summary.proteinGoal),
                            centerLabel = "${summary.protein}",
                            caption = "Protein"
                        )
                        MiniRing(
                            tone = NiblTones.Carbs,
                            progress = ratio(summary.carbs, summary.carbsGoal),
                            centerLabel = "${summary.carbs}",
                            caption = "Carbs"
                        )
                        MiniRing(
                            tone = NiblTones.Fat,
                            progress = ratio(summary.fat, summary.fatGoal),
                            centerLabel = "${summary.fat}",
                            caption = "Fat"
                        )
                    }
                }
            }

            // Sync / connection status
            item {
                CompactButton(
                    onClick = onRefresh,
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    colors = if (phoneConnected) {
                        ButtonDefaults.filledTonalButtonColors()
                    } else {
                        ButtonDefaults.buttonColors(
                            containerColor = MaterialTheme.colorScheme.errorContainer,
                            contentColor = MaterialTheme.colorScheme.onErrorContainer,
                            iconColor = MaterialTheme.colorScheme.onErrorContainer
                        )
                    },
                    icon = {
                        Icon(
                            imageVector = if (phoneConnected) Icons.Rounded.Sync else Icons.Rounded.CloudOff,
                            contentDescription = null,
                            modifier = Modifier.size(ButtonDefaults.ExtraSmallIconSize)
                        )
                    },
                    label = { Text(if (phoneConnected) "Sync" else "Phone offline · Retry") }
                )
            }
        }
    }
}

@Composable
private fun TodayMetricsGrid(
    summary: WearTodaySummary,
    waterJustLogged: Boolean,
    onAddWater: () -> Unit,
    modifier: Modifier = Modifier
) {
    val over = summary.over > 0
    val calorieTone = NiblTones.calories(over)
    val bottle = summary.bottleOz.roundToInt()

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(124.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        RingMetricTile(
            tone = calorieTone,
            progress = summary.calorieProgress,
            icon = Icons.Rounded.LocalFireDepartment,
            value = "%,d".format(if (over) summary.over else summary.left),
            label = if (over) "kcal over" else "kcal left",
            badge = null,
            modifier = Modifier
                .weight(0.92f)
                .fillMaxHeight()
        )
        Column(
            modifier = Modifier
                .weight(1.08f)
                .fillMaxHeight(),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            MetricTile(
                tone = NiblTones.Protein,
                progress = ratio(summary.protein, summary.proteinGoal),
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                MetricValueRow(icon = Icons.Rounded.FitnessCenter, value = "${summary.protein}g", iconTint = NiblTones.Protein.accent)
                Text(
                    text = "Protein",
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            MetricTile(
                tone = NiblTones.Water,
                progress = if (summary.waterGoalOz > 0f) summary.waterOz / summary.waterGoalOz else 0f,
                onClick = onAddWater,
                onClickLabel = "Add $bottle ounces of water",
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
            ) {
                MetricValueRow(
                    icon = if (waterJustLogged) Icons.Rounded.CheckCircle else Icons.Rounded.WaterDrop,
                    value = "${summary.waterOz.roundToInt()} oz",
                    iconTint = NiblTones.Water.accent
                )
                Text(
                    text = if (waterJustLogged) "Added $bottle oz" else "Tap +$bottle oz",
                    style = MaterialTheme.typography.labelSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun ratio(value: Int, goal: Int): Float =
    if (goal > 0) (value.toFloat() / goal).coerceIn(0f, 1f) else 0f
