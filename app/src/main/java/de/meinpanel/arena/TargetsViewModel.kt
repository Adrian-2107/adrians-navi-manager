package de.meinpanel.arena

import android.app.Application
import android.net.Uri
import android.os.Bundle
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import de.meinpanel.arena.car.Destination
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout

enum class ShareImportStatus { NONE, LOADING, SUCCESS, LOAD_ERROR, TIMEOUT, AMBIGUOUS }

class TargetsViewModel(application: Application, private val saved: SavedStateHandle) : AndroidViewModel(application) {
    val store = TargetStore.get(application)
    var draft by mutableStateOf(saved.get<Bundle>("editor")?.let(::restoreTarget))
        private set
    var busy by mutableStateOf(false)
        private set
    var error by mutableStateOf<String?>(null)
    var deleteTarget by mutableStateOf<Destination?>(null)
    var shareStatus by mutableStateOf(runCatching {
        ShareImportStatus.valueOf(saved.get<String>("shareStatus") ?: "NONE")
    }.getOrDefault(ShareImportStatus.NONE))
        private set
    val shareMessage: String get() = when (shareStatus) {
        ShareImportStatus.NONE -> ""
        ShareImportStatus.LOADING -> "Ziel aus Google Maps wird geladen …"
        ShareImportStatus.SUCCESS -> "Ziel übernommen. Bitte prüfen."
        ShareImportStatus.LOAD_ERROR -> "Der Maps-Link konnte nicht geladen werden. Bitte erneut versuchen oder die Adresse selbst eingeben."
        ShareImportStatus.TIMEOUT -> "Das Laden dauert zu lange. Bitte erneut versuchen oder die Adresse selbst eingeben."
        ShareImportStatus.AMBIGUOUS -> "Ziel nicht eindeutig erkannt. Bitte Adresse oder Koordinaten einfügen."
    }
    var shareRoute by mutableStateOf(saved.get<Boolean>("shareRoute") ?: false)
        private set
    private var shareAttempt = 0L
    var pendingShareCount by mutableStateOf(0)
        private set
    val adding: Boolean get() = draft?.id.isNullOrBlank() || saved.get<Boolean>("adding") == true
    var sharedSource by mutableStateOf(saved.get<String>("sharedSource").orEmpty())
        private set
    private val importedImages = saved.get<ArrayList<String>>("importedImages").orEmpty().toMutableSet()
    private val pending = saved.get<ArrayList<Bundle>>("pendingShares").orEmpty()
        .mapNotNull { runCatching { SharedMapsText.restore(it) }.getOrNull() }.toMutableList()
    private var activeShare = saved.get<Bundle>("activeShare")?.let {
        runCatching { SharedMapsText.restore(it) }.getOrNull()
    }
    private var nameEdited = saved.get<Boolean>("nameEdited") ?: false
    private var addressEdited = saved.get<Boolean>("addressEdited") ?: false
    private var shareJob: Job? = null

    init {
        pendingShareCount = pending.size
        if (draft != null && activeShare != null && shareStatus in setOf(ShareImportStatus.NONE, ShareImportStatus.LOADING))
            recognize(requireNotNull(activeShare))
    }

    fun edit(target: Destination?) {
        if (busy || draft != null) return
        resetRecognition()
        error = null
        // Only a successful, explicit save creates a persisted tile ID.
        draft = target ?: Destination("", "", "")
        saved["adding"] = target == null
        persist()
    }

    val targetInput: String get() = draft?.let {
        if (!addressEdited) it.navigation.coordinates ?: it.address else it.address
    }.orEmpty()
    val targetInputError: String? get() = TargetInput.parse(targetInput).error

    fun update(name: String? = null, address: String? = null) {
        if (name != null) nameEdited = true
        if (address != null) addressEdited = true
        draft = draft?.let {
            it.copy(name = name ?: it.name, address = address ?: it.address,
                navigation = if (address == null) it.navigation else
                    TargetInput.parse(address).point ?: NavigationTarget(sharedLink = it.navigation.sharedLink))
        }
        persist()
    }

    fun removeImage() { draft = draft?.copy(image = null); persist() }

    fun pickImage(uri: Uri) {
        val editor = draft ?: return
        action {
            val reference = withContext(Dispatchers.IO) {
                try { TargetImages.import(getApplication(), uri) }
                catch (exception: java.io.IOException) {
                    throw IllegalArgumentException("Bild konnte nicht gelesen werden. Bitte ein anderes PNG-, JPEG- oder WebP-Bild auswählen. Das bisherige Bild bleibt erhalten.", exception)
                }
            }
            importedImages.add(reference)
            if (draft != null && draft?.id == editor.id) draft = draft?.copy(image = reference)
            persist()
        }
    }

    internal fun acceptShare(input: SharedMapsText) {
        // Duplicate delivery/recreation must not enqueue the current share twice.
        if (activeShare?.let { it.text == input.text && it.subject == input.subject } == true ||
            pending.any { it.text == input.text && it.subject == input.subject }) return
        if (draft != null || busy || deleteTarget != null) {
            if (pending.size >= 8) {
                error = "Es warten bereits acht geteilte Ziele. Bitte zuerst Entwürfe abschließen und dieses Ziel erneut teilen."
                return
            }
            pending.add(input)
            pendingShareCount = pending.size
            persist()
        } else openShare(input)
    }

    private fun openShare(input: SharedMapsText) {
        resetRecognition()
        activeShare = input
        draft = Destination("", "", "")
        saved["adding"] = true
        sharedSource = (input.subject + "\n" + input.text).trim()
        error = null
        recognize(input)
    }

    fun retryShare() {
        if (busy || shareStatus !in setOf(ShareImportStatus.LOAD_ERROR, ShareImportStatus.TIMEOUT)) return
        activeShare?.let { recognize(it) }
    }

    private fun recognize(input: SharedMapsText) {
        if (shareJob?.isActive == true || draft == null) return
        val attempt = ++shareAttempt
        val started = android.os.SystemClock.elapsedRealtime()
        fun trace(step: String) {
            if (getApplication<Application>().applicationInfo.flags and
                android.content.pm.ApplicationInfo.FLAG_DEBUGGABLE != 0) {
                // No URL, address, exception message or stacktrace: only an opaque share ID.
                android.util.Log.d("ArenaPanelShare",
                    "share=${input.id.take(8)} attempt=$attempt ms=${android.os.SystemClock.elapsedRealtime() - started} $step")
            }
        }
        trace("start textChars=${input.text.length} subjectChars=${input.subject.length}")
        shareStatus = ShareImportStatus.LOADING
        persist()
        // ViewModel scope survives ordinary recomposition and Activity recreation.
        // input is an immutable snapshot shared by the first attempt and every explicit retry.
        shareJob = viewModelScope.launch {
            fun current() = activeShare?.id == input.id && draft != null && shareAttempt == attempt
            try {
                val result = withTimeout(12000) {
                    MapsShareImport.recognize(input,
                        onPreview = { if (current()) applyRecognition(it) },
                        trace = ::trace)
                }
                if (current()) {
                    if (result.address.isNotBlank() || result.navigation.hasPoint) applyRecognition(result)
                    else shareRoute = shareRoute || result.route
                    shareStatus = if (result.navigation.hasPoint || (result.address.isNotBlank() && TargetInput.parse(result.address).error == null)) ShareImportStatus.SUCCESS else ShareImportStatus.AMBIGUOUS
                    persist()
                    trace("complete status=$shareStatus")
                } else trace("ignored=stale")
            } catch (exception: CancellationException) {
                if (exception is kotlinx.coroutines.TimeoutCancellationException && current()) {
                    shareStatus = ShareImportStatus.TIMEOUT
                    persist()
                    trace("complete status=TIMEOUT")
                } else {
                    trace("cancelled type=${exception.javaClass.simpleName}")
                    throw exception
                }
            } catch (exception: java.net.SocketTimeoutException) {
                currentCoroutineContext().ensureActive()
                trace("failure type=${exception.javaClass.simpleName}")
                if (current()) { shareStatus = ShareImportStatus.TIMEOUT; persist() }
            } catch (exception: java.io.IOException) {
                // Interrupted blocking I/O must never turn a cancelled editor into a load error.
                currentCoroutineContext().ensureActive()
                trace("failure type=${exception.javaClass.simpleName}")
                if (current()) { shareStatus = ShareImportStatus.LOAD_ERROR; persist() }
            } catch (exception: Exception) {
                currentCoroutineContext().ensureActive()
                trace("failure type=${exception.javaClass.simpleName}")
                if (current()) { shareStatus = ShareImportStatus.AMBIGUOUS; persist() }
            }
        }
    }

    private fun applyRecognition(result: SharedPlace) {
        draft = draft?.let {
            it.copy(name = if (nameEdited || result.name.isBlank()) it.name else result.name,
                address = if (addressEdited || result.address.isBlank()) it.address else result.address,
                navigation = if (addressEdited) it.navigation else result.navigation)
        }
        shareRoute = shareRoute || result.route
    }

    fun openNextShare() {
        if (draft != null || busy || deleteTarget != null || pending.isEmpty()) return
        val next = pending.removeAt(0)
        pendingShareCount = pending.size
        openShare(next)
    }

    fun cancel() {
        if (busy) return
        resetRecognition()
        draft = null
        error = null
        cleanup(null)
        persist()
        openNextShare()
    }

    fun save() {
        val original = draft ?: return
        val parsed = TargetInput.parse(targetInput)
        val target = if (!original.navigation.hasPoint && parsed.point != null)
            original.copy(navigation = parsed.point) else original
        targetInputError?.let { error = it; return }
        if (target.name.isBlank() || (target.address.isBlank() && !target.navigation.hasPoint)) {
            error = "Bitte Beschriftung und Adresse eingeben."
            return
        }
        shareAttempt++
        shareJob?.cancel()
        shareJob = null
        if (shareStatus == ShareImportStatus.LOADING) shareStatus = ShareImportStatus.NONE
        val stored = if (target.id.isBlank()) target.copy(id = TargetStore.newId()) else target
        draft = stored
        // Keep the same ID across recreation or a retry after a failed save.
        persist()
        action {
            store.save(stored, null)
            resetRecognition()
            draft = null
            cleanup(stored.image)
            persist()
        }
    }

    fun dismissDelete() {
        deleteTarget = null
        openNextShare()
    }

    fun delete(target: Destination) = action {
        store.delete(target.id)
        deleteTarget = null
    }

    fun setVisible(target: Destination, visible: Boolean) = action { store.setVisible(target.id, visible) }
    fun move(target: Destination, offset: Int) = action { store.move(target.id, offset) }
    fun moveTo(target: Destination, position: Int) = action { store.moveTo(target.id, position) }

    private fun action(block: suspend () -> Unit) {
        if (busy) return
        busy = true
        error = null
        viewModelScope.launch {
            try { block() }
            catch (exception: CancellationException) { throw exception }
            catch (exception: Exception) {
                error = "Aktion fehlgeschlagen. " + (exception.message ?: "Bitte erneut versuchen. Das bisherige Ziel bleibt erhalten.")
            } finally {
                busy = false
                if (draft == null) openNextShare()
            }
        }
    }

    private fun resetRecognition() {
        shareAttempt++
        shareJob?.cancel()
        shareJob = null
        activeShare = null
        shareStatus = ShareImportStatus.NONE
        shareRoute = false
        sharedSource = ""
        nameEdited = false
        addressEdited = false
    }

    private fun cleanup(keep: String?) {
        val unused = importedImages.filter { it != keep }
        importedImages.clear()
        viewModelScope.launch(Dispatchers.IO) {
            unused.forEach { TargetImages.delete(getApplication(), it) }
        }
    }

    private fun persist() {
        saved["editor"] = draft?.let { target ->
            Bundle().apply {
                putString("id", target.id); putString("name", target.name)
                putString("address", target.address); putString("image", target.image)
                putBoolean("visibleInAuto", target.visibleInAuto); putString("speechKey", target.speechKey)
                putString("navigation", target.navigation.encode())
            }
        }
        saved["activeShare"] = activeShare?.bundle()
        saved["pendingShares"] = ArrayList(pending.map { it.bundle() })
        saved["shareStatus"] = shareStatus.name
        saved["shareRoute"] = shareRoute
        saved["sharedSource"] = sharedSource
        saved["nameEdited"] = nameEdited
        saved["addressEdited"] = addressEdited
        saved["importedImages"] = ArrayList(importedImages)
        // Protect restorable draft images from startup orphan cleanup; no target is saved here.
        getApplication<Application>().getSharedPreferences("target_editor", 0).edit()
            .putStringSet("draft_images", importedImages.toSet()).apply()
    }

    private fun restoreTarget(bundle: Bundle) = Destination(
        bundle.getString("id").orEmpty(), bundle.getString("name").orEmpty(),
        bundle.getString("address").orEmpty(), bundle.getString("image"),
        bundle.getBoolean("visibleInAuto", true), bundle.getString("speechKey"),
        decodeNavigation(bundle.getString("navigation")))
}
