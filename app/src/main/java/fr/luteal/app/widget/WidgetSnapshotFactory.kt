package fr.luteal.app.widget

import fr.luteal.core.data.datastore.UserPreferences
import fr.luteal.core.model.AgeBand
import fr.luteal.core.model.CachedDuoCycleProjection
import fr.luteal.core.model.Cycle
import fr.luteal.core.model.CycleEstimateCalculator
import fr.luteal.core.model.DuoCycleProjectionStatus
import fr.luteal.core.model.PillDayStatus
import fr.luteal.core.model.PillRegimenCalculator
import java.time.Duration
import java.time.Instant
import java.time.LocalDate
import java.time.temporal.ChronoUnit
import javax.inject.Inject

/** Pure mapping from domain data to the deliberately small widget surface. */
class WidgetSnapshotFactory @Inject constructor() {
    fun personal(
        cycles: List<Cycle>,
        preferences: UserPreferences,
        hasTodayObservation: Boolean,
        today: LocalDate
    ): PersonalWidgetSnapshot {
        if (!preferences.hasCompletedOnboarding) {
            return PersonalWidgetSnapshot.OnboardingRequired
        }

        val estimateResult = CycleEstimateCalculator.evaluate(
            cycles = cycles,
            ageBand = AgeBand.fromId(preferences.ageBand),
            hasTimingContext = preferences.hasTimingContext,
            declaredContexts = preferences.declaredContexts
        )
        val currentCycle = cycles
            .asSequence()
            .filter { it.endDate == null && !it.startDate.isAfter(today) }
            .maxByOrNull(Cycle::startDate)
            ?: return PersonalWidgetSnapshot.NoCurrentCycle(today, estimateResult, pillBreak(preferences, today))

        return PersonalWidgetSnapshot.Available(
            today = today,
            cycleDay = ChronoUnit.DAYS.between(currentCycle.startDate, today).toInt() + 1,
            recordedStart = currentCycle.startDate,
            estimateResult = estimateResult,
            hasTodayObservation = hasTodayObservation,
            pillBreak = pillBreak(preferences, today)
        )
    }

    private fun pillBreak(preferences: UserPreferences, today: LocalDate): PillBreakSummary? {
        val config = preferences.pillRegimenConfig
        if (!preferences.isPillRegimenEnabled || config.startDate == null) return null
        return when (val status = PillRegimenCalculator.evaluate(config, today)) {
            is PillDayStatus.PauseDay -> PillBreakSummary(
                nextStart = null,
                dayOfPause = status.dayOfPause,
                pauseDays = status.pauseDays
            )
            else -> {
                // Continuous use has no break and no expected bleed: fall back
                // to the history estimate rather than show nothing.
                val start = PillRegimenCalculator.nextPauseStart(config, today) ?: return null
                PillBreakSummary(nextStart = start, pauseDays = config.pauseDays)
            }
        }
    }

    fun duo(
        hasAccount: Boolean,
        cached: CachedDuoCycleProjection?,
        now: Instant
    ): DuoWidgetSnapshot {
        if (!hasAccount) return DuoWidgetSnapshot.SetupRequired
        cached ?: return DuoWidgetSnapshot.NoCachedProjection

        return when (cached.status) {
            DuoCycleProjectionStatus.NO_PAYLOAD -> DuoWidgetSnapshot.NoCachedProjection
            DuoCycleProjectionStatus.KEY_MISSING -> DuoWidgetSnapshot.KeyMissing
            DuoCycleProjectionStatus.INVALID_PAYLOAD -> DuoWidgetSnapshot.InvalidPayload
            DuoCycleProjectionStatus.ACTIVE -> {
                val cycleDay = cached.cycleDay.takeIf { cached.cycleDayGranted }
                val estimateStart = cached.estimateStart.takeIf { cached.estimateGranted }
                val estimateEnd = cached.estimateEnd.takeIf { cached.estimateGranted }
                val estimateCentral = cached.estimateCentral.takeIf { cached.estimateGranted }
                if (cycleDay == null && (estimateStart == null || estimateEnd == null)) {
                    DuoWidgetSnapshot.NothingShared
                } else {
                    val freshness = WidgetFreshness.of(cached.refreshedAt, now)
                    DuoWidgetSnapshot.Available(
                        cycleDay = cycleDay,
                        estimateStart = estimateStart,
                        estimateEnd = estimateEnd,
                        estimateCentral = estimateCentral,
                        refreshedAt = cached.refreshedAt,
                        freshness = freshness
                    )
                }
            }
        }
    }
}
