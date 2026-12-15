package com.bytelog.app.research

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ToolCatalogTest {

    private fun read(tool: String, args: String = "{}") = ToolCatalog.isRead(tool, obj(args))

    @Test fun manageToolsFollowTheirAction() {
        assertTrue(read("salt_manage_food", """{"action":"search_food","food_name":"rice"}"""))
        assertTrue(read("salt_manage_food", """{"action":"lookup_food_nutrition","food_name":"rice"}"""))
        assertTrue(read("salt_manage_food", """{"action":"list_diary"}"""))
        assertTrue(read("salt_manage_checkin", """{"action":"get_biometrics_history"}"""))
        assertFalse(read("salt_manage_food", """{"action":"log_food","food_name":"rice"}"""))
        assertFalse(read("salt_manage_food", """{"action":"create_food"}"""))
        assertFalse(read("salt_manage_food", """{"action":"delete_entry","entry_id":"1"}"""))
        assertFalse(read("salt_manage_food", """{"action":"update_food_variant"}"""))
        assertFalse(read("salt_manage_goals", """{"action":"set_goals"}"""))
        assertFalse(read("salt_manage_food", """{"action":"copy_from_yesterday"}"""))
    }

    @Test fun aManageToolWithoutAnActionCountsAsAWrite() {
        assertFalse(read("salt_manage_food", """{"food_name":"rice"}"""))
        assertFalse(read("salt_manage_profile"))
    }

    @Test fun plainReadToolsAreReads() {
        assertTrue(read("salt_get_food_diary"))
        assertTrue(read("salt_search_foods", """{"food_name":"x"}"""))
        assertTrue(read("salt_list_foods"))
        assertTrue(read("salt_get_nutrition_summary"))
    }

    @Test fun unknownAndPhotoToolsAskFirst() {
        assertFalse(read("salt_log_food_photo"))
        assertFalse(read("salt_something_new"))
        assertFalse(read("salt_scan_label"))
    }

    @Test fun changesReadAsPlainLanguage() {
        val today = java.time.LocalDate.of(2026, 11, 24)
        fun h(tool: String, args: String) = ToolCatalog.humanize(tool, obj(args), today)
        assertEquals("Log food: 2 serving Greek yogurt · Breakfast · today · 150 kcal" to emptyList<String>(),
            h("salt_manage_food", """{"action":"log_food","food_name":"Greek yogurt","quantity":2.0,"unit":"serving","meal_type":"breakfast","entry_date":"2026-11-24","calories":150}"""))
        assertEquals("Log food: 1.5 cup rice · yesterday", h("salt_manage_food", """{"action":"log_food","food_name":"rice","quantity":1.5,"unit":"cup","date":"2026-11-23"}""").first)
        assertEquals("Log food: oats · Fri 20 Nov", h("salt_manage_food", """{"action":"log_food","food_name":"oats","date":"2026-11-20"}""").first)
        // What isn't in the headline is listed, readably; nulls are skipped
        val (head, details) = h("salt_manage_food", """{"action":"delete_entry","entry_id":"e-42","reason":null,"items":[1,2]}""")
        assertEquals("Delete entry", head)
        assertEquals(listOf("Entry id: e-42", "Items: 2 items"), details)
        // A meal's foods are named
        val meal = h("salt_manage_food", """{"action":"log_meal","meal":"lunch","date":"2026-11-24","items":[{"food_name":"eggs","quantity":3},{"food_name":"toast","quantity":1.0}]}""")
        assertEquals("Log meal: Lunch · today" to listOf("Items: 3 eggs, 1 toast"), meal)
        assertEquals(listOf("Items: 2 items"), h("salt_manage_food", """{"action":"log_meal","items":[{"food_id":"a"},{"food_name":"toast"}]}""").second)
        // No action: named after the tool
        assertEquals("Goals: 1800 kcal", h("salt_manage_goals", """{"calories":1800}""").first)
    }
}

