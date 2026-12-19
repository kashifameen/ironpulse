package com.ironpulse.app

import com.ironpulse.app.data.FoodServerSync
import com.ironpulse.shared.NutritionLogEntry
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class FoodServerSyncTest {
    private val today = LocalDate.parse("2026-12-19")
    private fun food(id: String, date: String, kcal: Int = 300, slot: String = "lunch") =
        NutritionLogEntry(id = id, dateKey = date, mealSlot = slot, name = "Food $id", calories = kcal, proteinGrams = 20.0)

    @Test
    fun `upload sends the phone's own foods in the last 30 days with a replace window`() {
        val logs = listOf(
            food("a", "2026-12-19"),
            food("b", "2026-11-20"), // first day of the window
            food("c", "2026-11-19"), // just outside
            food("hc_nut_x", "2026-12-18", slot = "dinner"), // imported from MyFitnessPal: still the user's food
            food("web_w1", "2026-12-18"), // came from the website: never sent back
        )
        val body = FoodServerSync.uploadBody(logs, today)
        val ids = body["entries"]!!.jsonArray.map { it.jsonObject["external_id"]!!.jsonPrimitive.content }
        assertEquals(listOf("phone:a", "phone:b", "phone:hc_nut_x"), ids)
        val replace = body["replace"]!!.jsonObject
        assertEquals("phone:", replace["external_id_prefix"]!!.jsonPrimitive.content)
        assertEquals("2026-11-20", replace["from_date"]!!.jsonPrimitive.content)
        assertEquals("2026-12-19", replace["to_date"]!!.jsonPrimitive.content)
        val first = body["entries"]!!.jsonArray[0].jsonObject
        assertEquals("lunch", first["meal_slot"]!!.jsonPrimitive.content)
        assertEquals(300.0, first["calories"]!!.jsonPrimitive.content.toDouble(), 0.0)
    }

    @Test
    fun `only the website's foods in the window come back, as read-only entries`() {
        val rows = Json.parseToJsonElement(
            """
            [
              {"id":"1","external_id":"web:food_1","date_str":"2026-12-18","meal_slot":"breakfast","name":"Porridge","calories":350.6,"protein_g":12,"carbs_g":55,"fat_g":7},
              {"id":"2","external_id":"phone:a","date_str":"2026-12-18","meal_slot":"lunch","name":"Echo of a phone food","calories":300},
              {"id":"3","external_id":"mfp_x","date_str":"2026-12-18","name":"CSV import","calories":500},
              {"id":"4","external_id":"web:food_old","date_str":"2026-10-01","name":"Too old","calories":100},
              {"id":"5","external_id":"web:","date_str":"2026-12-18","name":"No id","calories":100},
              {"id":"6","external_id":"web:food_2","date_str":"2026-12-19","meal_slot":"Snack","name":"Apple","calories":80}
            ]
            """.trimIndent(),
        )
        val web = FoodServerSync.websiteEntries(rows, today)
        assertEquals(listOf("web_food_1", "web_food_2"), web.map { it.id })
        assertEquals(351, web[0].calories)
        assertEquals("breakfast", web[0].mealSlot)
        assertEquals("snacks", web[1].mealSlot)
        assertTrue(web.all { it.isFromWebsite && it.isReadOnly && !it.isImported })
        assertTrue(FoodServerSync.websiteEntries(Json.parseToJsonElement("""{"detail":"x"}"""), today).isEmpty())
    }

    @Test
    fun `merge replaces website foods in the window and leaves everything else alone`() {
        val mine = food("a", "2026-12-19")
        val oldWeb = food("web_gone", "2026-12-18").copy(source = "website", servingLabel = "logged on the website")
        val ancientWeb = food("web_ancient", "2026-10-01")
        val current = listOf(mine, oldWeb, ancientWeb)
        val fresh = listOf(food("web_new", "2026-12-19").copy(source = "website", servingLabel = "logged on the website"))

        val merged = FoodServerSync.mergeWebsiteEntries(current, fresh, today)!!
        assertEquals(setOf("a", "web_ancient", "web_new"), merged.map { it.id }.toSet())
        assertTrue("new website foods get a logged time", merged.first { it.id == "web_new" }.loggedAtEpochMs > 0)

        // Nothing new from the server: no write
        assertNull(FoodServerSync.mergeWebsiteEntries(merged, fresh, today))
        // The website deleted its food: it goes here too
        val afterDelete = FoodServerSync.mergeWebsiteEntries(merged, emptyList(), today)!!
        assertFalse(afterDelete.any { it.id == "web_new" })
        assertTrue(afterDelete.any { it.id == "a" })
    }
}
