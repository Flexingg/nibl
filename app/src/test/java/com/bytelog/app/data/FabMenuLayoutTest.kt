package com.bytelog.app.data

import com.bytelog.app.data.repository.FabAction
import com.bytelog.app.data.repository.FabMenuLayout
import com.bytelog.app.ui.diary.diaryMenuItems
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FabMenuLayoutTest {
    @Test fun theDefaultShowsFourPrimaryAndFiveSecondaryActions() {
        val d = FabMenuLayout.DEFAULT
        assertEquals(listOf("search", "photo", "scan", "ask", "family", "water", "weight", "reports", "settings"), d.visible.map { it.key })
        assertEquals(d, FabMenuLayout.parse("settings,family,ask,import,photo,scan,search"))
        assertTrue(d.isDefault)
        assertEquals(d, FabMenuLayout.parse(null)); assertEquals(d, FabMenuLayout.parse(""))
    }

    @Test fun anOrderSurvivesSavingAndHiddenActionsStayHidden() {
        val l = FabMenuLayout.DEFAULT.move(5, 4).toggle(FabAction.FAMILY, false)
        assertEquals(FabAction.WATER, l.order[4])
        assertEquals(l, FabMenuLayout.parse(l.encode()))
        assertTrue(FabAction.FAMILY !in l.visible)
    }

    @Test fun eachGroupCanMoveWithoutCrossingTheBoundary() {
        val custom = FabMenuLayout.DEFAULT.move(3, 0).move(7, 4)
        assertEquals(listOf("ask", "search", "photo", "scan", "reports"), custom.visible.take(5).map { it.key })
        assertEquals(custom, FabMenuLayout.parse(custom.encode()))
        assertEquals(custom, custom.move(3, 4))
        assertEquals(custom, custom.move(4, 3))
    }

    @Test fun existingOrdersAndHiddenFlagsCannotReplaceLargeCards() {
        val saved = "import,photo,settings,family,scan,water,weight,reports,search,ask"
        val layout = FabMenuLayout.parse(saved)
        assertEquals(listOf("Search", "Picture", "Scan", "Donkey"), layout.visible.take(4).map { it.label })
        assertEquals(listOf("import", "settings", "family", "water", "weight", "reports"),
            layout.visible.drop(4).map { it.key })
        assertEquals(layout, layout.move(4, 0))
        assertEquals(layout, layout.move(0, 5))
        assertEquals(layout, layout.toggle(FabAction.ASK, false))
        assertEquals(layout, FabMenuLayout.parse(saved.replace("ask", "-ask").replace("search", "-search")))
        assertEquals(layout, FabMenuLayout.parse(layout.encode()))
    }

    @Test fun settingsCanNeverBeHidden() {
        val l = FabMenuLayout.DEFAULT.toggle(FabAction.SETTINGS, false)
        assertTrue(FabAction.SETTINGS in l.visible)
        assertTrue(FabAction.SETTINGS in FabMenuLayout.parse("-settings,search").visible)
    }

    @Test fun unknownKeysDropAndNewActionsAppear() {
        val l = FabMenuLayout.parse("search,teleport,scan,search")
        // The saved ones keep their order; the rest come back at their default spots
        assertTrue(l.order.indexOf(FabAction.SEARCH) < l.order.indexOf(FabAction.SCAN))
        assertEquals(FabAction.SEARCH, l.order.first())
        assertEquals(FabAction.entries.toSet(), l.order.toSet())
        assertEquals(FabAction.entries.size, l.order.size)
    }

    @Test fun theMenuFollowsTheOrderAndSkipsWhatTheAppCantDo() {
        var opened = ""
        val layout = FabMenuLayout.parse("search,family,settings,-ask")
        val items = diaryMenuItems(layout, mapOf(
            FabAction.SEARCH to { opened = "search" }, FabAction.SETTINGS to { opened = "settings" }, FabAction.ASK to { opened = "ask" }
        ))
        // Family has no handler. A saved preference cannot hide Donkey.
        assertEquals(listOf("Search", "Donkey", "Settings"), items.map { it.label })
        items[2].onClick(); assertEquals("settings", opened)
    }
}
