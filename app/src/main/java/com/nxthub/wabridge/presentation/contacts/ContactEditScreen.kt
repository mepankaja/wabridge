package com.nxthub.wabridge.presentation.contacts

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.nxthub.wabridge.presentation.components.ConfirmDialog
import com.nxthub.wabridge.presentation.components.LoadingBox
import com.nxthub.wabridge.presentation.components.ScreenHeader
import com.nxthub.wabridge.utils.PhoneUtils
import com.nxthub.wabridge.utils.repoViewModel
import kotlinx.coroutines.launch

@Composable
fun ContactEditScreen(nav: NavHostController, snackbar: SnackbarHostState, contactId: Long) {
    val id = contactId.takeIf { it > 0 }
    val vm = repoViewModel(key = "contact_edit_$contactId") { ContactEditViewModel(it, id) }
    val groups by vm.groups.collectAsStateWithLifecycle()
    val contacts by vm.allContacts.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    var confirmDelete by remember { mutableStateOf(false) }

    // Live duplicate warning while typing.
    val parsed = PhoneUtils.parse(vm.countryCode, vm.mobile)
    val duplicate = parsed?.let { p -> contacts.firstOrNull { it.whatsappNumber == p.full && it.id != (id ?: -1L) } }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(if (id == null) "Add contact" else "Edit contact", onBack = { nav.popBackStack() }) {
            if (id != null) {
                IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, "Delete contact") }
            }
        }
        if (!vm.loaded) {
            LoadingBox()
            return@Column
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(
                value = vm.name,
                onValueChange = { vm.name = it },
                label = { Text("Full name *") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words)
            )
            Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = vm.countryCode,
                    onValueChange = { vm.countryCode = it.filter { ch -> ch.isDigit() }.take(4) },
                    label = { Text("Code") },
                    prefix = { Text("+") },
                    singleLine = true,
                    modifier = Modifier.weight(0.38f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number)
                )
                OutlinedTextField(
                    value = vm.mobile,
                    onValueChange = { vm.mobile = it },
                    label = { Text("Mobile number *") },
                    singleLine = true,
                    isError = duplicate != null,
                    modifier = Modifier.weight(0.62f),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone)
                )
            }
            if (duplicate != null) {
                Text(
                    "Duplicate: this number is already saved as \"${duplicate.name}\".",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall
                )
            } else if (parsed != null) {
                Text(
                    "WhatsApp number: +${parsed.full}",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    style = MaterialTheme.typography.bodySmall
                )
            }
            OutlinedTextField(
                value = vm.email,
                onValueChange = { vm.email = it },
                label = { Text("Email (optional)") },
                singleLine = true,
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Email)
            )
            OutlinedTextField(
                value = vm.notes,
                onValueChange = { vm.notes = it },
                label = { Text("Notes (optional)") },
                minLines = 2,
                maxLines = 5,
                modifier = Modifier.fillMaxWidth()
            )
            Text("Groups", style = MaterialTheme.typography.titleMedium)
            if (groups.isEmpty()) {
                Text(
                    "No groups yet. Create groups from the Groups tab and assign contacts here.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else {
                groups.forEach { g ->
                    Row(
                        Modifier.fillMaxWidth().clickable { vm.toggleGroup(g.id) },
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = g.id in vm.selectedGroups, onCheckedChange = { vm.toggleGroup(g.id) })
                        Text(g.name)
                    }
                }
            }
            vm.error?.let {
                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            }
            Spacer(Modifier.height(8.dp))
        }
        Button(
            onClick = {
                vm.save { message ->
                    scope.launch { snackbar.showSnackbar(message) }
                    nav.popBackStack()
                }
            },
            enabled = !vm.saving && duplicate == null,
            modifier = Modifier.fillMaxWidth().padding(16.dp)
        ) { Text(if (id == null) "Save contact" else "Save changes") }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete this contact?",
            text = "It will be removed from all groups. Past campaign history keeps its own copy of the name and number.",
            confirmLabel = "Delete",
            destructive = true,
            onConfirm = {
                confirmDelete = false
                vm.delete { message ->
                    scope.launch { snackbar.showSnackbar(message) }
                    nav.popBackStack()
                }
            },
            onDismiss = { confirmDelete = false }
        )
    }
}
