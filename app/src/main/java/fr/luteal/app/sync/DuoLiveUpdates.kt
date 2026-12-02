package fr.luteal.app.sync

import android.content.Context
import androidx.work.Constraints
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import dagger.hilt.android.qualifiers.ApplicationContext
import fr.luteal.app.widget.WidgetUpdateCoordinator
import fr.luteal.app.widget.duo.DuoWidgetRefreshWorker
import fr.luteal.core.data.datastore.UserPreferencesDataStore
import fr.luteal.core.data.repository.DuoCycleProjectionCacheWriter
import fr.luteal.core.data.repository.DuoProjectionSynchronizer
import fr.luteal.core.data.repository.DuoRepository
import fr.luteal.core.model.SyncMode
import fr.luteal.core.network.DuoEventStream
import fr.luteal.core.network.FolicularApiException
import fr.luteal.core.network.contract.models.DuoRole
import fr.luteal.core.network.contract.models.DuoView
import fr.luteal.core.network.crypto.DuoProjectionDecoder
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import java.time.Duration
import java.time.Instant
import java.time.OffsetDateTime
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Keeps a Duo partner's view current while the app is in the foreground.
 *
 * It first tries the server's live channel ([DuoEventStream]): each event
 * fetches `/v1/duo/view` once. Where the server does not offer the channel
 * yet, or it drops, it polls the view every [POLL_INTERVAL] instead, and tries
 * the channel again later. A fetched view is applied exactly as the Duo tab
 * would (widget cache, shared journal, pill alerts) and announced on
 * [updates] so an open Duo screen redraws.
 *
 * The tracker never needs this: their device is the source and publishes on
 * every change. When the app is closed, a 15-minute periodic worker takes over
 * for partners, the shortest interval Android allows.
 */
@Singleton
class DuoLiveUpdates @Inject constructor(
    @ApplicationContext private val context: Context,
    private val duoRepository: DuoRepository,
    private val eventStream: DuoEventStream,
    private val cacheWriter: DuoCycleProjectionCacheWriter,
    private val projectionDecoder: DuoProjectionDecoder,
    private val projectionSynchronizer: DuoProjectionSynchronizer,
    private val userPreferences: UserPreferencesDataStore,
    private val widgetUpdates: WidgetUpdateCoordinator
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var job: Job? = null
    private val refreshLock = Mutex()

    private val _updates = MutableSharedFlow<DuoView>(extraBufferCapacity = 1)

    /** Every newly received partner view, already applied to local storage. */
    val updates: SharedFlow<DuoView> = _updates.asSharedFlow()

    // What the last applied view carried, so an unchanged poll does no work.
    private var lastPayloadUpdatedAt: OffsetDateTime? = null
    private var lastGrants: List<Any>? = null
    private var lastLinkId: String? = null

    // When to try the live channel again; pushed back when it is unsupported.
    private var nextStreamAttempt: Instant = Instant.EPOCH

    /** Called when the app comes to the foreground. */
    fun start() {
        if (job?.isActive == true) return
        job = scope.launch { run() }
    }

    /** Called when the app leaves the foreground. */
    fun stop() {
        job?.cancel()
        job = null
    }

    private suspend fun run() {
        while (scope.isActive) {
            when (fetchAndApply()) {
                Role.PARTNER -> Unit
                Role.TRACKER, Role.NONE -> {
                    // Nothing to receive; check again rarely in case a link
                    // is accepted while the app stays open.
                    delay(IDLE_INTERVAL.toMillis())
                    continue
                }
                Role.UNKNOWN -> {
                    delay(POLL_INTERVAL.toMillis())
                    continue
                }
            }

            if (Instant.now() >= nextStreamAttempt) {
                val endpoint = duoRepository.streamEndpoint()
                if (endpoint != null) {
                    val outcome = eventStream.listen(
                        baseUrl = endpoint.first,
                        deviceToken = endpoint.second,
                        // Catch up on anything published before the stream opened.
                        onOpen = { fetchAndApply() },
                        onEvent = { fetchAndApply() }
                    )
                    nextStreamAttempt = when (outcome) {
                        DuoEventStream.Outcome.Unsupported -> Instant.now().plus(STREAM_RETRY_UNSUPPORTED)
                        is DuoEventStream.Outcome.Closed -> Instant.now().plus(STREAM_RETRY_AFTER_DROP)
                    }
                }
            }
            delay(POLL_INTERVAL.toMillis())
        }
    }

    private enum class Role { PARTNER, TRACKER, NONE, UNKNOWN }

    /** Fetches the view once and applies it if it changed. */
    private suspend fun fetchAndApply(): Role = refreshLock.withLock {
        val prefs = userPreferences.userPreferencesFlow.first()
        if (prefs.syncMode != SyncMode.ONLINE_CLOUD.name || !duoRepository.hasAccount()) {
            return Role.NONE
        }
        val view = try {
            duoRepository.duoView()
        } catch (e: FolicularApiException) {
            if (e.status == 404) {
                cancelBackgroundRefresh()
                return Role.NONE
            }
            return Role.UNKNOWN
        } catch (e: Exception) {
            return Role.UNKNOWN
        }
        if (view.role == DuoRole.TRACKER) {
            cancelBackgroundRefresh()
            return Role.TRACKER
        }
        scheduleBackgroundRefresh()

        val linkId = view.linkId.toString()
        val changed = linkId != lastLinkId ||
            view.payloadUpdatedAt != lastPayloadUpdatedAt ||
            view.grants != lastGrants
        if (changed) {
            cacheWriter.save(view)
            projectionSynchronizer.onPartnerViewReceived(view, projectionDecoder.decode(view))
            runCatching { widgetUpdates.updateDuo() }
            lastLinkId = linkId
            lastPayloadUpdatedAt = view.payloadUpdatedAt
            lastGrants = view.grants
            _updates.tryEmit(view)
        }
        Role.PARTNER
    }

    private fun scheduleBackgroundRefresh() {
        val request = PeriodicWorkRequestBuilder<DuoWidgetRefreshWorker>(15, TimeUnit.MINUTES)
            .setConstraints(
                Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build()
            )
            .build()
        WorkManager.getInstance(context).enqueueUniquePeriodicWork(
            PARTNER_BACKGROUND_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            request
        )
    }

    private fun cancelBackgroundRefresh() {
        WorkManager.getInstance(context).cancelUniqueWork(PARTNER_BACKGROUND_WORK)
    }

    private companion object {
        val POLL_INTERVAL: Duration = Duration.ofSeconds(15)
        val IDLE_INTERVAL: Duration = Duration.ofMinutes(2)
        val STREAM_RETRY_AFTER_DROP: Duration = Duration.ofSeconds(5)
        val STREAM_RETRY_UNSUPPORTED: Duration = Duration.ofMinutes(10)
        const val PARTNER_BACKGROUND_WORK = "duo_partner_background_refresh"
    }
}
