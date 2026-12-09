package de.meinpanel.arena.car

import de.meinpanel.arena.NavigationTarget

data class Destination(
    val id: String,
    val name: String,
    val address: String,
    val image: String? = null,
    val visibleInAuto: Boolean = true,
    val speechKey: String? = null,
    val navigation: NavigationTarget = NavigationTarget()
) {
    val speechText: String?
        get() = when (speechKey) {
            "creativity" -> "Beispieltext eins."
            "laziness" -> "Beispieltext zwei."
            else -> null
        }
}

// Public demo fixtures only: replace in the UI with your own destinations.
object Destinations {
    val defaults = listOf(
        Destination("demo-museum", "Beispiel: Museum", "Deutsches Museum, München, Deutschland"),
        Destination("demo-station", "Beispiel: Bahnhof", "Berlin Hauptbahnhof, Berlin, Deutschland"),
        Destination("demo-library", "Beispiel: Bibliothek", "Stadtbibliothek Stuttgart, Stuttgart, Deutschland"),
        Destination("demo-park", "Beispiel: Park", "Englischer Garten, München, Deutschland"),
        Destination("demo-townhall", "Beispiel: Rathaus", "Neues Rathaus, Hannover, Deutschland")
    )
}
