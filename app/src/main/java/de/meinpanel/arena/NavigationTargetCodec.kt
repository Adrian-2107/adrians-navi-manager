package de.meinpanel.arena

import org.json.JSONObject

internal fun NavigationTarget.encode(): String = JSONObject()
    .put("latitude", latitude).put("longitude", longitude).put("placeId", placeId)
    .put("sharedLink", sharedLink).put("provenance", provenance).toString()

internal fun decodeNavigation(value: String?): NavigationTarget {
    if (value.isNullOrBlank()) return NavigationTarget()
    return runCatching {
        val json = JSONObject(value)
        fun text(key: String) = if (json.isNull(key)) null else json.optString(key).takeIf { it.isNotBlank() }
        val target = NavigationTarget(text("latitude")?.toDoubleOrNull(), text("longitude")?.toDoubleOrNull(),
            text("placeId"), text("sharedLink"), text("provenance") ?: "Textadresse")
        if (target.hasPoint) target else target.copy(latitude = null, longitude = null)
    }.getOrDefault(NavigationTarget())
}
