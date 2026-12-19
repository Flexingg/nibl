package com.bytelog.app.ui

import androidx.compose.ui.test.junit4.ComposeTestRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.hasScrollToKeyAction
import androidx.compose.ui.test.performScrollToKey

/** "N foods · tap to show": a meal whose time has passed today (or any meal on an earlier day) starts folded. */
fun ComposeTestRule.hasFoldedMeal(): Boolean =
    onAllNodesWithText("tap to show", substring = true).fetchSemanticsNodes().isNotEmpty()

/**
 * Opens the meals on screen that start folded, so a test sees their foods whatever the time of day it runs at.
 * A tap on a meal's header opens it (after the double-tap window, as a double tap copies yesterday's meal).
 */
fun ComposeTestRule.openFoldedMeals() {
    repeat(10) {
        if (!hasFoldedMeal()) return
        onAllNodesWithText("tap to show", substring = true)[0].performClick()
        mainClock.advanceTimeBy(500)
        waitForIdle()
    }
}

/** Dashboard cards can put a meal outside the initial lazy list viewport. */
fun ComposeTestRule.scrollToMeal(name: String) {
    val lists = onAllNodes(hasScrollToKeyAction())
    waitUntil(20_000) {
        lists.fetchSemanticsNodes().indices.any { index ->
            runCatching { lists[index].performScrollToKey(name) }.isSuccess
        }
    }
    waitForIdle()
    check(onAllNodesWithText(name, substring = true).fetchSemanticsNodes().isNotEmpty()) { "$name never shown" }
}
