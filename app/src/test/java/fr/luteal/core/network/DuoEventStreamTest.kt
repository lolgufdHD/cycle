package fr.luteal.core.network

import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

class DuoEventStreamTest {
    private lateinit var server: MockWebServer
    private val stream = DuoEventStream(OkHttpClient())

    @Before
    fun setUp() {
        server = MockWebServer()
        server.start()
    }

    @After
    fun tearDown() {
        server.shutdown()
    }

    @Test
    fun deliversEachEventAndIgnoresKeepAlives() = runTest {
        server.enqueue(
            MockResponse()
                .setHeader("Content-Type", "text/event-stream")
                .setBody(
                    ": keepalive\n\n" +
                        "event: projection\ndata: {}\n\n" +
                        ": keepalive\n\n" +
                        "event: projection\ndata: {}\n\n"
                )
        )
        var opened = 0
        val events = mutableListOf<String>()

        val outcome = stream.listen(
            baseUrl = server.url("/").toString(),
            deviceToken = "token-1",
            onOpen = { opened++ },
            onEvent = { events += it }
        )

        assertEquals(1, opened)
        assertEquals(listOf("projection", "projection"), events)
        assertEquals(DuoEventStream.Outcome.Closed(null), outcome)
        val request = server.takeRequest()
        assertEquals("/v1/duo/events", request.path)
        assertEquals("Bearer token-1", request.getHeader("Authorization"))
        assertEquals("text/event-stream", request.getHeader("Accept"))
    }

    @Test
    fun serverWithoutTheEndpointIsUnsupported() = runTest {
        server.enqueue(MockResponse().setResponseCode(404))

        val outcome = stream.listen(server.url("/").toString(), "t", onOpen = {}, onEvent = {})

        assertEquals(DuoEventStream.Outcome.Unsupported, outcome)
    }

    @Test
    fun nonStreamResponseIsUnsupported() = runTest {
        server.enqueue(
            MockResponse().setHeader("Content-Type", "application/json").setBody("{}")
        )

        val outcome = stream.listen(server.url("/").toString(), "t", onOpen = {}, onEvent = {})

        assertEquals(DuoEventStream.Outcome.Unsupported, outcome)
    }

    @Test
    fun serverErrorClosesWithAnError() = runTest {
        server.enqueue(MockResponse().setResponseCode(500))

        val outcome = stream.listen(server.url("/").toString(), "t", onOpen = {}, onEvent = {})

        assertTrue(outcome is DuoEventStream.Outcome.Closed && outcome.error != null)
    }
}
