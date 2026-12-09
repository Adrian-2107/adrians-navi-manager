package de.meinpanel.arena

import java.net.URI
import java.net.URLDecoder

data class NavigationTarget(
    val latitude: Double? = null,
    val longitude: Double? = null,
    val placeId: String? = null,
    val sharedLink: String? = null,
    val provenance: String = "Textadresse",
) {
    val hasPoint get() = latitude != null && longitude != null &&
        latitude.isFinite() && longitude.isFinite() && latitude in -90.0..90.0 && longitude in -180.0..180.0
    val coordinates get() = if (hasPoint) listOf(latitude!!, longitude!!).joinToString(",") {
        java.math.BigDecimal.valueOf(it).stripTrailingZeros().toPlainString()
    } else null
}

internal object PreciseMapsTarget {
    fun pair(value: String?): Pair<Double, Double>? {
        val parts = value?.trim()?.split(',') ?: return null
        if (parts.size != 2) return null
        val lat = parts[0].trim().toDoubleOrNull() ?: return null
        val lon = parts[1].trim().toDoubleOrNull() ?: return null
        return (lat to lon).takeIf { lat.isFinite() && lon.isFinite() && lat in -90.0..90.0 && lon in -180.0..180.0 }
    }
    /** Called only after the existing Google host/path allowlist has accepted the URL. */
    fun parse(raw: String): NavigationTarget {
        val uri = URI(raw)
        val params = uri.rawQuery.orEmpty().split('&').filter { it.contains('=') }
            .groupBy({ URLDecoder.decode(it.substringBefore('='), "UTF-8") },
                { URLDecoder.decode(it.substringAfter('='), "UTF-8") })
        if (params.containsKey("map_action")) return NavigationTarget(provenance = "Kartenausschnitt; kein Zielpunkt")
        val route = uri.path.startsWith("/maps/dir") || params.keys.any { it in setOf("destination","daddr","origin","saddr","waypoints") }
        val keys = if (route) listOf("destination", "daddr") else listOf("query", "q")
        val values = keys.flatMap { params[it].orEmpty() }.distinct()
        val points = values.mapNotNull(::pair).distinct()
        val ids = params[if (route) "destination_place_id" else "query_place_id"].orEmpty().distinct()
        val id = ids.singleOrNull()?.takeIf { it.matches(Regex("[A-Za-z0-9_-]{10,500}")) }
        if (values.size > 1 || ids.size > 1) return NavigationTarget(provenance = "Widersprüchliche Zielangaben")
        val explicit = points.singleOrNull()
        if (explicit != null) return NavigationTarget(explicit.first, explicit.second, id, provenance = "Maps-Zielparameter")
        // Narrow, undocumented place-only grammar: exactly one marker, no route or parameter target.
        if (!route && values.isEmpty() && uri.path.startsWith("/maps/place/")) {
            val data = uri.path.substringAfter("/data=", "")
            val marker = Regex("!8m2!3d(-?[0-9]+(?:\\.[0-9]+)?)!4d(-?[0-9]+(?:\\.[0-9]+)?)(?=!|$)")
                .findAll(data).toList()
            if (data.startsWith("!4m6!3m5!1s") && Regex("!1s").findAll(data).count() == 1 && marker.size == 1 && Regex("!3d").findAll(data).count() == 1 && Regex("!4d").findAll(data).count() == 1) {
                val point = pair(marker.single().groupValues[1] + "," + marker.single().groupValues[2])
                if (point != null) return NavigationTarget(point.first, point.second, id, provenance = "Maps-place-Marker (undokumentiertes Format)")
            }
        }
        return NavigationTarget(placeId = id, provenance = if (id != null) "Maps Place ID; Navigation weiterhin Textsuche" else "Textziel; kein eindeutiger Punkt")
    }
}
