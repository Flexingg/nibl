package com.bytelog.wear.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.WaterDrop
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.CompactChip
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import androidx.wear.compose.material.Vignette
import androidx.wear.compose.material.VignettePosition
import com.bytelog.wear.shared.WearTodaySummary
import kotlin.math.roundToInt

@Composable
fun HomeScreen(
    summary: WearTodaySummary,
    phoneConnected: Boolean,
    waterJustLogged: Boolean,
    onAskSparkyVoice: () -> Unit,
    onLogFoodVoice: () -> Unit,
    onAddWater: () -> Unit,
    onRefresh: () -> Unit
) {
    val listState = rememberScalingLazyListState()

    Scaffold(
        timeText = { TimeText() },
        vignette = { Vignette(vignettePosition = VignettePosition.TopAndBottom) },
        positionIndicator = { PositionIndicator(scalingLazyListState = listState) }
    ) {
        ScalingLazyColumn(
            modifier = Modifier.fillMaxSize(),
            state = listState,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            // 1. Compact Today Nutrition Header
            item {
                NutritionHeaderCard(summary = summary)
            }

            // 2. Primary Action: Voice to Ask Sparky
            item {
                Chip(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onAskSparkyVoice,
                    label = {
                        Text(
                            text = "Ask Sparky",
                            fontWeight = FontWeight.Bold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    secondaryLabel = {
                        Text(
                            text = "Voice AI & quick log",
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.Mic,
                            contentDescription = "Ask Sparky",
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    colors = ChipDefaults.primaryChipColors(
                        backgroundColor = NiblWearColors.Tomato,
                        contentColor = NiblWearColors.OnTomato
                    )
                )
            }

            // 3. Voice Food Search & Portion Picker
            item {
                Chip(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onLogFoodVoice,
                    label = {
                        Text(
                            text = "Log Food",
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    secondaryLabel = {
                        Text(
                            text = "Voice search · ${summary.suggestedMealName}",
                            fontSize = 11.sp,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = "Log Food",
                            tint = NiblWearColors.TomatoSoft,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    colors = ChipDefaults.secondaryChipColors(
                        backgroundColor = NiblWearColors.SurfaceHigh,
                        contentColor = NiblWearColors.Cream
                    )
                )
            }

            // 4. Quick Water Log
            item {
                Chip(
                    modifier = Modifier.fillMaxWidth(),
                    onClick = onAddWater,
                    label = {
                        Text(
                            text = if (waterJustLogged) "Added ${summary.bottleOz.roundToInt()} oz ✓" else "+${summary.bottleOz.roundToInt()} oz Water",
                            fontWeight = FontWeight.Medium,
                            maxLines = 1
                        )
                    },
                    secondaryLabel = {
                        Text(
                            text = "${summary.waterOz.roundToInt()} / ${summary.waterGoalOz.roundToInt()} oz today",
                            fontSize = 11.sp,
                            color = NiblWearColors.Water
                        )
                    },
                    icon = {
                        Icon(
                            imageVector = Icons.Rounded.WaterDrop,
                            contentDescription = "Add Water",
                            tint = NiblWearColors.Water,
                            modifier = Modifier.size(18.dp)
                        )
                    },
                    colors = ChipDefaults.secondaryChipColors(
                        backgroundColor = NiblWearColors.Surface,
                        contentColor = NiblWearColors.Cream
                    )
                )
            }

            // 5. Macro Progress Breakdown
            item {
                MacroBreakdownCard(summary = summary)
            }

            // 6. Sync / Connection status
            item {
                CompactChip(
                    onClick = onRefresh,
                    label = {
                        Text(
                            text = if (phoneConnected) "Sync" else "Phone offline · Retry",
                            fontSize = 11.sp
                        )
                    },
                    icon = {
                        Icon(
                            imageVector = if (phoneConnected) Icons.Rounded.Refresh else Icons.Rounded.AutoAwesome,
                            contentDescription = "Sync",
                            modifier = Modifier.size(14.dp)
                        )
                    },
                    colors = ChipDefaults.secondaryChipColors(
                        backgroundColor = NiblWearColors.Surface,
                        contentColor = if (phoneConnected) NiblWearColors.Muted else NiblWearColors.Error
                    )
                )
            }
        }
    }
}

@Composable
private fun NutritionHeaderCard(summary: WearTodaySummary) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(top = 4.dp, bottom = 2.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        val hero = if (summary.over > 0) "+${summary.over} over" else "${summary.left} left"
        Text(
            text = hero,
            color = if (summary.over > 0) NiblWearColors.Error else NiblWearColors.Cream,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center
        )
        Text(
            text = "${summary.eaten} / ${summary.goal} kcal",
            color = NiblWearColors.Muted,
            fontSize = 12.sp,
            textAlign = TextAlign.Center
        )
        Spacer(Modifier.height(4.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            MacroPill("P", "${summary.protein}g", NiblWearColors.Protein)
            MacroPill("C", "${summary.carbs}g", NiblWearColors.Carbs)
            MacroPill("F", "${summary.fat}g", NiblWearColors.Fat)
        }
    }
}

@Composable
private fun MacroPill(label: String, value: String, color: Color) {
    Text(
        text = "$label $value",
        color = color,
        fontSize = 11.sp,
        fontWeight = FontWeight.SemiBold
    )
}

@Composable
private fun MacroBreakdownCard(summary: WearTodaySummary) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(NiblWearColors.Surface)
            .padding(horizontal = 12.dp, vertical = 10.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Text(
            text = "Today's Macros",
            color = NiblWearColors.Muted,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold
        )
        MacroBarRow("Protein", summary.protein, summary.proteinGoal, NiblWearColors.Protein)
        MacroBarRow("Carbs", summary.carbs, summary.carbsGoal, NiblWearColors.Carbs)
        MacroBarRow("Fat", summary.fat, summary.fatGoal, NiblWearColors.Fat)
    }
}

@Composable
private fun MacroBarRow(name: String, value: Int, goal: Int, color: Color) {
    val fraction = if (goal > 0) (value.toFloat() / goal).coerceIn(0f, 1f) else 0f
    Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Text(text = name, color = NiblWearColors.Cream, fontSize = 11.sp)
            Text(text = "${value}/${goal}g", color = color, fontSize = 11.sp, fontWeight = FontWeight.SemiBold)
        }
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(4.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(NiblWearColors.SurfaceHigh)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(fraction)
                    .height(4.dp)
                    .clip(RoundedCornerShape(2.dp))
                    .background(color)
            )
        }
    }
}
