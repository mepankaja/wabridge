package com.nxthub.wabridge.presentation.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.nxthub.wabridge.data.database.entities.Contact
import com.nxthub.wabridge.utils.PhoneUtils

/** Full-screen searchable multi-select list of contacts. */
@Composable
fun ContactPickerDialog(
    title: String,
    contacts: List<Contact>,
    initial: Set<Long>,
    onConfirm: (Set<Long>) -> Unit,
    onDismiss: () -> Unit
) {
    var selected by remember { mutableStateOf(initial) }
    var query by remember { mutableStateOf("") }
    val filtered = remember(contacts, query) {
        val q = query.trim().lowercase()
        if (q.isEmpty()) contacts
        else contacts.filter {
            it.name.lowercase().contains(q) || it.whatsappNumber.contains(q.filter { ch -> ch.isDigit() }.ifEmpty { "\u0000" })
        }
    }
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column {
                ScreenHeader(title, onBack = onDismiss) {
                    TextButton(onClick = {
                        selected = if (selected.size == contacts.size) emptySet() else contacts.map { it.id }.toSet()
                    }) { Text(if (selected.size == contacts.size && contacts.isNotEmpty()) "None" else "All") }
                }
                SearchField(query, { query = it }, "Search contacts", Modifier.padding(horizontal = 16.dp))
                Text(
                    "${selected.size} selected",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp)
                )
                if (filtered.isEmpty()) {
                    Text(
                        "No contacts found.",
                        modifier = Modifier.weight(1f).padding(24.dp),
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                } else {
                    LazyColumn(Modifier.weight(1f)) {
                        items(filtered, key = { it.id }) { c ->
                            val isSelected = c.id in selected
                            Row(
                                Modifier.fillMaxWidth()
                                    .clickable { selected = if (isSelected) selected - c.id else selected + c.id }
                                    .padding(horizontal = 16.dp, vertical = 6.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Checkbox(checked = isSelected, onCheckedChange = {
                                    selected = if (isSelected) selected - c.id else selected + c.id
                                })
                                Avatar(c.name, size = 36.dp)
                                Column(Modifier.padding(start = 12.dp)) {
                                    Text(c.name, style = MaterialTheme.typography.bodyLarge)
                                    Text(
                                        PhoneUtils.display(c),
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                }
                            }
                            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.4f))
                        }
                    }
                }
                Button(
                    onClick = { onConfirm(selected) },
                    modifier = Modifier.fillMaxWidth().padding(16.dp)
                ) { Text("Done (${selected.size})") }
            }
        }
    }
}
