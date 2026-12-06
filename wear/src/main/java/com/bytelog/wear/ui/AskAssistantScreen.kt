package com.bytelog.wear.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.wear.compose.foundation.lazy.TransformingLazyColumn
import androidx.wear.compose.foundation.lazy.items
import androidx.wear.compose.foundation.lazy.rememberTransformingLazyColumnState
import androidx.wear.compose.material3.ButtonDefaults
import androidx.wear.compose.material3.CompactButton
import androidx.wear.compose.material3.EdgeButton
import androidx.wear.compose.material3.EdgeButtonSize
import androidx.wear.compose.material3.FilledIconButton
import androidx.wear.compose.material3.FilledTonalButton
import androidx.wear.compose.material3.Icon
import androidx.wear.compose.material3.IconButtonDefaults
import androidx.wear.compose.material3.ListHeader
import androidx.wear.compose.material3.MaterialTheme
import androidx.wear.compose.material3.ScreenScaffold
import androidx.wear.compose.material3.SurfaceTransformation
import androidx.wear.compose.material3.Text
import androidx.wear.compose.material3.lazy.rememberTransformationSpec
import androidx.wear.compose.material3.lazy.transformedHeight
import com.bytelog.wear.shared.WearPendingApproval

/** Chat bubble shapes: the "tail" corner is tighter on the speaker's side. */
private val UserBubbleShape = RoundedCornerShape(topStart = 20.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 6.dp)
private val AssistantBubbleShape = RoundedCornerShape(topStart = 6.dp, topEnd = 20.dp, bottomStart = 20.dp, bottomEnd = 20.dp)

@Composable
fun AskAssistantScreen(
    state: AskAssistantUiState,
    pendingApproval: WearPendingApproval?,
    onVoiceReply: () -> Unit,
    onSelectOption: (String) -> Unit,
    onResolveApproval: (String, Boolean) -> Unit,
    onDone: () -> Unit
) {
    val listState = rememberTransformingLazyColumnState()
    val spec = rememberTransformationSpec()
    val scheme = MaterialTheme.colorScheme
    val tone = NiblTones.Assistant

    ScreenScaffold(
        scrollState = listState,
        edgeButton = {
            EdgeButton(
                onClick = onVoiceReply,
                enabled = !state.isLoading,
                buttonSize = EdgeButtonSize.Medium,
                colors = ButtonDefaults.buttonColors(
                    containerColor = tone.container,
                    contentColor = tone.content,
                    iconColor = tone.content
                )
            ) {
                Icon(Icons.Rounded.Mic, contentDescription = null, modifier = Modifier.size(20.dp))
                Text(
                    text = if (state.answer != null) "Reply" else "Ask",
                    modifier = Modifier.padding(start = 6.dp)
                )
            }
        }
    ) { contentPadding ->
        TransformingLazyColumn(
            state = listState,
            contentPadding = contentPadding,
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            item {
                ListHeader(
                    modifier = Modifier.transformedHeight(this, spec),
                    transformation = SurfaceTransformation(spec),
                    contentColor = tone.accent
                ) {
                    Icon(Icons.Rounded.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                    Text(androidx.compose.ui.res.stringResource(com.bytelog.wear.R.string.assistant_name), modifier = Modifier.padding(start = 6.dp))
                }
            }

            if (state.prompt.isNotBlank()) {
                item {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec),
                        contentAlignment = Alignment.CenterEnd
                    ) {
                        Text(
                            text = state.prompt,
                            style = MaterialTheme.typography.bodyMedium,
                            color = scheme.onSurface,
                            modifier = Modifier
                                .padding(start = 18.dp)
                                .clip(UserBubbleShape)
                                .background(scheme.surfaceContainerHigh)
                                .padding(horizontal = 12.dp, vertical = 8.dp)
                        )
                    }
                }
            }

            if (pendingApproval != null) {
                item {
                    Column(
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec)
                            .clip(MetricTileShape)
                            .background(tone.container)
                            .padding(horizontal = 14.dp, vertical = 12.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                        verticalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Text(
                            text = pendingApproval.summary,
                            style = MaterialTheme.typography.titleSmall,
                            color = tone.content,
                            textAlign = TextAlign.Center
                        )
                        pendingApproval.items.take(3).forEach { line ->
                            Text(
                                text = "• $line",
                                style = MaterialTheme.typography.bodySmall,
                                color = tone.content.copy(alpha = 0.85f)
                            )
                        }
                    }
                }
                item {
                    Row(
                        modifier = Modifier.transformedHeight(this, spec),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        FilledIconButton(
                            onClick = { onResolveApproval(pendingApproval.requestId, false) },
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = scheme.errorContainer,
                                contentColor = scheme.onErrorContainer
                            )
                        ) {
                            Icon(Icons.Rounded.Close, contentDescription = "Deny")
                        }
                        FilledIconButton(
                            onClick = { onResolveApproval(pendingApproval.requestId, true) },
                            colors = IconButtonDefaults.filledIconButtonColors(
                                containerColor = NiblSuccessContainer,
                                contentColor = NiblSuccess
                            )
                        ) {
                            Icon(Icons.Rounded.Check, contentDescription = "Approve")
                        }
                    }
                }
            } else if (state.isLoading) {
                item { LoadingBlock("Thinking…") }
            }

            if (state.error != null) {
                item {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec)
                            .clip(AssistantBubbleShape)
                            .background(scheme.errorContainer)
                            .padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            Icons.Rounded.ErrorOutline,
                            contentDescription = null,
                            tint = scheme.onErrorContainer,
                            modifier = Modifier.size(18.dp)
                        )
                        Text(
                            text = state.error,
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onErrorContainer,
                            modifier = Modifier.padding(start = 8.dp)
                        )
                    }
                }
            }

            if (state.answer != null) {
                item {
                    Text(
                        text = state.answer,
                        style = MaterialTheme.typography.bodyMedium,
                        color = tone.content,
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec)
                            .padding(end = 10.dp)
                            .clip(AssistantBubbleShape)
                            .background(tone.container)
                            .padding(horizontal = 12.dp, vertical = 10.dp)
                    )
                }
            }

            if (state.options.isNotEmpty() && !state.isLoading) {
                items(state.options) { option ->
                    FilledTonalButton(
                        onClick = { onSelectOption(option) },
                        modifier = Modifier
                            .fillMaxWidth()
                            .transformedHeight(this, spec),
                        transformation = SurfaceTransformation(spec),
                        label = { Text(option, maxLines = 3) }
                    )
                }
            }

            if (!state.isLoading) {
                item {
                    CompactButton(
                        onClick = onDone,
                        modifier = Modifier.transformedHeight(this, spec),
                        colors = ButtonDefaults.filledTonalButtonColors(),
                        label = { Text("Done") }
                    )
                }
            }
        }
    }
}
