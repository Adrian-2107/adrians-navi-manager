package de.meinpanel.arena

import android.content.Context
import android.net.Uri
import de.meinpanel.arena.car.Destination
import de.meinpanel.arena.car.Destinations
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

data class TargetState(
    val loading: Boolean = true,
    val targets: List<Destination> = emptyList(),
    val error: String? = null
)

class TargetStore internal constructor(context: Context) {
    private val app = context.applicationContext
    private val preferences = app.getSharedPreferences("my_targets", Context.MODE_PRIVATE)
    private val mutex = Mutex()
    private val mutableState = MutableStateFlow(TargetState())
    val state = mutableState.asStateFlow()

    init {
        CoroutineScope(SupervisorJob() + Dispatchers.IO).launch {
            // Retire only the removed appearance feature's private preferences/derived images.
            // Target preferences, target_images, editor state and speech caches are untouched.
            runCatching {
                app.deleteSharedPreferences("panel_appearance")
                java.io.File(app.cacheDir, "panel_images_v1").deleteRecursively()
            }.onFailure { android.util.Log.w("ArenaPanel", "Legacy appearance cleanup failed") }
            mutex.withLock {
                try {
                    val saved = preferences.getString("targets_v1", null)
                    val existing = if (saved == null) Destinations.defaults else decode(saved)
                    // Remove only the two retired built-in sound tiles, never similarly named destinations.
                    val renamed = existing.filterNot {
                        it.id in setOf("builtin-speech-creativity", "builtin-speech-laziness") ||
                            it.speechKey in setOf("creativity", "laziness")
                    }
                    if (saved == null || renamed != existing) persist(renamed)
                    mutableState.value = TargetState(false, renamed)
                    val used = renamed.mapNotNull { it.image }.toSet()
                    val draftImages = app.getSharedPreferences("target_editor", Context.MODE_PRIVATE)
                        .getStringSet("draft_images", emptySet()).orEmpty()
                    java.io.File(app.filesDir, "target_images").listFiles()?.forEach { file ->
                        if (file.name !in used && file.name !in draftImages) file.delete()
                    }
                } catch (exception: Exception) {
                    mutableState.value = TargetState(false, error = "Ziele konnten nicht geladen werden. Vorhandene Daten bleiben erhalten.")
                }
            }
        }
    }

    suspend fun save(target: Destination, selectedImage: Uri?) = withContext(Dispatchers.IO) {
        mutex.withLock {
            checkReady()
            require(target.name.isNotBlank() && (target.speechText != null || target.address.isNotBlank() || target.navigation.hasPoint)) { "Beschriftung und Adresse sind Pflichtfelder." }
            var imported: String? = null
            try {
                imported = selectedImage?.let { TargetImages.import(app, it) }
                val updated = target.copy(name = target.name.trim(), address = target.address.trim(),
                    image = imported ?: target.image)
                val targets = mutableState.value.targets.toMutableList()
                val index = targets.indexOfFirst { it.id == target.id }
                if (index < 0) targets.add(updated) else targets[index] = updated
                val previous = mutableState.value.targets
                persist(targets)
                mutableState.value = TargetState(false, targets)
                removeUnused(previous, targets)
            } catch (exception: Exception) {
                imported?.let { TargetImages.delete(app, it) }
                throw exception
            }
        }
    }

    suspend fun delete(id: String) = change { targets -> targets.filterNot { it.id == id } }

    suspend fun setVisible(id: String, visible: Boolean) = change { targets ->
        targets.map { if (it.id == id) it.copy(visibleInAuto = visible) else it }
    }

    suspend fun move(id: String, offset: Int) = change { targets ->
        targets.toMutableList().apply {
            val index = indexOfFirst { it.id == id }
            val next = index + offset
            if (index >= 0 && next in indices) add(next, removeAt(index))
        }
    }

    suspend fun moveTo(id: String, position: Int) = change { targets ->
        require(position in targets.indices) { "Bitte eine Position von 1 bis ${targets.size} eingeben." }
        targets.toMutableList().apply {
            val current = indexOfFirst { it.id == id }
            require(current >= 0) { "Ziel nicht mehr vorhanden." }
            add(position, removeAt(current))
        }
    }

    private suspend fun change(transform: (List<Destination>) -> List<Destination>) = withContext(Dispatchers.IO) {
        mutex.withLock {
            checkReady()
            val targets = transform(mutableState.value.targets)
            val previous = mutableState.value.targets
            persist(targets)
            mutableState.value = TargetState(false, targets)
            removeUnused(previous, targets)
        }
    }

    private fun removeUnused(previous: List<Destination>, current: List<Destination>) {
        val used = current.mapNotNull { it.image }.toSet()
        previous.mapNotNull { it.image }.filterNot { it in used }.forEach { reference ->
            runCatching { TargetImages.delete(app, reference) }
        }
    }

    private fun checkReady() {
        check(!mutableState.value.loading && mutableState.value.error == null) { "Zielspeicher ist nicht verfügbar." }
    }

    private fun persist(targets: List<Destination>) {
        val array = JSONArray()
        targets.forEach { target ->
            array.put(JSONObject().put("id", target.id).put("name", target.name)
                .put("address", target.address).put("image", target.image ?: JSONObject.NULL)
                .put("navigation", target.navigation.encode()).put("visibleInAuto", target.visibleInAuto).put("speechKey", target.speechKey ?: JSONObject.NULL))
        }
        check(preferences.edit().putString("targets_v1", array.toString()).putBoolean("speech_tiles_v1", true).commit()) { "Speichern fehlgeschlagen." }
    }

    private fun decode(json: String): List<Destination> {
        val array = JSONArray(json)
        return List(array.length()) { index ->
            val item = array.getJSONObject(index)
            Destination(item.getString("id"), item.getString("name"), item.getString("address"),
                if (item.isNull("image")) null else item.getString("image"),
                item.optBoolean("visibleInAuto", true),
                if (item.isNull("speechKey")) null else item.getString("speechKey"),
                decodeNavigation(item.optString("navigation")))
        }.also { targets -> require(targets.map { it.id }.distinct().size == targets.size) }
    }

    companion object {
        @Volatile private var instance: TargetStore? = null
        fun get(context: Context): TargetStore = instance ?: synchronized(this) {
            instance ?: TargetStore(context).also { instance = it }
        }
        fun newId(): String = UUID.randomUUID().toString()
    }
}
