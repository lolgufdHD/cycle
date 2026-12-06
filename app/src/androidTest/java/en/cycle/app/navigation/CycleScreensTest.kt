package en.cycle.app.navigation

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.isToggleable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.Density
import androidx.test.platform.app.InstrumentationRegistry
import en.cycle.app.CycleUiState
import en.cycle.app.R
import en.cycle.core.data.datastore.UserPreferences
import en.cycle.core.designsystem.theme.CycleTheme
import en.cycle.core.model.Cycle
import en.cycle.core.model.CycleEstimate
import en.cycle.core.model.CycleEstimateCalculator
import en.cycle.core.model.CycleEstimateResult
import en.cycle.core.model.DailyEntry
import en.cycle.core.model.DuoSharingPreferences
import en.cycle.core.model.UserRole
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import java.time.LocalDate

class CycleScreensTest {
    @get:Rule
    val composeRule = createComposeRule()

    /**
     * Expected text is read from the same resources the screen renders, so
     * these assertions hold whichever of the shipped languages the device is
     * set to. Hard-coded French only worked while French was the sole possible
     * resolution.
     */
    private fun string(id: Int, vararg args: Any): String =
        InstrumentationRegistry.getInstrumentation().targetContext.getString(id, *args)

    @Test
    fun emptyTodayExplainsAndOpensPeriodEntry() {
        var clicked = false
        val today = LocalDate.parse("2026-07-20")

        composeRule.setContent {
            CycleTheme(darkTheme = false) {
                TodayScreen(
                    state = CycleUiState(today = today),
                    onStartPeriod = { clicked = true },
                    onEditToday = {},
                    onBackfillCycle = {}
                )
            }
        }

        composeRule.onNodeWithText(string(R.string.cycle_no_history_title)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.action_start_period_short)).performClick()
        assertTrue(clicked)
    }

    @Test
    fun recordedCycleAndEstimateRemainExplicitlyDistinct() {
        val today = LocalDate.parse("2026-07-20")
        val cycles = listOf(
            Cycle("1", LocalDate.parse("2026-05-25"), LocalDate.parse("2026-06-21")),
            Cycle("2", LocalDate.parse("2026-06-22"), LocalDate.parse("2026-07-19")),
            Cycle("3", LocalDate.parse("2026-07-20"))
        )

        composeRule.setContent {
            CycleTheme(darkTheme = false) {
                TodayScreen(
                    state = CycleUiState(
                        today = today,
                        cycles = cycles,
                        currentCycle = cycles.last(),
                        estimateResult = CycleEstimateCalculator.evaluate(cycles)
                    ),
                    onStartPeriod = {},
                    onEditToday = {},
                    onBackfillCycle = {}
                )
            }
        }

        // The ring replaced the "recorded cycle day" card; the phase summary
        // still says what is recorded.
        composeRule.onAllNodesWithText(string(R.string.recorded_label)).assertCountEquals(1)
        // The ring names the next period, so Today has no separate estimate card.
        composeRule.onAllNodesWithText(string(R.string.estimate_title)).assertCountEquals(0)
        // The day count is rendered as a numeral inside the cycle ring, which
        // carries the full phrase as its accessible name.
        // (followed by the countdown headline and the likely phase).
        composeRule.onNodeWithContentDescription(string(R.string.cycle_day, 1), substring = true).assertIsDisplayed()
        // Clinical framing the product deliberately avoids: a literal, because
        // the point is that this word appears in no resource at all.
        composeRule.onNodeWithText("Menstruations").assertDoesNotExist()
    }

    @Test
    fun todayShowsAnEstimatedPhaseWithAdaptedSourcedTip() {
        val today = LocalDate.parse("2026-07-09")
        val cycle = Cycle("current", LocalDate.parse("2026-07-01"))
        val estimate = CycleEstimateResult.Available(
            CycleEstimate(
                earliestDate = LocalDate.parse("2026-07-28"),
                centralDate = LocalDate.parse("2026-07-30"),
                latestDate = LocalDate.parse("2026-08-01"),
                cycleCount = 4,
                variabilityDays = 3
            )
        )

        composeRule.setContent {
            CycleTheme(darkTheme = false) {
                TodayScreen(
                    state = CycleUiState(
                        today = today,
                        cycles = listOf(cycle),
                        currentCycle = cycle,
                        estimateResult = estimate
                    ),
                    onStartPeriod = {},
                    onEditToday = {},
                    onBackfillCycle = {}
                )
            }
        }

        composeRule.onNodeWithText(string(R.string.phase_follicular)).assertIsDisplayed()
        composeRule.onAllNodesWithText(string(R.string.estimated_label)).assertCountEquals(1)
        // Below the daily actions, so further down the scrolling page.
        composeRule.onNodeWithText(string(R.string.phase_tip_title)).performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.fact_view_source)).performScrollTo().assertIsDisplayed()
    }

    @Test
    fun todayKeepsEarlyCyclePhaseIndeterminateWithoutBleedingDetail() {
        val today = LocalDate.parse("2026-07-04")
        val cycle = Cycle("current", LocalDate.parse("2026-07-01"))

        composeRule.setContent {
            CycleTheme(darkTheme = false) {
                TodayScreen(
                    state = CycleUiState(
                        today = today,
                        cycles = listOf(cycle),
                        currentCycle = cycle
                    ),
                    onStartPeriod = {},
                    onEditToday = {},
                    onBackfillCycle = {}
                )
            }
        }

        composeRule.onNodeWithText(string(R.string.phase_indeterminate)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.phase_reason_early_cycle)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.phase_tip_title)).assertDoesNotExist()
    }

    @Test
    fun todayPrimaryActionRemainsVisibleAtLargeText() {
        val today = LocalDate.parse("2026-07-20")

        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, fontScale = 2f)
            ) {
                CycleTheme(darkTheme = false) {
                    TodayScreen(
                        state = CycleUiState(today = today),
                        onStartPeriod = {},
                        onEditToday = {},
                        onBackfillCycle = {}
                    )
                }
            }
        }

        composeRule.onNodeWithText(string(R.string.action_start_period_short)).assertIsDisplayed()
    }

    @Test
    fun partnerJournalWithoutShareOffersDuoInsteadOfOwnCalendar() {
        val today = LocalDate.parse("2026-07-20")
        var openedDuo = false

        composeRule.setContent {
            CycleTheme(darkTheme = false) {
                JournalScreen(
                    state = CycleUiState(
                        today = today,
                        preferences = UserPreferences(userRole = UserRole.PARTNER_VIEWER.name)
                    ),
                    onSelectDate = {},
                    onOpenDuo = { openedDuo = true }
                )
            }
        }

        composeRule.onNodeWithText(string(R.string.journal_partner_empty_title)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.journal_partner_empty_action)).performClick()
        assertTrue(openedDuo)
    }

    @Test
    fun calendarViewShowsMonthGridAndInspectsSelectedDay() {
        val today = LocalDate.parse("2026-08-13")
        var openedDate: LocalDate? = null

        composeRule.setContent {
            CycleTheme(darkTheme = false) {
                JournalScreen(
                    state = CycleUiState(
                        today = today,
                        entries = listOf(
                            DailyEntry(date = today, painLevel = 2)
                        )
                    ),
                    onSelectDate = { openedDate = it }
                )
            }
        }

        // The calendar opens scrolled to the current month; tapping today's
        // tile opens the day sheet, whose edit action opens the entry.
        composeRule.onNodeWithContentDescription(
            string(R.string.calendar_today_button),
            substring = true
        ).performClick()
        composeRule.onNodeWithText(string(R.string.action_edit_today)).performClick()
        assertEquals(today, openedDate)
    }


    @Test
    fun bottomNavigationPreservesAllDestinationSemanticsAtLargeText() {
        var selected = CycleDestination.TODAY

        composeRule.setContent {
            val density = LocalDensity.current
            CompositionLocalProvider(
                LocalDensity provides Density(density.density, fontScale = 2f)
            ) {
                CycleTheme(darkTheme = false) {
                    CycleBottomNavigationBar(
                        selectedDestination = selected,
                        onSelectDestination = { selected = it }
                    )
                }
            }
        }

        // All four destinations retain their full accessible labels for TalkBack
        composeRule.onNodeWithContentDescription(string(R.string.nav_today)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.nav_journal)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.nav_duo)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.nav_settings)).assertIsDisplayed()

        // Visible compact label for today at large font scale
        composeRule.onNodeWithText(string(R.string.nav_today_compact)).assertIsDisplayed()
        // Journal, Duo, and Settings visible labels are displayed
        composeRule.onNodeWithText(string(R.string.nav_journal)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.nav_duo)).assertIsDisplayed()
        composeRule.onNodeWithText(string(R.string.nav_settings)).assertIsDisplayed()
    }
    @Test
    fun bottomNavigationHidesTodayForDuoPartner() {
        composeRule.setContent {
            CycleTheme(darkTheme = false) {
                CycleBottomNavigationBar(
                    destinations = CycleDestination.visibleFor(isPartnerRole = true),
                    selectedDestination = CycleDestination.DUO,
                    onSelectDestination = {}
                )
            }
        }

        composeRule.onNodeWithContentDescription(string(R.string.nav_today)).assertDoesNotExist()
        composeRule.onNodeWithContentDescription(string(R.string.nav_journal)).assertIsDisplayed()
        composeRule.onNodeWithContentDescription(string(R.string.nav_duo)).assertIsDisplayed()
    }

    // DuoScreen now uses hiltViewModel() internally and requires a Hilt
    // integration test setup; the former local-state toggle test is removed.
}
