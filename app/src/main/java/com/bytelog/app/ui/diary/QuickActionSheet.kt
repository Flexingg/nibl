package com.bytelog.app.ui.diary

import com.bytelog.app.ui.components.popIn
import com.bytelog.app.ui.components.pressBounce
import com.bytelog.app.ui.theme.cardMotif
import com.bytelog.app.ui.theme.FlowerShape
import com.bytelog.app.ui.theme.SaltSheet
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

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun QuickActionSheet(items: List<FabMenuItem>, dismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    SaltSheet(
        onDismissRequest = dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true)
    ) {
        Column(
            Modifier.testTag("quick-actions").fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp, 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            val (primary, secondary) = items.partition { it.action in FabAction.primary }
            val shown = androidx.compose.runtime.remember { mutableSetOf<Any>() }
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
}
