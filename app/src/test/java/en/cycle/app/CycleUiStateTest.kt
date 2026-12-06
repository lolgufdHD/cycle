package en.cycle.app

import en.cycle.core.model.Cycle
import en.cycle.core.model.CycleEstimate
import en.cycle.core.model.BiomarkerObservation
import en.cycle.core.model.CycleEstimateResult
import en.cycle.core.model.CurrentCyclePhase
import en.cycle.core.model.DailyEntry
import en.cycle.core.model.PhaseCertainty
import en.cycle.core.model.PhaseIndeterminateReason
import java.time.LocalDate
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class CycleUiStateTest {

    @Test
    fun defaultInitializationState() {
        val today = LocalDate.of(2026, 9, 2)
        val defaultState = CycleUiState(today = today)

        assertFalse(defaultState.isInitializing)
        assertNull(defaultState.todayEntry)
        assertNull(defaultState.todayBiomarker)
        assertNull(defaultState.dayOfCycle)
        assertNull(defaultState.estimate)
        assertEquals(
            CurrentCyclePhase.Indeterminate(PhaseIndeterminateReason.NO_CURRENT_CYCLE),
            defaultState.currentPhase
        )

        val coldStartState = CycleUiState(today = today, isInitializing = true)
        assertTrue(coldStartState.isInitializing)
    }

    @Test
    fun precomputedValuesAreStoredDirectly() {
        val today = LocalDate.of(2026, 9, 2)
        val cycle = Cycle(id = "cycle-1", startDate = today.minusDays(10))
        val todayEntry = DailyEntry(date = today)
        val estimate = CycleEstimate(
            earliestDate = today.plusDays(15),
            centralDate = today.plusDays(18),
            latestDate = today.plusDays(21),
            cycleCount = 4,
            variabilityDays = 3
        )
        val phase = CurrentCyclePhase.Available(
            phase = en.cycle.core.model.CyclePhase.FOLLICULAR,
            certainty = PhaseCertainty.ESTIMATED
        )

        val state = CycleUiState(
            today = today,
            cycles = listOf(cycle),
            currentCycle = cycle,
            entries = listOf(todayEntry),
            isInitializing = false,
            todayEntry = todayEntry,
            dayOfCycle = 11,
            estimate = estimate,
            currentPhase = phase
        )

        assertFalse(state.isInitializing)
        assertEquals(todayEntry, state.todayEntry)
        assertEquals(11, state.dayOfCycle)
        assertEquals(estimate, state.estimate)
        assertEquals(phase, state.currentPhase)
    }

    @Test
    fun defaultsDeriveValuesWhenNotPassedExplicitly() {
        val today = LocalDate.of(2026, 9, 2)
        val cycle = Cycle(id = "cycle-1", startDate = today.minusDays(4))
        val todayEntry = DailyEntry(date = today)

        val state = CycleUiState(
            today = today,
            currentCycle = cycle,
            entries = listOf(todayEntry)
        )

        assertEquals(todayEntry, state.todayEntry)
        assertEquals(5, state.dayOfCycle)
    }

    @Test
    fun todayBiomarkerIsDerivedFromBiomarkersList() {
        val today = LocalDate.of(2026, 9, 2)
        val yesterday = today.minusDays(1)
        val todayBiomarker = BiomarkerObservation(date = today, notes = "Morning BBT 36.65")
        val pastBiomarker = BiomarkerObservation(date = yesterday, notes = "Past note")

        val state = CycleUiState(
            today = today,
            biomarkers = listOf(pastBiomarker, todayBiomarker)
        )

        assertEquals(todayBiomarker, state.todayBiomarker)
    }
}
