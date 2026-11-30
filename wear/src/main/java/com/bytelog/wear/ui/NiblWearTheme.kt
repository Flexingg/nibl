package com.bytelog.wear.ui

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.wear.compose.material.Colors
import androidx.wear.compose.material.MaterialTheme

object NiblWearColors {
    val Tomato = Color(0xFFF2542D)
    val TomatoSoft = Color(0xFFFFB4A1)
    val OnTomato = Color(0xFFFFFFFF)
    val Surface = Color(0xFF1F1715)
    val SurfaceHigh = Color(0xFF2D221F)
    val Cream = Color(0xFFF1DFDA)
    val Muted = Color(0xFFC5B1AB)
    val Protein = Color(0xFF8CCDFF)
    val Carbs = Color(0xFFF5C46B)
    val Fat = Color(0xFFFFB1C1)
    val Water = Color(0xFF8CCDFF)
    val Success = Color(0xFF7DDC9A)
    val Error = Color(0xFFFF897D)
}

private val WearColorPalette = Colors(
    primary = NiblWearColors.Tomato,
    primaryVariant = NiblWearColors.TomatoSoft,
    secondary = NiblWearColors.Protein,
    secondaryVariant = NiblWearColors.Carbs,
    background = Color.Black,
    surface = NiblWearColors.Surface,
    error = NiblWearColors.Error,
    onPrimary = NiblWearColors.OnTomato,
    onSecondary = Color.Black,
    onBackground = NiblWearColors.Cream,
    onSurface = NiblWearColors.Cream,
    onSurfaceVariant = NiblWearColors.Muted,
    onError = Color.Black
)

@Composable
fun NiblWearTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colors = WearColorPalette,
        content = content
    )
}
