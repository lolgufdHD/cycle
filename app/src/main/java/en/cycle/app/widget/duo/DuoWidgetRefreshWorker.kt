package en.cycle.app.widget.duo

import android.content.Context
import androidx.hilt.work.HiltWorker
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import dagger.assisted.Assisted
import dagger.assisted.AssistedInject
import en.cycle.app.widget.WidgetUpdateCoordinator
import en.cycle.core.data.datastore.UserPreferencesDataStore
import en.cycle.core.data.repository.DuoCycleProjectionCacheWriter
import en.cycle.core.data.repository.DuoProjectionSynchronizer
import en.cycle.core.data.repository.DuoRepository
import en.cycle.core.data.repository.DuoWidgetCacheRepository
import en.cycle.core.model.SyncMode
import en.cycle.core.network.FolicularApiException
import en.cycle.core.network.crypto.DuoProjectionDecoder
import kotlinx.coroutines.flow.first

/** Refreshes the grant-filtered Duo cycle cache without blocking widget render. */
@HiltWorker
class DuoWidgetRefreshWorker @AssistedInject constructor(
    @Assisted appContext: Context,
    @Assisted params: WorkerParameters,
    private val duoRepository: DuoRepository,
    private val cacheWriter: DuoCycleProjectionCacheWriter,
    private val cacheRepository: DuoWidgetCacheRepository,
    private val projectionDecoder: DuoProjectionDecoder,
    private val projectionSynchronizer: DuoProjectionSynchronizer,
    private val userPreferences: UserPreferencesDataStore,
    private val updates: WidgetUpdateCoordinator
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = try {
        refresh()
    } finally {
        updates.finishDuoRefresh()
    }

    private suspend fun refresh(): Result {
        if (userPreferences.userPreferencesFlow.first().syncMode != SyncMode.ONLINE_CLOUD.name) {
            return Result.success()
        }
        if (!duoRepository.hasAccount()) {
            cacheRepository.clear()
            return Result.success()
        }

        return runCatching {
            val view = duoRepository.duoView()
            cacheWriter.save(view)
            projectionSynchronizer.onPartnerViewReceived(view, projectionDecoder.decode(view))
            Result.success()
        }.getOrElse { error ->
            // A confirmed 404 means there is no current relationship. Other
            // failures preserve the last readable projection for offline use.
            if (error is FolicularApiException && error.status == 404) {
                cacheRepository.clear()
                Result.success()
            } else if (error is FolicularApiException && error.status in 400..499) {
                Result.failure()
            } else {
                Result.retry()
            }
        }
    }
}
