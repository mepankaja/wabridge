package com.nxthub.wabridge.presentation.contacts

import android.Manifest
import android.app.Application
import android.content.Context
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.ContactsContract
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.FileDownload
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import com.nxthub.wabridge.data.database.entities.ContactGroup
import com.nxthub.wabridge.data.repository.Repository
import com.nxthub.wabridge.domain.model.ImportResult
import com.nxthub.wabridge.domain.model.ImportRow
import com.nxthub.wabridge.presentation.components.CollectMessages
import com.nxthub.wabridge.presentation.components.ScreenHeader
import com.nxthub.wabridge.utils.CsvUtils
import com.nxthub.wabridge.utils.asState
import com.nxthub.wabridge.utils.repoViewModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class ImportViewModel(private val repo: Repository) : ViewModel() {
    var busy by mutableStateOf(false)
        private set
    var result by mutableStateOf<ImportResult?>(null)
    var targetGroup by mutableStateOf<ContactGroup?>(null)

    val groups = repo.groups.asState(viewModelScope, emptyList<ContactGroup>())

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages

    fun importCsv(context: Context, uri: Uri) {
        viewModelScope.launch {
            busy = true
            result = null
            try {
                val rows = withContext(Dispatchers.IO) {
                    val text = context.contentResolver.openInputStream(uri)?.use { it.readBytes().toString(Charsets.UTF_8) }
                        ?: error("Could not open the file")
                    CsvUtils.toImportRows(CsvUtils.parse(text))
                }
                if (rows.isEmpty()) {
                    _messages.tryEmit("The file contains no contacts.")
                } else {
                    runImport(rows)
                }
            } catch (e: Exception) {
                _messages.tryEmit("Import failed: ${e.message ?: "unknown error"}")
            }
            busy = false
        }
    }

    fun importPhoneContacts(context: Context) {
        viewModelScope.launch {
            busy = true
            result = null
            try {
                val rows = withContext(Dispatchers.IO) { readPhoneContacts(context) }
                if (rows.isEmpty()) _messages.tryEmit("No phone contacts with numbers were found.") else runImport(rows)
            } catch (e: Exception) {
                _messages.tryEmit("Import failed: ${e.message ?: "unknown error"}")
            }
            busy = false
        }
    }

    private suspend fun runImport(rows: List<ImportRow>) {
        val settings = repo.getSettings()
        result = repo.importContacts(
            rows = rows,
            defaultCountryCode = settings.defaultCountryCode,
            applyDefaultCountryCode = settings.importApplyDefaultCountryCode,
            mergeDuplicates = settings.importMergeDuplicates,
            targetGroupId = targetGroup?.id
        )
    }

    private fun readPhoneContacts(context: Context): List<ImportRow> {
        val rows = ArrayList<ImportRow>()
        val projection = arrayOf(
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME,
            ContactsContract.CommonDataKinds.Phone.NUMBER
        )
        context.contentResolver.query(
            ContactsContract.CommonDataKinds.Phone.CONTENT_URI, projection, null, null,
            ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME + " COLLATE NOCASE ASC"
        )?.use { c ->
            val ni = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.DISPLAY_NAME)
            val pi = c.getColumnIndex(ContactsContract.CommonDataKinds.Phone.NUMBER)
            while (c.moveToNext()) {
                val number = if (pi >= 0) c.getString(pi) else null
                if (number.isNullOrBlank()) continue
                rows.add(ImportRow(name = (if (ni >= 0) c.getString(ni) else null).orEmpty(), phone = number))
            }
        }
        return rows
    }

    fun exportCsv(context: Context, uri: Uri) {
        viewModelScope.launch {
            busy = true
            val ok = try {
                withContext(Dispatchers.IO) {
                    val contacts = repo.getAllContacts()
                    val groupById = repo.getAllGroups().associateBy { it.id }
                    val groupNamesByContact = HashMap<Long, MutableList<String>>()
                    for (m in repo.getAllMemberships()) {
                        groupById[m.groupId]?.let { g ->
                            groupNamesByContact.getOrPut(m.contactId) { mutableListOf() }.add(g.name)
                        }
                    }
                    val rows = ArrayList<List<String>>()
                    rows.add(CsvUtils.HEADER)
                    contacts.forEach { c ->
                        rows.add(
                            listOf(
                                CsvUtils.safeText(c.name), c.mobile, c.countryCode,
                                CsvUtils.safeText(c.email), CsvUtils.safeText(c.notes),
                                CsvUtils.safeText(groupNamesByContact[c.id].orEmpty().joinToString(";"))
                            )
                        )
                    }
                    val out = context.contentResolver.openOutputStream(uri) ?: error("Cannot write file")
                    out.use { it.write(CsvUtils.write(rows).toByteArray(Charsets.UTF_8)) }
                    contacts.size
                }
            } catch (e: Exception) {
                _messages.tryEmit("Export failed: ${e.message ?: "unknown error"}")
                null
            }
            if (ok != null) _messages.tryEmit("Exported $ok contacts")
            busy = false
        }
    }
}

@Composable
fun ImportScreen(nav: NavHostController, snackbar: SnackbarHostState) {
    val vm = repoViewModel { ImportViewModel(it) }
    val context = LocalContext.current
    val groups by vm.groups.collectAsStateWithLifecycle()
    var showGroups by remember { mutableStateOf(false) }
    var showPermissionRationale by remember { mutableStateOf(false) }

    CollectMessages(vm.messages, snackbar)

    val csvPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importCsv(context, uri)
    }
    val csvExport = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("text/csv")) { uri ->
        if (uri != null) vm.exportCsv(context, uri)
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        if (granted) vm.importPhoneContacts(context) else showPermissionRationale = true
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Import & export", onBack = { nav.popBackStack() })
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Card(
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                shape = RoundedCornerShape(20.dp)
            ) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Add imported contacts to a group", style = MaterialTheme.typography.titleMedium)
                    Text(
                        vm.targetGroup?.name ?: "No group (optional)",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedButton(onClick = { showGroups = true }) { Text("Choose group") }
                }
            }
            ActionCard(
                title = "Import from CSV file",
                body = "Columns: name, phone, country_code, email, notes, groups (separate several groups with ;). " +
                    "A header row is optional. Numbers without a country code use your default code from Settings.",
                label = "Choose CSV file",
                icon = { Icon(Icons.Filled.FileUpload, null) },
                enabled = !vm.busy
            ) { csvPicker.launch(arrayOf("text/csv", "text/comma-separated-values", "text/plain", "application/vnd.ms-excel", "*/*")) }
            ActionCard(
                title = "Import phone contacts",
                body = "Reads names and numbers from your phone's contacts once, only after you allow it. " +
                    "Nothing is uploaded; the data stays on this device.",
                label = "Import from phone",
                icon = { Icon(Icons.Filled.Contacts, null) },
                enabled = !vm.busy
            ) {
                val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CONTACTS) ==
                    PackageManager.PERMISSION_GRANTED
                if (granted) vm.importPhoneContacts(context) else permission.launch(Manifest.permission.READ_CONTACTS)
            }
            ActionCard(
                title = "Export contacts to CSV",
                body = "Creates a CSV file of all contacts and their groups that you can open in a spreadsheet or re-import later.",
                label = "Export CSV",
                icon = { Icon(Icons.Filled.FileDownload, null) },
                enabled = !vm.busy
            ) { csvExport.launch("wabridge-contacts.csv") }

            if (vm.busy) {
                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    CircularProgressIndicator(Modifier.padding(4.dp))
                    Text("Working…")
                }
            }
            vm.result?.let { r ->
                Card(
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                        Text("Import finished", style = MaterialTheme.typography.titleMedium)
                        Text("Added: ${r.added}")
                        Text("Already saved (duplicates): ${r.duplicates}")
                        Text("Skipped, invalid number: ${r.invalid}")
                        if (r.groupsCreated > 0) Text("New groups created: ${r.groupsCreated}")
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (showGroups) {
        AlertDialog(
            onDismissRequest = { showGroups = false },
            title = { Text("Choose group") },
            text = {
                Column {
                    TextButton(onClick = { vm.targetGroup = null; showGroups = false }, Modifier.fillMaxWidth()) {
                        Text("No group", Modifier.fillMaxWidth())
                    }
                    groups.forEach { g ->
                        TextButton(onClick = { vm.targetGroup = g; showGroups = false }, Modifier.fillMaxWidth()) {
                            Text(g.name, Modifier.fillMaxWidth())
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showGroups = false }) { Text("Cancel") } }
        )
    }
    if (showPermissionRationale) {
        AlertDialog(
            onDismissRequest = { showPermissionRationale = false },
            title = { Text("Contacts permission needed") },
            text = {
                Text(
                    "WABridge can only import phone contacts if you allow access to Contacts. " +
                        "You can still add contacts manually or import a CSV file without it."
                )
            },
            confirmButton = { TextButton(onClick = { showPermissionRationale = false }) { Text("OK") } }
        )
    }
}

@Composable
private fun ActionCard(
    title: String,
    body: String,
    label: String,
    icon: @Composable () -> Unit,
    enabled: Boolean,
    onClick: () -> Unit
) {
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium)
            Text(body, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Button(onClick = onClick, enabled = enabled, modifier = Modifier.fillMaxWidth()) {
                icon()
                Spacer(Modifier.padding(horizontal = 4.dp))
                Text(label)
            }
        }
    }
}
