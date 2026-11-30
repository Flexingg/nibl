package com.bytelog.wear.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.wear.compose.foundation.lazy.ScalingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberScalingLazyListState
import androidx.wear.compose.material.Button
import androidx.wear.compose.material.ButtonDefaults
import androidx.wear.compose.material.Chip
import androidx.wear.compose.material.ChipDefaults
import androidx.wear.compose.material.CircularProgressIndicator
import androidx.wear.compose.material.CompactChip
import androidx.wear.compose.material.Icon
import androidx.wear.compose.material.PositionIndicator
import androidx.wear.compose.material.Scaffold
import androidx.wear.compose.material.Text
import androidx.wear.compose.material.TimeText
import androidx.wear.compose.material.Vignette
import androidx.wear.compose.material.VignettePosition
import com.bytelog.wear.shared.WearPendingApproval

@Composable
fun AskSparkyScreen(
    state: AskSparkyUiState,
    pendingApproval: WearPendingApproval?,
    onVoiceReply: () -> Unit,
    onSelectOption: (String) -> Unit,
    onResolveApproval: (String, Boolean) -> Unit,
    onDone: () -> Unit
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
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item {
                Text(
                    text = "Sparky",
                    color = NiblWearColors.TomatoSoft,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.Bold
                )
            }

            if (state.prompt.isNotBlank()) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(NiblWearColors.SurfaceHigh)
                            .padding(horizontal = 10.dp, vertical = 8.dp)
                    ) {
                        Text(
                            text = "“${state.prompt}”",
                            color = NiblWearColors.Muted,
                            fontSize = 12.sp
                        )
                    }
                }
            }

            if (pendingApproval != null) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(NiblWearColors.Surface)
                            .padding(10.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        Text(
                            text = pendingApproval.summary,
                            color = NiblWearColors.Cream,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            textAlign = TextAlign.Center
                        )
                        pendingApproval.items.take(3).forEach { line ->
                            Text(
                                text = "• $line",
                                color = NiblWearColors.Muted,
                                fontSize = 11.sp
                            )
                        }
                        Row(
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Button(
                                onClick = { onResolveApproval(pendingApproval.requestId, false) },
                                colors = ButtonDefaults.secondaryButtonColors(
                                    backgroundColor = NiblWearColors.SurfaceHigh
                                )
                            ) {
                                Icon(Icons.Rounded.Close, contentDescription = "Deny", tint = NiblWearColors.Error)
                            }
                            Button(
                                onClick = { onResolveApproval(pendingApproval.requestId, true) },
                                colors = ButtonDefaults.primaryButtonColors(
                                    backgroundColor = NiblWearColors.Tomato
                                )
                            ) {
                                Icon(Icons.Rounded.Check, contentDescription = "Approve", tint = NiblWearColors.OnTomato)
                            }
                        }
                    }
                }
            } else if (state.isLoading) {
                item {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(8.dp),
                        modifier = Modifier.padding(vertical = 12.dp)
                    ) {
                        CircularProgressIndicator(
                            indicatorColor = NiblWearColors.Tomato,
                            trackColor = NiblWearColors.SurfaceHigh,
                            modifier = Modifier.size(32.dp)
                        )
                        Text(
                            text = "Asking Sparky…",
                            color = NiblWearColors.Cream,
                            fontSize = 13.sp
                        )
                    }
                }
            }

            if (state.error != null) {
                item {
                    Text(
                        text = state.error,
                        color = NiblWearColors.Error,
                        fontSize = 12.sp,
                        textAlign = TextAlign.Center,
                        modifier = Modifier.padding(horizontal = 6.dp)
                    )
                }
            }

            if (state.answer != null) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clip(RoundedCornerShape(14.dp))
                            .background(NiblWearColors.Surface)
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    ) {
                        Text(
                            text = state.answer,
                            color = NiblWearColors.Cream,
                            fontSize = 13.sp,
                            lineHeight = 17.sp
                        )
                    }
                }
            }

            if (state.options.isNotEmpty() && !state.isLoading) {
                items(state.options) { option ->
                    Chip(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = { onSelectOption(option) },
                        label = { Text(text = option, fontSize = 12.sp) },
                        colors = ChipDefaults.secondaryChipColors(
                            backgroundColor = NiblWearColors.SurfaceHigh,
                            contentColor = NiblWearColors.Cream
                        )
                    )
                }
            }

            if (!state.isLoading) {
                item {
                    Spacer(Modifier.height(2.dp))
                    Chip(
                        modifier = Modifier.fillMaxWidth(),
                        onClick = onVoiceReply,
                        label = {
                            Text(
                                text = if (state.answer != null) "Reply by Voice" else "Ask by Voice",
                                fontWeight = FontWeight.SemiBold
                            )
                        },
                        icon = {
                            Icon(
                                imageVector = Icons.Rounded.Mic,
                                contentDescription = "Voice reply",
                                modifier = Modifier.size(18.dp)
                            )
                        },
                        colors = ChipDefaults.primaryChipColors(
                            backgroundColor = NiblWearColors.Tomato,
                            contentColor = NiblWearColors.OnTomato
                        )
                    )
                }
                item {
                    CompactChip(
                        onClick = onDone,
                        label = { Text("Done", fontSize = 12.sp) },
                        colors = ChipDefaults.secondaryChipColors(
                            backgroundColor = NiblWearColors.Surface,
                            contentColor = NiblWearColors.Muted
                        )
                    )
                }
            }
        }
    }
}
