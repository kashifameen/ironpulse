package com.ironpulse.wear

import com.ironpulse.shared.WearRoutineSummary
import com.ironpulse.shared.WearRoutinesPayload
import org.junit.Assert.assertEquals
import org.junit.Test

class NextRoutineTileTextTest {

    private val payload = WearRoutinesPayload(
        routines = listOf(
            WearRoutineSummary("r1", "Push", "MON", 6),
            WearRoutineSummary("r2", "Pull", "THU", 1),
        ),
        todayRoutineId = "r1",
        dayKey = "MON",
    )

    @Test
    fun showsTodaysRoutine() {
        assertEquals("Next: Push" to "TODAY • 6 exercises", nextRoutineTileText(payload, "MON"))
    }

    @Test
    fun followsTheCalendarWithoutANewPayloadFromThePhone() {
        // Thursday, with the list the phone published on Monday.
        assertEquals("Next: Pull" to "TODAY • 1 exercise", nextRoutineTileText(payload, "THU"))
        // Rest day: the next session, labelled with its weekday.
        assertEquals("Next: Pull" to "THU • 1 exercise", nextRoutineTileText(payload, "TUE"))
        assertEquals("Next: Push" to "MON • 6 exercises", nextRoutineTileText(payload, "SAT"))
    }

    @Test
    fun explainsWhenNoPlanHasBeenSynced() {
        val empty = "No plan yet" to "Open IronPulse on your phone"
        assertEquals(empty, nextRoutineTileText(null, "MON"))
        assertEquals(empty, nextRoutineTileText(WearRoutinesPayload(), "MON"))
    }
}
