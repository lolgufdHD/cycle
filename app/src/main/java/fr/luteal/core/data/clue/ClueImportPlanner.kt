package fr.luteal.core.data.clue

import fr.luteal.core.model.BleedingIntensity
import fr.luteal.core.model.Cycle
import fr.luteal.core.model.DailyEntry
import fr.luteal.core.model.PeriodStartDetector
import fr.luteal.core.model.PillRegimenCalculator
import fr.luteal.core.model.PillRegimenConfig
import java.time.Instant
import java.time.LocalDate

/** Which side wins when a day has a value in both Luteal and the import. */
enum class ImportPrecedence {
    /** Luteal's values stay; the import only fills what is empty. */
    KEEP_EXISTING,
    /** The import's values replace Luteal's where the import has one. */
    PREFER_IMPORTED
}

/** Pill data found in the export. */
data class PillImport(
    val activeDays: Int?,
    val pauseDays: Int?,
    val startDate: LocalDate?,
    val reminderTime: String?,
    val takenDates: Set<LocalDate>,
    /** Whether the pack settings will be written (see [ClueImportPlanner]). */
    val appliesSettings: Boolean,
    /** Taken days not yet marked in Luteal. */
    val newTakenDays: Int
)

/** What an import would change, shown before anything is written. */
data class ClueImportPlan(
    val precedence: ImportPrecedence,
    val firstDate: LocalDate?,
    val lastDate: LocalDate?,
    val entriesToSave: List<DailyEntry>,
    val newDays: Int,
    val changedDays: Int,
    val periodDays: Int,
    val spottingDays: Int,
    val symptomDays: Int,
    val newCycleStarts: List<LocalDate>,
    val pill: PillImport?,
    /** "type: option" -> days, for values Luteal has no field for. */
    val notImported: Map<String, Int>
) {
    val hasChanges: Boolean
        get() = entriesToSave.isNotEmpty() || newCycleStarts.isNotEmpty() ||
            pill?.appliesSettings == true || (pill?.newTakenDays ?: 0) > 0
}

/**
 * Turns a [ClueExport] into the entries, cycle starts and pill settings Luteal
 * would store. Pure: reads nothing and writes nothing.
 */
object ClueImportPlanner {

    private val PERIOD = mapOf(
        "light" to BleedingIntensity.LIGHT,
        "medium" to BleedingIntensity.MEDIUM,
        "heavy" to BleedingIntensity.HEAVY,
        "spotting" to BleedingIntensity.SPOTTING
    )

    /** Clue type -> Clue option -> Luteal symptom id. */
    private val SYMPTOMS: Map<String, Map<String, String>> = mapOf(
        "pain" to mapOf(
            "period_cramps" to "cramps",
            "cramps" to "cramps",
            "headache" to "headache",
            "migraine" to "headache",
            "breast_tenderness" to "breast_tenderness",
            "tender_breasts" to "breast_tenderness",
            "lower_back_pain" to "backache",
            "lower_back" to "backache",
            "backache" to "backache"
        ),
        "ailments" to mapOf("uti" to "uti"),
        "digestion" to mapOf(
            "bloated" to "bloating",
            "bloating" to "bloating",
            "nauseated" to "nausea",
            "nausea" to "nausea"
        ),
        "skin" to mapOf("acne" to "acne"),
        "energy" to mapOf("exhausted" to "fatigue")
    )

    /** Options that mean "nothing to record" and are dropped silently. */
    private val NOTHING_TO_RECORD = setOf("pain" to "pain_free")

    private val PILL_TAKEN = setOf("taken", "double_dose", "late", "taken_late")
    private val PILL_NOT_TAKEN = setOf("missed")

    private const val PILL_TYPE = "birth_control_pill"

    private data class ClueDay(
        var bleeding: BleedingIntensity? = null,
        val symptoms: MutableSet<String> = mutableSetOf()
    )

    fun plan(
        export: ClueExport,
        existingEntries: List<DailyEntry>,
        existingCycles: List<Cycle>,
        currentPill: PillRegimenConfig,
        precedence: ImportPrecedence,
        now: Instant = Instant.now()
    ): ClueImportPlan {
        val days = sortedMapOf<LocalDate, ClueDay>()
        val notImported = sortedMapOf<String, Int>()
        val takenDates = mutableSetOf<LocalDate>()

        fun skip(type: String, option: String?) {
            val key = if (option != null) "$type: $option" else type
            notImported[key] = (notImported[key] ?: 0) + 1
        }

        for (m in export.measurements) {
            when (m.type) {
                "period" -> m.options.forEach { option ->
                    val intensity = PERIOD[option]
                    if (intensity == null) {
                        skip(m.type, option)
                    } else {
                        val day = days.getOrPut(m.date) { ClueDay() }
                        day.bleeding = strongest(day.bleeding, intensity)
                    }
                }
                // Clue records the colour of spotting; Luteal only that it happened.
                "spotting" -> {
                    val day = days.getOrPut(m.date) { ClueDay() }
                    day.bleeding = strongest(day.bleeding, BleedingIntensity.SPOTTING)
                }
                PILL_TYPE -> m.options.forEach { option ->
                    when (option) {
                        in PILL_TAKEN -> takenDates += m.date
                        in PILL_NOT_TAKEN -> Unit
                        else -> skip(m.type, option)
                    }
                }
                else -> {
                    val table = SYMPTOMS[m.type]
                    m.options.forEach { option ->
                        val symptom = table?.get(option)
                        when {
                            symptom != null -> days.getOrPut(m.date) { ClueDay() }.symptoms += symptom
                            (m.type to option) in NOTHING_TO_RECORD -> Unit
                            else -> skip(m.type, option)
                        }
                    }
                    if (m.options.isEmpty()) skip(m.type, null)
                }
            }
        }

        val existingByDate = existingEntries.associateBy(DailyEntry::date)
        val entriesToSave = mutableListOf<DailyEntry>()
        var newDays = 0
        var changedDays = 0
        for ((date, clue) in days) {
            if (clue.bleeding == null && clue.symptoms.isEmpty()) continue
            val existing = existingByDate[date]
            if (existing == null) {
                entriesToSave += DailyEntry(
                    date = date,
                    bleedingIntensity = clue.bleeding,
                    symptomIds = clue.symptoms.toSet(),
                    updatedAt = now
                )
                newDays++
                continue
            }
            val bleeding = when (precedence) {
                ImportPrecedence.KEEP_EXISTING -> existing.bleedingIntensity ?: clue.bleeding
                ImportPrecedence.PREFER_IMPORTED -> clue.bleeding ?: existing.bleedingIntensity
            }
            // Clue never says "no symptom", so symptoms only ever add up.
            val symptoms = existing.symptomIds + clue.symptoms
            if (bleeding != existing.bleedingIntensity || symptoms != existing.symptomIds) {
                entriesToSave += existing.copy(bleedingIntensity = bleeding, symptomIds = symptoms, updatedAt = now)
                changedDays++
            }
        }

        val mergedEntries = (existingByDate + entriesToSave.associateBy(DailyEntry::date)).values.toList()
        val newCycleStarts = PeriodStartDetector.missingStarts(existingCycles, mergedEntries)

        val pill = pillImport(export, takenDates, currentPill, precedence)

        val savedDays = entriesToSave.associateBy(DailyEntry::date)
        val importedDates = days.filterValues { it.bleeding != null || it.symptoms.isNotEmpty() }.keys + takenDates
        return ClueImportPlan(
            precedence = precedence,
            firstDate = importedDates.minOrNull(),
            lastDate = importedDates.maxOrNull(),
            entriesToSave = entriesToSave,
            newDays = newDays,
            changedDays = changedDays,
            periodDays = savedDays.values.count { it.bleedingIntensity?.isPeriodFlow() == true },
            spottingDays = savedDays.values.count { it.bleedingIntensity == BleedingIntensity.SPOTTING },
            symptomDays = savedDays.values.count { it.symptomIds.isNotEmpty() },
            newCycleStarts = newCycleStarts,
            pill = pill,
            notImported = notImported
        )
    }

    /**
     * Pack settings are written when Luteal has no pill regimen yet, or when
     * the import is preferred. Taken days are always added, never removed.
     */
    private fun pillImport(
        export: ClueExport,
        takenDates: Set<LocalDate>,
        currentPill: PillRegimenConfig,
        precedence: ImportPrecedence
    ): PillImport? {
        val control = export.birthControl?.takeIf { it.type.contains("pill") }
        val schedule = control?.schedule?.let { parseSchedule(it) }
        if (schedule == null && takenDates.isEmpty()) return null

        val hasRegimen = currentPill.isEnabled && currentPill.startDate != null
        val appliesSettings = schedule != null && control.startDate != null &&
            (precedence == ImportPrecedence.PREFER_IMPORTED || !hasRegimen)
        return PillImport(
            activeDays = schedule?.first,
            pauseDays = schedule?.second,
            startDate = control?.startDate,
            reminderTime = export.pillReminderTime,
            takenDates = takenDates,
            appliesSettings = appliesSettings,
            newTakenDays = takenDates.count { it !in currentPill.takenDates }
        )
    }

    /** "21d_7d" -> 21 to 7, "28d" -> 28 to 0. Null when outside Luteal's limits. */
    internal fun parseSchedule(schedule: String): Pair<Int, Int>? {
        val match = Regex("""^(\d+)d(?:_(\d+)d)?$""").find(schedule.trim()) ?: return null
        val active = match.groupValues[1].toIntOrNull() ?: return null
        val pause = match.groupValues[2].takeIf { it.isNotEmpty() }?.toIntOrNull() ?: 0
        if (active !in PillRegimenCalculator.MIN_ACTIVE_DAYS..PillRegimenCalculator.MAX_ACTIVE_DAYS) return null
        if (pause !in PillRegimenCalculator.MIN_PAUSE_DAYS..PillRegimenCalculator.MAX_PAUSE_DAYS) return null
        return active to pause
    }

    private fun strongest(a: BleedingIntensity?, b: BleedingIntensity): BleedingIntensity =
        if (a == null || b.ordinal > a.ordinal) b else a
}
