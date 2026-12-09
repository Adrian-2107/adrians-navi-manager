package de.meinpanel.arena

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import java.io.EOFException
import java.io.IOException
import java.net.HttpURLConnection
import java.net.SocketException
import java.net.SocketTimeoutException
import java.net.URI
import java.net.URL
import java.net.UnknownHostException

/** Bounded, cancellable transport only; MapsShareImport remains the URL/target authority. */
internal class MapsLinkResolver(
    private val isAllowed: (String) -> Boolean,
    private val isShort: (String) -> Boolean,
    private val open: (URL) -> HttpURLConnection = { it.openConnection() as HttpURLConnection },
    private val now: () -> Long = { System.nanoTime() / 1_000_000 },
) {
    internal class HttpFailure(val status: Int) : IOException("Maps HTTP failure")
    companion object {
        const val BUDGET_MS = 10_000L
        private val transientStatuses = setOf(408, 429, 500, 502, 503, 504)
        private val redirects = setOf(301, 302, 303, 307, 308)
    }

    suspend fun resolve(original: String, trace: (String) -> Unit = {}): String? {
        val deadline = now() + BUDGET_MS
        // A second request is conditional on an observed transient failure, never on success,
        // an ambiguous result, TLS/certificate rejection, cancellation or a permanent HTTP error.
        repeat(2) { request ->
            currentCoroutineContext().ensureActive()
            try {
                return follow(original, deadline, request + 1, trace)
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (failure: IOException) {
                currentCoroutineContext().ensureActive()
                val transient = when (failure) {
                    is HttpFailure -> failure.status in transientStatuses
                    is UnknownHostException, is SocketException, is SocketTimeoutException, is EOFException -> true
                    else -> false
                }
                trace("request=${request + 1} failure=${failure.javaClass.simpleName}" +
                    (if (failure is HttpFailure) " http=${failure.status}" else ""))
                if (request != 0 || !transient) throw failure
                if (deadline - now() <= 200) throw SocketTimeoutException("Maps resolution deadline")
                trace("retry=transient")
                delay(200) // Only after an actual transient failure; total deadline does not reset.
            }
        }
        error("Unreachable")
    }

    private suspend fun follow(
        original: String, deadline: Long, request: Int, trace: (String) -> Unit,
    ): String? {
        var current = original
        val visited = mutableSetOf<String>()
        repeat(5) { hop ->
            currentCoroutineContext().ensureActive()
            if (!isAllowed(current)) return null
            if (!isShort(current)) return current
            if (!visited.add(current)) return null
            val remaining = deadline - now()
            if (remaining <= 0) throw SocketTimeoutException("Maps resolution deadline")
            val source = URI(current)
            val safe = URI("https", null, source.host, -1, source.path, source.query, null).toURL()
            val next = runInterruptible(Dispatchers.IO) {
                val connection = open(safe)
                try {
                    connection.instanceFollowRedirects = false
                    connection.connectTimeout = minOf(remaining, 2500).toInt()
                    connection.readTimeout = minOf(remaining, 2500).toInt()
                    connection.useCaches = false
                    connection.allowUserInteraction = false
                    connection.requestMethod = "GET"
                    val status = connection.responseCode
                    trace("request=$request hop=${hop + 1} http=$status")
                    if (status >= 400) throw HttpFailure(status)
                    if (status !in redirects) return@runInterruptible null
                    val location = connection.getHeaderField("Location") ?: return@runInterruptible null
                    URL(safe, location).toString()
                } finally {
                    connection.disconnect()
                }
            } ?: return null
            currentCoroutineContext().ensureActive()
            if (URI(next).scheme != "https" || !isAllowed(next)) return null
            current = next
        }
        return current.takeIf { isAllowed(it) && !isShort(it) }
    }
}
