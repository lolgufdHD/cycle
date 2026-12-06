package fr.luteal.core.data.clue

import fr.luteal.core.model.BleedingIntensity
import fr.luteal.core.model.Cycle
import fr.luteal.core.model.DailyEntry
import fr.luteal.core.model.PillRegimenConfig
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.Instant
import java.time.LocalDate

class ClueImportPlannerTest {

    private val now = Instant.parse("2026-12-06T12:00:00Z")
    private fun d(s: String) = LocalDate.parse(s)
    private fun m(type: String, date: String, vararg options: String) = ClueMeasurement(type, d(date), options.toList())

    private fun plan(
        export: ClueExport,
        existing: List<DailyEntry> = emptyList(),
        cycles: List<Cycle> = emptyList(),
        pill: PillRegimenConfig = PillRegimenConfig(),
        precedence: ImportPrecedence = ImportPrecedence.KEEP_EXISTING
    ) = ClueImportPlanner.plan(export, existing, cycles, pill, precedence, now)

    private val sample = ClueExport(
        measurements = listOf(
            m("period", "2026-10-16", "light"),
            m("period", "2026-10-17", "heavy"),
            m("period", "2026-10-18", "medium"),
            m("spotting", "2026-10-30", "brown"),
            m("period", "2026-11-11", "light"),
            m("period", "2026-11-12", "medium"),
            m("pain", "2026-10-17", "period_cramps"),
            m("pain", "2026-10-20", "pain_free"),
            m("ailments", "2026-10-25", "uti"),
            m("ailments", "2026-10-26", "cold_flu"),
            m("birth_control_pill", "2026-10-21", "taken"),
            m("birth_control_pill", "2026-10-22", "double_dose"),
            m("birth_control_pill", "2026-10-23", "missed")
        ),
        birthControl = ClueBirthControl("combined_pill", "21d_7d", d("2025-12-17")),
        pillReminderTime = "21:30"
    )

    @Test
    fun `maps flow, spotting, pain and uti to Luteal fields`() {
        val result = plan(sample)
        val byDate = result.entriesToSave.associateBy { it.date }

        assertEquals(BleedingIntensity.HEAVY, byDate.getValue(d("2026-10-17")).bleedingIntensity)
        assertEquals(setOf("cramps"), byDate.getValue(d("2026-10-17")).symptomIds)
        assertEquals(BleedingIntensity.SPOTTING, byDate.getValue(d("2026-10-30")).bleedingIntensity)
        assertEquals(setOf("uti"), byDate.getValue(d("2026-10-25")).symptomIds)
        // "No pain" carries nothing to record.
        assertFalse(d("2026-10-20") in byDate)
        assertEquals(5, result.periodDays)
        assertEquals(1, result.spottingDays)
        assertEquals(mapOf("ailments: cold_flu" to 1), result.notImported)
        assertEquals(d("2026-10-16"), result.firstDate)
        assertEquals(d("2026-11-12"), result.lastDate)
    }

    @Test
    fun `cycle starts come from runs of flow, not from spotting`() {
        val result = plan(sample)
        assertEquals(listOf(d("2026-10-16"), d("2026-11-11")), result.newCycleStarts)

        // A start Luteal already has is not added twice.
        val withExisting = plan(sample, cycles = listOf(Cycle("c", d("2026-10-16"))))
        assertEquals(listOf(d("2026-11-11")), withExisting.newCycleStarts)
    }

    @Test
    fun `keeping Luteal data only fills what is empty`() {
        val existing = listOf(
            DailyEntry(date = d("2026-10-17"), bleedingIntensity = BleedingIntensity.MEDIUM, moodLevel = 4, symptomIds = setOf("headache")),
            DailyEntry(date = d("2026-10-18"), moodLevel = 2)
        )
        val result = plan(sample, existing = existing)
        val byDate = result.entriesToSave.associateBy { it.date }

        val oct17 = byDate.getValue(d("2026-10-17"))
        assertEquals(BleedingIntensity.MEDIUM, oct17.bleedingIntensity)
        assertEquals(4, oct17.moodLevel)
        assertEquals(setOf("headache", "cramps"), oct17.symptomIds)
        // Empty flow is filled in, mood stays.
        val oct18 = byDate.getValue(d("2026-10-18"))
        assertEquals(BleedingIntensity.MEDIUM, oct18.bleedingIntensity)
        assertEquals(2, oct18.moodLevel)
        assertEquals(2, result.changedDays)
    }

    @Test
    fun `preferring Clue replaces flow but keeps other Luteal fields`() {
        val existing = listOf(
            DailyEntry(date = d("2026-10-17"), bleedingIntensity = BleedingIntensity.MEDIUM, moodLevel = 4)
        )
        val result = plan(sample, existing = existing, precedence = ImportPrecedence.PREFER_IMPORTED)
        val oct17 = result.entriesToSave.single { it.date == d("2026-10-17") }

        assertEquals(BleedingIntensity.HEAVY, oct17.bleedingIntensity)
        assertEquals(4, oct17.moodLevel)
    }

    @Test
    fun `unchanged days are not written again`() {
        val existing = listOf(
            DailyEntry(date = d("2026-10-16"), bleedingIntensity = BleedingIntensity.LIGHT)
        )
        val result = plan(sample, existing = existing)
        assertFalse(result.entriesToSave.any { it.date == d("2026-10-16") })
    }

    @Test
    fun `pill settings apply when Luteal has none or Clue is preferred`() {
        val fresh = plan(sample).pill!!
        assertTrue(fresh.appliesSettings)
        assertEquals(21, fresh.activeDays)
        assertEquals(7, fresh.pauseDays)
        assertEquals(d("2025-12-17"), fresh.startDate)
        assertEquals("21:30", fresh.reminderTime)
        // Taken and double dose count, missed does not.
        assertEquals(setOf(d("2026-10-21"), d("2026-10-22")), fresh.takenDates)

        val current = PillRegimenConfig(isEnabled = true, activeDays = 24, pauseDays = 4, startDate = d("2026-01-01"),
            takenDates = setOf(d("2026-10-21")))
        val kept = plan(sample, pill = current).pill!!
        assertFalse(kept.appliesSettings)
        assertEquals(1, kept.newTakenDays)

        val preferred = plan(sample, pill = current, precedence = ImportPrecedence.PREFER_IMPORTED).pill!!
        assertTrue(preferred.appliesSettings)
    }

    @Test
    fun `schedules outside Luteal's limits are not applied`() {
        assertEquals(21 to 7, ClueImportPlanner.parseSchedule("21d_7d"))
        assertEquals(28 to 0, ClueImportPlanner.parseSchedule("28d"))
        assertNull(ClueImportPlanner.parseSchedule("365d"))
        assertNull(ClueImportPlanner.parseSchedule("weekly"))
    }
}
