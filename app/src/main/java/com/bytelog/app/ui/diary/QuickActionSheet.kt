package com.bytelog.app.ui.diary

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun QuickActionSheet(items: List<FabMenuItem>, dismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            Modifier.testTag("quick-actions").fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp, 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val primary = FabAction.primary.mapNotNull { action -> items.firstOrNull { it.action == action } }
            val secondary = items.filterNot { it.action in FabAction.primary }
            primary.chunked(2).forEach { pair ->
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    pair.forEach { item ->
                        Surface(
                            onClick = { dismiss(); item.onClick() },
                            modifier = Modifier.weight(1f),
                            color = colors.surfaceContainerHigh,
                            shape = RoundedCornerShape(22.dp)
                        ) {
                            Column(
                                Modifier.padding(10.dp, 14.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                val accent = when (item.action) {
                                    FabAction.SEARCH -> Color(0xFF92C5FF)
                                    FabAction.SCAN -> Color(0xFFFF9E91)
                                    FabAction.ASK -> Color(0xFFD7B1FF)
                                    FabAction.PHOTO -> Color(0xFF70DFCA)
                                    else -> Color(0xFFFFD38B)
                                }
                                Icon(item.icon, null, Modifier.size(42.dp).background(accent, CircleShape).padding(9.dp), tint = Color(0xFF172132))
                                Text(item.label, style = MaterialTheme.typography.titleSmall, textAlign = TextAlign.Center)
                            }
                        }
                    }
                }
            }
            Surface(shape = RoundedCornerShape(22.dp), color = colors.surfaceContainerHigh) {
                Column {
                    secondary.forEachIndexed { i, item ->
                        if (i > 0) HorizontalDivider(Modifier.padding(start = 54.dp), color = colors.outlineVariant)
                        Surface(onClick = { dismiss(); item.onClick() }, color = Color.Transparent) {
                            Row(Modifier.fillMaxWidth().heightIn(min = 50.dp).padding(horizontal = 16.dp),
                                verticalAlignment = Alignment.CenterVertically) {
                                Icon(item.icon, null, Modifier.size(22.dp), tint = colors.primary)
                                Spacer(Modifier.width(16.dp))
                                Text(item.label, style = MaterialTheme.typography.bodyLarge)
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
        }
    }
}
