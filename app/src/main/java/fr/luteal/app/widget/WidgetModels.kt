package fr.luteal.app.widget

import fr.luteal.core.model.CycleEstimateResult
import java.time.Duration
import java.time.Instant
import java.time.LocalDate

sealed interface PersonalWidgetSnapshot {
    data object OnboardingRequired : PersonalWidgetSnapshot

    data class NoCurrentCycle(
        val today: LocalDate,
        val estimateResult: CycleEstimateResult,
        val pillBreak: PillBreakSummary? = null
    ) : PersonalWidgetSnapshot

    data class Available(
        val today: LocalDate,
        val cycleDay: Int,
        val recordedStart: LocalDate,
        val estimateResult: CycleEstimateResult,
        val hasTodayObservation: Boolean,
        val pillBreak: PillBreakSummary? = null
    ) : PersonalWidgetSnapshot

    data object ReadFailure : PersonalWidgetSnapshot
}

/**
 * With pill tracking on, the expected bleed is the pill break, so the widget
 * shows it instead of the estimate from past cycles. [dayOfPause] is set while
 * the break is under way; otherwise [nextStart] is when it begins.
 */
data class PillBreakSummary(
    val nextStart: LocalDate?,
    val dayOfPause: Int? = null,
    val pauseDays: Int
)

sealed interface DuoWidgetSnapshot {
    data object SetupRequired : DuoWidgetSnapshot
    data object NoCachedProjection : DuoWidgetSnapshot
    data object NothingShared : DuoWidgetSnapshot
    data object KeyMissing : DuoWidgetSnapshot
    data object InvalidPayload : DuoWidgetSnapshot

    data class Available(
        val cycleDay: Int?,
        val estimateStart: LocalDate?,
        val estimateEnd: LocalDate?,
        val refreshedAt: Instant,
        val freshness: WidgetFreshness,
        val estimateCentral: LocalDate? = null
    ) : DuoWidgetSnapshot

    data object ReadFailure : DuoWidgetSnapshot
}

enum class WidgetFreshness {
    CURRENT,
    AGING,
    STALE;

    companion object {
        fun of(refreshedAt: Instant, now: Instant = Instant.now()): WidgetFreshness {
            val age = Duration.between(refreshedAt, now)
            return when {
                age < Duration.ofHours(24) -> CURRENT
                age <= Duration.ofDays(7) -> AGING
                else -> STALE
            }
        }
    }
}
