package de.meinpanel.arena

internal object TargetInput {
    data class Result(val point: NavigationTarget? = null, val error: String? = null)
    private val decimal = "[+-]?[0-9]+(?:\\.[0-9]+)?"
    private val pair = Regex("^\\s*($decimal)\\s*,\\s*($decimal)\\s*$")
    fun parse(value: String): Result {
        val text = value.trim()
        if (text.contains(Regex("(?i)https?://"))) return Result(error = "Bitte Adresse oder Koordinaten einfügen; Maps-Links über Teilen importieren.")
        val match = pair.matchEntire(text)
        if (match != null) {
            val latitude = match.groupValues[1].toDoubleOrNull()
            val longitude = match.groupValues[2].toDoubleOrNull()
            if (latitude == null || longitude == null || !latitude.isFinite() || !longitude.isFinite() ||
                latitude !in -90.0..90.0 || longitude !in -180.0..180.0)
                return Result(error = "Ungültige Koordinaten: Breitengrad −90 bis 90, Längengrad −180 bis 180.")
            return Result(NavigationTarget(latitude, longitude, provenance = "Direkt eingegebene Koordinaten"))
        }
        val numeric = text.isNotEmpty() && text.any { it.isDigit() } &&
            text.all { it.isDigit() || it in "+-−.,; eENSWnsw°′'\"\t\n\r" }
        if ((numeric && (text.contains(',') || text.contains(';') || text.contains(' ') || text.contains('°') || text.contains('.') || text.startsWith('-') || text.startsWith('+'))) ||
            text.contains(Regex("(?i)\\b(?:NaN|Infinity)\\b")))
            return Result(error = "Koordinaten bitte als Breitengrad, Längengrad mit Dezimalpunkten eingeben.")
        return Result()
    }
}
