package fr.luteal.core.network

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/**
 * Client for the Duo live channel, `GET /v1/duo/events`, served as
 * Server-Sent Events.
 *
 * The endpoint is not part of the vendored contract yet: it is the app side
 * of a server change still to be made upstream (see docs/duo-realtime.md).
 * Until the server offers it, [listen] returns [Outcome.Unsupported] and the
 * caller keeps polling `/v1/duo/view`.
 *
 * Events carry no data the app relies on: any event means "the projection
 * changed, fetch the view again". The sealed payload itself always comes from
 * `/v1/duo/view`, so the stream never widens what the server can see.
 */
@Singleton
class DuoEventStream @Inject constructor(
    baseClient: OkHttpClient
) {
    sealed interface Outcome {
        /** The server does not offer the stream (404, 405, 501). */
        data object Unsupported : Outcome

        /** The stream was open and then ended or broke; reconnect later. */
        data class Closed(val error: Throwable?) : Outcome
    }

    // The server sends a keep-alive comment well inside this window; a
    // silent connection past it is treated as dead.
    private val client: OkHttpClient = baseClient.newBuilder()
        .readTimeout(STREAM_READ_TIMEOUT_SECONDS, TimeUnit.SECONDS)
        .build()

    /**
     * Opens the stream and calls [onOpen] once connected, then [onEvent] for
     * every event, until the connection ends or the coroutine is cancelled.
     */
    suspend fun listen(
        baseUrl: String,
        deviceToken: String,
        onOpen: suspend () -> Unit,
        onEvent: suspend (type: String) -> Unit
    ): Outcome = withContext(Dispatchers.IO) {
        val request = Request.Builder()
            .url("${baseUrl.trimEnd('/')}/v1/duo/events")
            .header("Authorization", "Bearer $deviceToken")
            .header("Accept", "text/event-stream")
            .get()
            .build()
        val call = client.newCall(request)
        // Cancelling the coroutine must also abort the blocking read.
        val cancelHandle = currentCoroutineContext()[kotlinx.coroutines.Job]
            ?.invokeOnCompletion { call.cancel() }
        try {
            call.execute().use { response ->
                if (response.code in UNSUPPORTED_STATUSES) return@withContext Outcome.Unsupported
                if (!response.isSuccessful) {
                    return@withContext Outcome.Closed(
                        FolicularApiException(response.code, "duo_events", "stream refused")
                    )
                }
                val contentType = response.header("Content-Type").orEmpty()
                if (!contentType.startsWith("text/event-stream")) {
                    return@withContext Outcome.Unsupported
                }
                onOpen()
                val source = response.body.source()
                var eventType = "message"
                var hasData = false
                while (true) {
                    currentCoroutineContext().ensureActive()
                    val line = source.readUtf8Line() ?: break
                    when {
                        line.isEmpty() -> {
                            if (hasData) onEvent(eventType)
                            eventType = "message"
                            hasData = false
                        }
                        line.startsWith(":") -> Unit // keep-alive comment
                        line.startsWith("event:") -> eventType = line.removePrefix("event:").trim()
                        line.startsWith("data:") -> hasData = true
                    }
                }
                Outcome.Closed(null)
            }
        } catch (e: IOException) {
            Outcome.Closed(e)
        } finally {
            cancelHandle?.dispose()
        }
    }

    private companion object {
        const val STREAM_READ_TIMEOUT_SECONDS = 90L
        val UNSUPPORTED_STATUSES = setOf(404, 405, 501)
    }
}
