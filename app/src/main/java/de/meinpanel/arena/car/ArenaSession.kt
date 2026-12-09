package de.meinpanel.arena.car

import android.content.Intent
import androidx.car.app.Screen
import androidx.car.app.Session

class ArenaSession : Session() {

    override fun onCreateScreen(intent: Intent): Screen {
        return ArenaScreen(carContext)
    }
}
