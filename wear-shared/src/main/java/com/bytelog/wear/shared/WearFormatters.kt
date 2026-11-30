package com.bytelog.wear.shared

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToInt

/** Formats a quantity nicely for watch displays (e.g. 0.5 -> "½", 1.5 -> "1½", 150.0 -> "150"). */
fun formatWearQuantity(q: Float): String {
    val r = (q * 100f).roundToInt() / 100f
    return when {
        abs(r - r.roundToInt()) < 0.001f -> r.roundToInt().toString()
        abs(r - 0.25f) < 0.001f -> "¼"
        abs(r - 0.5f) < 0.001f -> "½"
        abs(r - 0.75f) < 0.001f -> "¾"
        abs(r % 1f - 0.5f) < 0.001f -> "${r.toInt()}½"
        else -> String.format(Locale.US, "%.2f", r).trimEnd('0').trimEnd('.')
    }
}

/** Pluralizes "serving" cleanly when quantity > 1. */
fun wearUnitLabel(unit: String, quantity: Float): String = when {
    unit.equals("serving", ignoreCase = true) && quantity > 1.001f -> "servings"
    else -> unit
}

/** Formats a combined portion string like "1½ servings" or "150 g". */
fun formatWearPortion(quantity: Float, unit: String): String =
    "${formatWearQuantity(quantity)} ${wearUnitLabel(unit, quantity)}"
