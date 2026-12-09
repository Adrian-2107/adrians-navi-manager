package de.meinpanel.arena

import android.content.Intent
import android.net.Uri
import android.os.Bundle
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.net.URI
import java.util.UUID

internal data class SharedMapsText(val id: String, val text: String, val subject: String) {
    fun bundle() = Bundle().apply { putString("id", id); putString("text", text); putString("subject", subject) }
    companion object {
        fun restore(bundle: Bundle) = SharedMapsText(
            requireNotNull(bundle.getString("id")), bundle.getString("text").orEmpty(), bundle.getString("subject").orEmpty())
        fun from(intent: Intent): SharedMapsText? {
            if (intent.action != Intent.ACTION_SEND || intent.type != "text/plain") return null
            // Read only bounded plain strings; never forward extras, nested Intents, streams or URI grants.
            return runCatching {
                val text = intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString().orEmpty().take(16000)
                val subject = intent.getCharSequenceExtra(Intent.EXTRA_SUBJECT)?.toString().orEmpty().take(500)
                SharedMapsText(UUID.randomUUID().toString(), text, subject)
            }.getOrNull()
        }
    }
}

internal data class SharedPlace(
    val name: String = "",
    val address: String = "",
    val route: Boolean = false,
    val message: String = "",
    val navigation: NavigationTarget = NavigationTarget()
)

internal object MapsShareImport {
    private val urlPattern = Regex("""https?://[^\s<>"\u0000-\u001f]+""", RegexOption.IGNORE_CASE)
    private val coordinates = Regex("""^(-?\d{1,3}(?:\.\d+)?)\s*,\s*(-?\d{1,3}(?:\.\d+)?)$""")
    private val googleRoots = setOf("google.com", "google.de", "google.at", "google.ch", "google.co.uk",
        "google.fr", "google.it", "google.es", "google.nl", "google.be", "google.pl", "google.cz",
        "google.dk", "google.se", "google.no", "google.fi", "google.ie", "google.pt",
        "google.com.au", "google.co.nz", "google.co.in", "google.ca", "google.co.jp")
    private const val NEED_ADDRESS = "Das Ziel ist nicht eindeutig erkennbar. Bitte die Zieladresse ergänzen."
    private data class Link(val place: SharedPlace, val short: Boolean = false)
    private fun urls(text: String) = urlPattern.findAll(text).map { it.value.trimEnd('.', ',', ';', ')', ']') }.toList()

    fun needsResolution(input: SharedMapsText): Boolean =
        urls(input.text + "\n" + input.subject).any { classify(it)?.short == true }

    fun preview(input: SharedMapsText): SharedPlace = combine(input, emptyMap())

    /** Both first import and manual retry use this immutable input and identical pipeline. */
    suspend fun recognize(
        input: SharedMapsText,
        onPreview: (SharedPlace) -> Unit,
        trace: (String) -> Unit,
    ): SharedPlace {
        trace("phase=local")
        val preview = withContext(Dispatchers.Default) { preview(input) }
        onPreview(preview)
        val network = withContext(Dispatchers.Default) { needsResolution(input) }
        return if (network) {
            trace("phase=network")
            resolve(input, trace)
        } else preview
    }

    private suspend fun resolve(input: SharedMapsText, trace: (String) -> Unit): SharedPlace = withContext(Dispatchers.IO) {
        val links = urls(input.text + "\n" + input.subject).distinct()
        val shorts = links.filter { classify(it)?.short == true }
        // Multiple unresolved links are ambiguous: do not guess which place/route the sender intended.
        if (shorts.size != 1 || links.size != 1) return@withContext combine(input, emptyMap())
        val resolved = linkResolver.resolve(shorts.single(), trace) ?: return@withContext combine(input, emptyMap())
        combine(input, mapOf(shorts.single() to resolved))
    }

    private fun combine(input: SharedMapsText, replacements: Map<String, String>): SharedPlace {
        val direct = TargetInput.parse(input.text)
        if (direct.point != null) return SharedPlace(name = proposedName(input.subject),
            address = input.text.trim(), navigation = direct.point)
        if (direct.error != null && urls(input.text).isEmpty())
            return SharedPlace(address = input.text.trim())
        val links = urls(input.text + "\n" + input.subject).distinct()
        val parsed = links.mapNotNull { original ->
            val raw = replacements[original] ?: original
            classify(raw)?.place?.let { place ->
                val precise = PreciseMapsTarget.parse(raw).copy(sharedLink = original)
                place.copy(navigation = precise)
            }
        }
        val route = parsed.any { it.route } || routeText(input.text) != null ||
            Regex("""(?i)\b(route|wegbeschreibung|directions)\b|\s(?:→|->|nach|to)\s""")
                .containsMatchIn(urlPattern.replace(input.text, "") + "\n" + input.subject)
        val destinations = parsed.filter { it.address.isNotBlank() || it.navigation.hasPoint || it.navigation.placeId != null }.distinctBy { (it.navigation.coordinates ?: it.address.lowercase()) + "|" + it.navigation.placeId.orEmpty() }
        if (parsed.any { it.navigation.provenance == "Widersprüchliche Zielangaben" } || destinations.size > 1) return SharedPlace(name = proposedName(input.subject),
            navigation = NavigationTarget(sharedLink = links.singleOrNull(), provenance = "Widersprüchliche Zielangaben"),
            route = route, message = "Mehrere unterschiedliche Ziele erkannt. Bitte genau eine Zieladresse eintragen.")
        val fromText = plainPlace(input, route)
        val chosen = destinations.singleOrNull()
        if (chosen != null) return chosen.copy(
            name = proposedName(input.subject).ifBlank { chosen.name.ifBlank { fromText.name } },
            route = route || chosen.route,
            message = "Bitte Beschriftung und Ziel prüfen.")
        // When a URL explicitly describes a route with no endpoint, do not turn its place/search/origin
        // information into a destination. Only an explicitly labelled endpoint in text is usable.
        return fromText.copy(navigation = NavigationTarget(sharedLink = links.singleOrNull()), route = route, message = if (fromText.address.isBlank()) NEED_ADDRESS
            else "Bitte Beschriftung und Ziel prüfen.")
    }

    private fun classify(raw: String): Link? {
        val uri = runCatching { URI(raw) }.getOrNull() ?: return null
        val host = uri.host?.lowercase() ?: return null
        if (uri.scheme?.lowercase() !in setOf("https", "http") || uri.rawUserInfo != null ||
            (uri.scheme.equals("https", true) && uri.port !in setOf(-1, 443)) ||
            (uri.scheme.equals("http", true) && uri.port !in setOf(-1, 80))) return null
        val path = uri.rawPath.orEmpty()
        val short = (host == "maps.app.goo.gl" && Regex("""/[A-Za-z0-9_-]{3,150}/?""").matches(path)) ||
            (host == "goo.gl" && Regex("""/maps/[A-Za-z0-9_-]{3,150}/?""").matches(path))
        if (short) return Link(SharedPlace(), true)
        val root = host.removePrefix("www.").removePrefix("maps.")
        if (root !in googleRoots || (host != "maps.$root" && path != "/maps" && !path.startsWith("/maps/"))) return null
        val androidUri = Uri.parse(raw)
        fun param(name: String): String? = runCatching {
            androidUri.getQueryParameters(name).distinct().singleOrNull()?.trim()
        }.getOrNull()
        val keys = runCatching { androidUri.queryParameterNames }.getOrDefault(emptySet())
        if ("map_action" in keys) return Link(SharedPlace())
        val route = path.startsWith("/maps/dir") || keys.any { it in setOf("destination", "daddr", "saddr", "origin", "waypoints") }
        if (route) {
            val parameter = param("destination") ?: param("daddr")?.substringAfterLast(" to:")
            val endpoint = parameter?.let(::location) ?: if (keys.none { it in setOf("destination", "daddr") })
                pathEndpoint(path) else null
            return Link(SharedPlace(name = endpoint?.let(::shortName).orEmpty(),
                address = endpoint.orEmpty(), route = true))
        }
        val query = param("query") ?: param("q")
        if (query != null) {
            // Some old Maps queries contain explicit from:/to: routing syntax.
            if (query.contains(Regex("""(?i)\bto:"""))) {
                val endpoint = location(query.split(Regex("""(?i)\bto:""")).last())
                return Link(SharedPlace(endpoint?.let(::shortName).orEmpty(), endpoint.orEmpty(), true))
            }
            val target = location(query)
            return Link(SharedPlace(target?.let(::shortName).orEmpty(), target.orEmpty()))
        }
        // A named /place/ or /search/ path identifies a target. @-coordinates are merely the camera.
        val parts = path.split('/')
        val marker = parts.indexOfFirst { it == "place" || it == "search" }
        val target = if (marker >= 0) parts.getOrNull(marker + 1)?.let(::decodePath)?.let(::location) else null
        return Link(SharedPlace(target?.let(::shortName).orEmpty(), target.orEmpty()))
    }

    private fun pathEndpoint(path: String): String? {
        val parts = path.split('/')
        val start = parts.indexOf("dir")
        if (start < 0) return null
        var endpoints = parts.drop(start + 1).takeWhile {
            !it.startsWith("@") && !it.startsWith("data=") && !it.startsWith("am=")
        }
        // Preserve empty endpoint slots: /dir/Origin/ is NOT a destination;
        // /dir//Destination explicitly omits the origin and is valid.
        if (endpoints.size >= 3 && endpoints.last().isBlank()) endpoints = endpoints.dropLast(1)
        if (endpoints.size < 2 || endpoints.last().isBlank()) return null
        return location(decodePath(endpoints.last()))
    }

    private fun decodePath(value: String) = Uri.decode(value.replace("+", " "))

    private fun location(value: String): String? {
        val text = value.trim().removePrefix("loc:").trim()
        if (text.isBlank() || text.length > 500 || text.any { it.isISOControl() } ||
            text.contains(Regex("""(?i)https?://|^place_id:|^cid:|^@|^data=|^!|^/""")) ||
            text.contains('|') || text.contains(Regex("""(?i)\b(?:from|to|via):"""))) return null
        val match = coordinates.matchEntire(text)
        if (match != null) {
            val lat = match.groupValues[1].toDoubleOrNull() ?: return null
            val lon = match.groupValues[2].toDoubleOrNull() ?: return null
            return text.takeIf { lat in -90.0..90.0 && lon in -180.0..180.0 }
        }
        if (!text.any(Char::isLetter)) return null
        if (text.contains('@')) return null
        if (Regex("""(?i)^(mein standort|ihr standort|aktueller standort|your location|my location|current location)$""")
                .matches(text)) return null
        return text
    }

    private fun proposedName(value: String): String {
        val text = value.trim().take(160)
        if (text.isBlank() || urls(text).isNotEmpty() ||
            Regex("""(?i)google maps|route|wegbeschreibung|directions|geteilter standort|shared location|sieh dir|schau dir|check out|^von |^from """)
                .containsMatchIn(text) || text.contains('\n')) return ""
        return text
    }

    private fun shortName(value: String) = if (coordinates.matches(value)) "Geteiltes Ziel"
        else value.substringBefore(',').trim().take(100)

    private fun routeText(text: String): String? {
        val noLinks = urlPattern.replace(text, "")
        val lines = noLinks.lines().map(String::trim).filter(String::isNotBlank)
        val labelled = lines.mapNotNull { line ->
            Regex("""(?i)^(?:endziel|ziel|destination|nach|to)\s*:\s*(.+)$""")
                .matchEntire(line)?.groupValues?.get(1)?.let(::location)
        }.distinct()
        if (labelled.size == 1) return labelled.single()
        if (lines.size == 1) {
            val line = lines.single()
            val words = Regex("""(?i)^(?:route\s+(?:von\s+)?|von\s+|directions\s+from\s+|from\s+).+?\s+(?:nach|to)\s+(.+)$""")
                .matchEntire(line)?.groupValues?.get(1)
            if (words != null) return location(words.split(Regex("""(?i)\s+(?:nach|to)\s+""")).last())
            if (line.contains('→')) return location(line.substringAfterLast('→'))
        }
        return null
    }

    private fun plainPlace(input: SharedMapsText, route: Boolean): SharedPlace {
        routeText(input.text)?.let { return SharedPlace(shortName(it), it, true) }
        val text = urlPattern.replace(input.text, "").trim()
        val lines = text.lines().map(String::trim).filter(String::isNotBlank)
        val name = proposedName(input.subject).ifBlank { lines.firstOrNull()?.let(::proposedName).orEmpty() }
        if (route) return SharedPlace(name = name, route = true)
        // No prose, complete sharing message or unresolved URL is treated as an address.
        if (lines.size == 1 && name.isNotBlank() && lines.single().length <= 160) {
            val target = location(lines.single())
            if (target != null) return SharedPlace(name, target)
        }
        if (lines.size in 2..3 && name.isNotBlank()) {
            val address = lines.drop(1).joinToString(", ")
            val street = Regex("""(?i).*\p{L}.*\s\d+[a-z]?(?:\s|,|$).*""").matches(lines[1])
            if (street) location(address)?.let { return SharedPlace(name, it) }
        }
        return SharedPlace(name = name)
    }

    private val linkResolver = MapsLinkResolver(
        isAllowed = { classify(it) != null },
        isShort = { classify(it)?.short == true },
    )
}
