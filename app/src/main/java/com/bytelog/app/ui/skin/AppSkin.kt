package com.bytelog.app.ui.skin

import androidx.compose.runtime.staticCompositionLocalOf

/**
 * A skin is a whole user interface on top of the same app: the same view models, repositories, navigation routes
 * and features, drawn by a different home screen with its own layout, gestures, theme and type.
 *
 * - [CLASSIC]: the folding diary with expressive Material surfaces.
 * - [EXPRESSIVE]: Material 3 Expressive. A tabbed app (Today, Plan, Kitchen, You) with a shape-morphing hero, a
 *   floating toolbar, connected button groups and springy, tonal surfaces.
 * - [LIQUID]: two vessels (calories and protein) that fill with liquid as you eat, a docked search pill that logs
 *   in one tap, a swipeable 20 oz hydration tank and a pull-up drawer holding everything else.
 *
 * Pages a skin doesn't redraw itself (settings, recipes, reports...) are shared, wearing the skin's theme.
 */
enum class AppSkin(val label: String, val tagline: String) {
    CLASSIC("Classic", "Folding diary, expressive cards and quick actions"),
    EXPRESSIVE("Expressive", "Material 3 Expressive: tabs, morphing shapes, a floating toolbar"),
    LIQUID("Liquid", "Vessels that fill as you eat. Hold to look inside");

    companion object {
        val DEFAULT = CLASSIC
        fun fromName(name: String?): AppSkin = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}

/** The skin drawing the app right now. */
val LocalAppSkin = staticCompositionLocalOf { AppSkin.DEFAULT }
