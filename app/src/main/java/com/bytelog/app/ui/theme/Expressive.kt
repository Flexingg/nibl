package com.bytelog.app.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import com.bytelog.app.ui.diary.BlobShape
import com.bytelog.app.ui.diary.blobPath

/** A tonal panel. Reserve the larger petal for summaries, away from the leading text. */
@Composable
internal fun Modifier.saltPanel(accent: Color = MaterialTheme.colorScheme.primary, featured: Boolean = false): Modifier {
    val base = MaterialTheme.colorScheme.surfaceContainer
    val panel = clip(if (featured) MaterialTheme.shapes.extraLarge else MaterialTheme.shapes.large)
        .background(lerp(base, accent, if (featured) 0.13f else 0.045f))
    if (!featured) return panel
    return panel.drawWithCache {
        val radius = minOf(size.height * 0.75f, size.width * 0.36f)
        val path = blobPath(BlobShape.FLOWER8.radii(), 12f, radius, Offset(size.width, size.height * 0.9f))
        onDrawBehind { drawPath(path, accent.copy(alpha = 0.075f)) }
    }
}

internal val SheetShape = RoundedCornerShape(topStart = 36.dp, topEnd = 36.dp)

@Composable
internal fun SheetGrip() {
    Box(Modifier.padding(vertical = 14.dp).size(44.dp, 5.dp)
        .background(MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f), CircleShape))
}

/** Keep the caller's expansion state and dismissal policy, including unsaved edits. */
@OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
internal fun SaltSheet(
    onDismissRequest: () -> Unit,
    sheetState: androidx.compose.material3.SheetState,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismissRequest,
        sheetState = sheetState,
        shape = SheetShape,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        contentColor = MaterialTheme.colorScheme.onSurface,
        dragHandle = { SheetGrip() },
        content = content
    )
}

@Composable
internal fun SaltMenu(
    expanded: Boolean,
    onDismissRequest: () -> Unit,
    content: @Composable androidx.compose.foundation.layout.ColumnScope.() -> Unit
) {
    androidx.compose.material3.DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismissRequest,
        shape = MaterialTheme.shapes.medium,
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
        shadowElevation = 5.dp,
        content = content
    )
}

internal object FlowerShape : androidx.compose.ui.graphics.Shape {
    private val petals = BlobShape.FLOWER8.radii()
    override fun createOutline(
        size: androidx.compose.ui.geometry.Size,
        layoutDirection: androidx.compose.ui.unit.LayoutDirection,
        density: androidx.compose.ui.unit.Density
    ) = androidx.compose.ui.graphics.Outline.Generic(
        blobPath(petals, 0f, size.minDimension / 2.18f, androidx.compose.ui.geometry.Offset(size.width / 2, size.height / 2))
    )
}
