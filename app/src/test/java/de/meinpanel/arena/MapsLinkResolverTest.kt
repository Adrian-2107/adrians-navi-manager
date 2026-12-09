package de.meinpanel.arena

import kotlinx.coroutines.*
import org.junit.Assert.*
import org.junit.Test
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketTimeoutException
import java.net.URL
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import javax.net.ssl.SSLHandshakeException

class MapsLinkResolverTest {
    private val short = "https://maps.app.goo.gl/Example123"
    private val target = "https://www.google.com/maps/search/?api=1&query=Test"
    private fun allowed(url: String) = url == short || url == target
    private class Response(
        url: URL, private val code: () -> Int, private val location: String? = null,
        private val closed: () -> Unit = {},
    ) : HttpURLConnection(url) {
        override fun getResponseCode() = code()
        override fun getHeaderField(name: String) = if (name == "Location") location else null
        override fun disconnect() = closed()
        override fun usingProxy() = false
        override fun connect() = Unit
    }

    @Test fun firstRequestUsesExactSnapshotAndDoesNotFetchFinalPage() = runBlocking {
        val requests = mutableListOf<String>()
        var closed = 0
        val resolver = MapsLinkResolver(::allowed, { it == short }, open = {
            requests.add(it.toString())
            Response(it, { 302 }, target, { closed++ })
        })
        assertEquals(target, resolver.resolve(short))
        assertEquals(listOf(short), requests)
        assertEquals(1, closed)
    }

    @Test fun actualTransientHttpFailureRetriesSameInputOnce() = runBlocking {
        val requests = mutableListOf<String>()
        val trace = mutableListOf<String>()
        val resolver = MapsLinkResolver(::allowed, { it == short }, open = {
            requests.add(it.toString())
            Response(it, { if (requests.size == 1) 503 else 302 }, target)
        })
        assertEquals(target, resolver.resolve(short, trace::add))
        assertEquals(listOf(short, short), requests)
        assertTrue(trace.any { it.contains("http=503") })
        assertTrue(trace.any { it == "retry=transient" })
        assertFalse(trace.any { it.contains(short) || it.contains(target) })
    }

    @Test fun permanentErrorEndsAndExplicitRetryCanSucceed() = runBlocking {
        var requests = 0
        val resolver = MapsLinkResolver(::allowed, { it == short }, open = {
            requests++
            Response(it, { if (requests == 1) 404 else 302 }, target)
        })
        try {
            resolver.resolve(short)
            fail("Expected HTTP failure")
        } catch (failure: MapsLinkResolver.HttpFailure) { assertEquals(404, failure.status) }
        assertEquals(1, requests)
        assertEquals(target, resolver.resolve(short))
        assertEquals(2, requests)
    }

    @Test fun repeatedTransientErrorStopsAfterTwoRequests() = runBlocking {
        var requests = 0
        val resolver = MapsLinkResolver(::allowed, { it == short }, open = {
            requests++
            Response(it, { 503 })
        })
        try { resolver.resolve(short); fail("Expected failure") }
        catch (failure: MapsLinkResolver.HttpFailure) { assertEquals(503, failure.status) }
        assertEquals(2, requests)
    }

    @Test fun tlsFailureIsNotRetried() = runBlocking {
        var requests = 0
        val resolver = MapsLinkResolver(::allowed, { it == short }, open = {
            requests++
            Response(it, { throw SSLHandshakeException("test") })
        })
        try { resolver.resolve(short); fail("Expected TLS failure") }
        catch (_: SSLHandshakeException) { }
        assertEquals(1, requests)
    }

    @Test fun timeoutRemainsTimeoutAndHasAtMostOneRetry() = runBlocking {
        var requests = 0
        val resolver = MapsLinkResolver(::allowed, { it == short }, open = {
            requests++
            Response(it, { throw SocketTimeoutException("test") })
        })
        try { resolver.resolve(short); fail("Expected timeout") }
        catch (_: SocketTimeoutException) { }
        assertEquals(2, requests)
    }

    @Test fun retryDoesNotResetOverallNetworkDeadline() = runBlocking {
        var clock = 0L
        var requests = 0
        val resolver = MapsLinkResolver(::allowed, { it == short }, open = {
            requests++
            Response(it, { clock = MapsLinkResolver.BUDGET_MS; 503 })
        }, now = { clock })
        try { resolver.resolve(short); fail("Expected deadline") }
        catch (_: SocketTimeoutException) { }
        assertEquals(1, requests)
    }

    @Test fun unexpectedRedirectIsNeverFetchedOrRetried() = runBlocking {
        var requests = 0
        val resolver = MapsLinkResolver(::allowed, { it == short }, open = {
            requests++
            Response(it, { 302 }, "https://example.org/private")
        })
        assertNull(resolver.resolve(short))
        assertEquals(1, requests)
    }

    @Test fun ambiguousResponseIsNotRetried() = runBlocking {
        var requests = 0
        val resolver = MapsLinkResolver(::allowed, { it == short }, open = {
            requests++
            Response(it, { 200 })
        })
        assertNull(resolver.resolve(short))
        assertEquals(1, requests)
    }

    @Test fun cancellationInterruptsOldIoWithoutRetryOrLateResult() = runBlocking {
        val entered = CountDownLatch(1)
        val closed = CountDownLatch(1)
        var requests = 0
        var oldCompleted = false
        val old = MapsLinkResolver(::allowed, { it == short }, open = {
            requests++
            Response(it, {
                entered.countDown()
                try { CountDownLatch(1).await(5, TimeUnit.SECONDS) }
                catch (_: InterruptedException) { throw IOException("interrupted test I/O") }
                302
            }, target, { closed.countDown() })
        })
        val job = launch(Dispatchers.Default) { old.resolve(short); oldCompleted = true }
        assertTrue(entered.await(2, TimeUnit.SECONDS))
        job.cancelAndJoin()
        assertTrue(job.isCancelled)
        assertTrue(closed.await(1, TimeUnit.SECONDS))
        assertFalse(oldCompleted)
        assertEquals(1, requests)
        val next = MapsLinkResolver(::allowed, { it == short }, open = { Response(it, { 302 }, target) })
        assertEquals(target, next.resolve(short))
        assertFalse(oldCompleted)
    }
}
