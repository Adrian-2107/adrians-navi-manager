package de.meinpanel.arena

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import de.meinpanel.arena.car.Destination

/** Foreground, explicitly requested handset test; never used by the CarAppService. */
internal fun testPhoneNavigation(context: Context, target: Destination) {
    val destination = target.navigation.coordinates ?: target.address.trim()
    if (destination.isBlank() || (!target.navigation.hasPoint && TargetInput.parse(destination).error != null)) {
        Toast.makeText(context, "Bitte zuerst ein gültiges Ziel speichern.", Toast.LENGTH_LONG).show()
        return
    }
    val uri = Uri.parse("https://www.google.com/maps/dir/").buildUpon()
        .appendQueryParameter("api", "1")
        .appendQueryParameter("destination", destination)
        .appendQueryParameter("travelmode", "driving")
        .appendQueryParameter("dir_action", "navigate").build()
    try { context.startActivity(Intent(Intent.ACTION_VIEW, uri)) }
    catch (_: Exception) {
        Toast.makeText(context, "Navigationstest konnte nicht geöffnet werden.", Toast.LENGTH_LONG).show()
    }
}
