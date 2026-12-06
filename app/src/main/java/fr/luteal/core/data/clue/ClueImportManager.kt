package fr.luteal.core.data.clue

import androidx.room.withTransaction
import fr.luteal.core.data.datastore.UserPreferencesDataStore
import fr.luteal.core.data.local.LutealDatabase
import fr.luteal.core.data.repository.CycleRepository
import fr.luteal.core.data.repository.DailyEntryRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.InputStream
import javax.inject.Inject
import javax.inject.Singleton

data class ClueImportSummary(
    val daysSaved: Int,
    val cyclesAdded: Int,
    val pillSettingsApplied: Boolean,
    val pillDaysAdded: Int
)

/** Reads a Clue export, plans it against the current data, and applies the plan. */
@Singleton
class ClueImportManager @Inject constructor(
    private val database: LutealDatabase,
    private val dailyEntryRepository: DailyEntryRepository,
    private val cycleRepository: CycleRepository,
    private val userPreferencesDataStore: UserPreferencesDataStore
) {
    suspend fun read(input: InputStream, password: CharArray?): ClueExport =
        withContext(Dispatchers.IO) { ClueExportReader.read(input, password) }

    suspend fun plan(export: ClueExport, precedence: ImportPrecedence): ClueImportPlan =
        withContext(Dispatchers.IO) {
            ClueImportPlanner.plan(
                export = export,
                existingEntries = dailyEntryRepository.observeEntries().first(),
                existingCycles = cycleRepository.getCyclesOnce(),
                currentPill = userPreferencesDataStore.userPreferencesFlow.first().pillRegimenConfig,
                precedence = precedence
            )
        }

    suspend fun apply(plan: ClueImportPlan): ClueImportSummary = withContext(Dispatchers.IO) {
        var cyclesAdded = 0
        database.withTransaction {
            plan.entriesToSave.forEach { dailyEntryRepository.save(it) }
            val existingStarts = cycleRepository.getCyclesOnce().map { it.startDate }.toSet()
            plan.newCycleStarts.filterNot { it in existingStarts }.forEach {
                cycleRepository.addBackfilledCycle(it)
                cyclesAdded++
            }
        }

        val pill = plan.pill
        var pillDaysAdded = 0
        if (pill != null) {
            if (pill.appliesSettings) {
                pill.activeDays?.let { userPreferencesDataStore.setPillActiveDays(it) }
                pill.pauseDays?.let { userPreferencesDataStore.setPillPauseDays(it) }
                userPreferencesDataStore.setPillStartDate(pill.startDate?.toString())
                pill.reminderTime?.let { userPreferencesDataStore.setPillReminderTime(it) }
                userPreferencesDataStore.setPillRegimenEnabled(true)
            }
            val current = userPreferencesDataStore.userPreferencesFlow.first().pillTakenDates
            val merged = current + pill.takenDates.map { it.toString() }
            pillDaysAdded = merged.size - current.size
            if (pillDaysAdded > 0) userPreferencesDataStore.setPillTakenDates(merged)
        }

        ClueImportSummary(
            daysSaved = plan.entriesToSave.size,
            cyclesAdded = cyclesAdded,
            pillSettingsApplied = pill?.appliesSettings == true,
            pillDaysAdded = pillDaysAdded
        )
    }
}
