package de.meinpanel.arena

import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import de.meinpanel.arena.car.Destination

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun CompactTargetCard(
    target: Destination, index: Int, count: Int, busy: Boolean,
    onTest: () -> Unit, onEdit: () -> Unit, onDelete: () -> Unit,
    onVisible: (Boolean) -> Unit, onPosition: () -> Unit,
    onMove: (Int) -> Unit, onMoveTo: (Int) -> Unit,
) {
    var menu by remember(target.id) { mutableStateOf(false) }
    Card(Modifier.fillMaxWidth()) {
        Column(Modifier.padding(horizontal = 12.dp, vertical = 8.dp)) {
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                TargetPicture(target.image, target.name, Modifier.size(56.dp))
                Column(Modifier.weight(1f)) {
                    Text("${index + 1}. ${target.name}", style = MaterialTheme.typography.titleMedium,
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                    Text(target.navigation.coordinates ?: target.address,
                        style = MaterialTheme.typography.bodySmall, maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
            }
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("Android Auto", Modifier.weight(1f), style = MaterialTheme.typography.labelMedium)
                Switch(checked = target.visibleInAuto, enabled = !busy, onCheckedChange = onVisible,
                    modifier = Modifier.semantics { contentDescription = "In Android Auto anzeigen: ${target.name}" })
                TargetIcon(R.drawable.ic_target_test, "Navigation am Handy testen", !busy, onTest)
                TargetIcon(R.drawable.ic_target_edit, "Ziel bearbeiten", !busy, onEdit)
                Box {
                    TargetIcon(R.drawable.ic_target_more, "Weitere Aktionen", !busy) { menu = true }
                    DropdownMenu(expanded = menu && !busy, onDismissRequest = { menu = false }) {
                        DropdownMenuItem(text = { Text("Position ändern …") }, onClick = { menu = false; onPosition() })
                        DropdownMenuItem(text = { Text("Nach oben") }, enabled = index > 0,
                            onClick = { menu = false; onMove(-1) })
                        DropdownMenuItem(text = { Text("Nach unten") }, enabled = index < count - 1,
                            onClick = { menu = false; onMove(1) })
                        DropdownMenuItem(text = { Text("Ganz nach oben") }, enabled = index > 0,
                            onClick = { menu = false; onMoveTo(0) })
                        DropdownMenuItem(text = { Text("Ganz nach unten") }, enabled = index < count - 1,
                            onClick = { menu = false; onMoveTo(count - 1) })
                        HorizontalDivider()
                        DropdownMenuItem(text = { Text("Löschen", color = MaterialTheme.colorScheme.error) },
                            leadingIcon = { Icon(painterResource(R.drawable.ic_target_delete), null) },
                            onClick = { menu = false; onDelete() })
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TargetIcon(resource: Int, label: String, enabled: Boolean, onClick: () -> Unit) {
    TooltipBox(positionProvider = TooltipDefaults.rememberPlainTooltipPositionProvider(),
        tooltip = { PlainTooltip { Text(label) } }, state = rememberTooltipState()) {
        IconButton(onClick = onClick, enabled = enabled) {
            Icon(painterResource(resource), contentDescription = label)
        }
    }
}
