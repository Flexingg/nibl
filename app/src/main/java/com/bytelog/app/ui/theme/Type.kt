package com.bytelog.app.ui.theme

import androidx.compose.material3.Typography
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.compose.ui.text.font.Font
import com.bytelog.app.R

internal val SaltDisplay = FontFamily(
    Font(R.font.salt_jakarta_medium, FontWeight.Medium),
    Font(R.font.salt_jakarta_semibold, FontWeight.SemiBold),
    Font(R.font.salt_jakarta_extrabold, FontWeight.ExtraBold)
)

private fun heading(size: Int, height: Int, spacing: Float, weight: FontWeight = FontWeight.ExtraBold) =
    TextStyle(fontFamily = SaltDisplay, fontWeight = weight, fontSize = size.sp, lineHeight = height.sp, letterSpacing = spacing.sp)

/** Keep the system typeface for body text, including dense lists and editable values. */
val Typography = Typography(
    displayLarge = heading(48, 58, -1.6f),
    displayMedium = heading(42, 52, -1.2f),
    displaySmall = heading(36, 44, -1f),
    headlineLarge = heading(32, 40, -0.9f),
    headlineMedium = heading(26, 34, -0.6f),
    headlineSmall = heading(22, 30, -0.4f),
    titleLarge = heading(19, 26, -0.3f),
    titleMedium = heading(16, 23, -0.15f, FontWeight.SemiBold),
    titleSmall = heading(14, 20, 0f, FontWeight.SemiBold),
    labelLarge = heading(14, 20, 0f, FontWeight.SemiBold),
    labelMedium = heading(12, 16, 0.1f, FontWeight.SemiBold),
    labelSmall = heading(11, 16, 0.15f, FontWeight.SemiBold),
    bodyMedium = TextStyle(fontSize = 15.sp, lineHeight = 22.sp)
)
