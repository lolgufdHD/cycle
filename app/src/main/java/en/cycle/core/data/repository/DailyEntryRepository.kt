package en.cycle.core.data.repository

import en.cycle.core.model.DailyEntry
import kotlinx.coroutines.flow.Flow
import java.time.LocalDate

interface DailyEntryRepository {
    fun observeEntries(): Flow<List<DailyEntry>>
    fun observeEntry(date: LocalDate): Flow<DailyEntry?>
    suspend fun getEntryOnce(date: LocalDate): DailyEntry?
    suspend fun save(entry: DailyEntry)
    suspend fun delete(date: LocalDate)
}
