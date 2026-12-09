package de.meinpanel.arena

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModelProvider
import de.meinpanel.arena.ui.theme.ArenaPanelTheme
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    private val model by lazy { ViewModelProvider(this)[TargetsViewModel::class.java] }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // SavedStateHandle/ViewModel retain an existing editor; do not replay a consumed share.
        if (savedInstanceState == null) receiveShare(intent)
        setContent { ArenaPanelTheme { TargetsScreen(model) } }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        receiveShare(intent)
    }

    private fun receiveShare(incoming: android.content.Intent) {
        if (incoming.action != android.content.Intent.ACTION_SEND) return
        val input = SharedMapsText.from(incoming)
        // Consumed extras must not be replayed from the Activity's launch Intent after recreation.
        setIntent(android.content.Intent(this, MainActivity::class.java).setAction(android.content.Intent.ACTION_MAIN))
        if (input != null) model.acceptShare(input)
        else {
            android.util.Log.w("ArenaPanelShare", "Unsupported or malformed shared text")
            model.error = "Der geteilte Inhalt wird nicht unterstützt. Bitte einen Ort als Text teilen."
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun TargetsScreen(model: TargetsViewModel) {
    val state by model.store.state.collectAsState()
    val draft = model.draft
    val context = LocalContext.current
    var positionTargetId by rememberSaveable { mutableStateOf<String?>(null) }
    var positionText by rememberSaveable { mutableStateOf("") }
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.PickVisualMedia()) { uri ->
        if (uri != null && model.draft != null) model.pickImage(uri)
    }
    BackHandler(enabled = draft != null) { model.cancel() }
    Scaffold(topBar = { TopAppBar(title = { Text(if (draft == null) "Meine Ziele" else if (model.adding) "Ziel hinzufügen" else "Ziel bearbeiten") }) }) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).imePadding().padding(horizontal = 16.dp)) {
            (model.error ?: state.error)?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            if (state.loading || model.busy) LinearProgressIndicator(Modifier.fillMaxWidth())
            if (model.pendingShareCount > 0) {
                Text("${model.pendingShareCount} geteilte Ziele warten. Den aktuellen Entwurf zuerst speichern oder abbrechen.")
                if (draft == null) TextButton(onClick = model::openNextShare, enabled = !model.busy) {
                    Text("Geteiltes Ziel öffnen")
                }
            }
            if (draft != null) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    if (model.shareRoute) Text("Es wird das Endziel übernommen.")
                    if (model.shareStatus != ShareImportStatus.NONE) {
                        Column(Modifier.fillMaxWidth(),
                            verticalArrangement = Arrangement.spacedBy(4.dp)) {
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp),
                                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                                if (model.shareStatus == ShareImportStatus.LOADING) {
                                    CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
                                }
                                Text(model.shareMessage, Modifier.weight(1f))
                            }
                            if (model.shareStatus == ShareImportStatus.LOADING) {
                                Text("Du kannst Name und Bild bereits bearbeiten.",
                                    style = MaterialTheme.typography.bodySmall)
                            }
                            if (model.shareStatus in setOf(ShareImportStatus.LOAD_ERROR, ShareImportStatus.TIMEOUT)) {
                                TextButton(onClick = model::retryShare, enabled = !model.busy) { Text("Erneut versuchen") }
                            }
                        }
                    }
                    OutlinedTextField(value = draft.name, onValueChange = { model.update(name = it) },
                        label = { Text("Beschriftung *") }, enabled = !model.busy, modifier = Modifier.fillMaxWidth())
                    OutlinedTextField(value = model.targetInput, onValueChange = { model.update(address = it) },
                        label = { Text("Adresse oder Koordinaten") }, isError = model.targetInputError != null,
                        enabled = !model.busy, modifier = Modifier.fillMaxWidth())
                    model.targetInputError?.let { Text(it, color = MaterialTheme.colorScheme.error) }
                    if (draft.navigation.hasPoint) Text("Koordinaten erkannt")
                    TargetPicture(draft.image, draft.name, Modifier.fillMaxWidth().height(160.dp))
                    OutlinedButton(onClick = {
                        picker.launch(PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly))
                    }, enabled = !model.busy) { Text(if (draft.image == null) "Bild auswählen" else "Bild ersetzen") }
                    if (draft.image != null) {
                        TextButton(onClick = model::removeImage, enabled = !model.busy) { Text("Bild entfernen") }
                    }
                    OutlinedButton(onClick = { testPhoneNavigation(context, draft) },
                        enabled = !model.busy && model.targetInputError == null &&
                            (draft.address.isNotBlank() || draft.navigation.hasPoint)) { Text("Navigation am Handy testen") }
                    Text("Der Handy-Test ersetzt keinen Test der Android-Auto-Übergabe.", style = MaterialTheme.typography.bodySmall)
                    Button(onClick = model::save, enabled = !model.busy && !state.loading && state.error == null &&
                        draft.name.isNotBlank() && model.targetInputError == null && (draft.address.isNotBlank() || draft.navigation.hasPoint),
                        modifier = Modifier.fillMaxWidth()) { Text("Speichern") }
                    OutlinedButton(onClick = model::cancel, enabled = !model.busy,
                        modifier = Modifier.fillMaxWidth()) { Text("Abbrechen") }
                    Spacer(Modifier.height(16.dp))
                }
            } else {
                Button(onClick = { model.edit(null) }, enabled = !model.busy && !state.loading && state.error == null) {
                    Text("Ziel hinzufügen")
                }
                if (!state.loading && state.error == null && state.targets.isEmpty()) Text("Noch keine Ziele gespeichert.")
                LazyColumn(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(12.dp),
                    contentPadding = PaddingValues(vertical = 12.dp)) {
                    itemsIndexed(state.targets, key = { _, target -> target.id }) { index, target ->
                        CompactTargetCard(
                            target = target, index = index, count = state.targets.size, busy = model.busy,
                            onTest = { testPhoneNavigation(context, target) },
                            onEdit = { model.edit(target) },
                            onDelete = { model.deleteTarget = target },
                            onVisible = { model.setVisible(target, it) },
                            onPosition = {
                                positionTargetId = target.id
                                positionText = (index + 1).toString()
                            },
                            onMove = { model.move(target, it) },
                            onMoveTo = { model.moveTo(target, it) })

                    }
                }
            }
        }
    }
    state.targets.firstOrNull { it.id == positionTargetId }?.let { target ->
        val position = positionText.toIntOrNull()
        val valid = position != null && position in 1..state.targets.size
        AlertDialog(onDismissRequest = { if (!model.busy) positionTargetId = null },
            title = { Text("Position ändern") },
            text = {
                Column {
                    Text("Position 1 bis ${state.targets.size}. Die anderen Ziele rücken entsprechend nach. Ausgeblendete Ziele zählen mit.")
                    OutlinedTextField(value = positionText, onValueChange = { positionText = it },
                        label = { Text("Position") }, singleLine = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                        isError = !valid)
                }
            },
            confirmButton = {
                TextButton(enabled = valid && !model.busy, onClick = {
                    model.moveTo(target, requireNotNull(position) - 1)
                    positionTargetId = null
                }) { Text("Verschieben") }
            },
            dismissButton = { TextButton(onClick = { positionTargetId = null }) { Text("Abbrechen") } })
    }
    model.deleteTarget?.let { target ->
        AlertDialog(onDismissRequest = { if (!model.busy) model.dismissDelete() },
            title = { Text("Ziel löschen?") },
            text = { Text("„${target.name}“ wirklich löschen?") },
            confirmButton = { TextButton(onClick = { model.delete(target) }, enabled = !model.busy) { Text("Löschen") } },
            dismissButton = { TextButton(onClick = model::dismissDelete, enabled = !model.busy) { Text("Abbrechen") } })
    }
}

@Composable
internal fun TargetPicture(reference: String?, label: String, modifier: Modifier) {
    val context = LocalContext.current
    val bitmap by produceState<android.graphics.Bitmap?>(null, reference) {
        value = withContext(Dispatchers.IO) { runCatching { TargetImages.load(context, reference, 256) }.getOrNull() }
    }
    val loaded = bitmap
    if (loaded != null) Image(loaded.asImageBitmap(), label, modifier, contentScale = ContentScale.Fit)
    else Image(painterResource(when (reference) {
        "res:creativity" -> R.drawable.ic_creativity
        "res:laziness" -> R.drawable.ic_laziness
        else -> R.drawable.ic_place
    }), label.ifBlank { "Ort" }, modifier, contentScale = ContentScale.Fit)
}
