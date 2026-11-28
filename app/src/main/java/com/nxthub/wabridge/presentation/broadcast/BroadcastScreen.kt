package com.nxthub.wabridge.presentation.broadcast

import android.Manifest
import android.app.DatePickerDialog
import android.app.TimePickerDialog
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import android.text.format.DateFormat
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Drafts
import androidx.compose.material.icons.filled.FormatBold
import androidx.compose.material.icons.filled.FormatItalic
import androidx.compose.material.icons.filled.FormatStrikethrough
import androidx.compose.material.icons.filled.Link
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PersonOff
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.nxthub.wabridge.domain.model.AttachmentInfo
import com.nxthub.wabridge.domain.usecase.MessageFormatter
import com.nxthub.wabridge.navigation.Routes
import com.nxthub.wabridge.presentation.components.AttachmentThumb
import com.nxthub.wabridge.presentation.components.CollectMessages
import com.nxthub.wabridge.presentation.components.ContactPickerDialog
import com.nxthub.wabridge.presentation.components.ImagePreviewDialog
import com.nxthub.wabridge.presentation.components.LoadingBox
import com.nxthub.wabridge.presentation.components.MessageBubble
import com.nxthub.wabridge.presentation.components.ScreenHeader
import com.nxthub.wabridge.presentation.components.isImage
import com.nxthub.wabridge.presentation.groups.GroupBadge
import com.nxthub.wabridge.presentation.theme.BrandGradient
import com.nxthub.wabridge.utils.PhoneUtils
import com.nxthub.wabridge.utils.formatDateTime
import com.nxthub.wabridge.utils.formatSize
import com.nxthub.wabridge.utils.repoViewModel
import com.nxthub.wabridge.whatsapp.WhatsAppLauncher
import java.util.Calendar

private val EMOJIS = listOf(
    "😀", "😊", "😍", "🙏", "👍", "🎉", "🎁", "🔥", "❤️", "✨", "🌟", "📢", "📣", "💐", "🪔", "🥳",
    "😉", "🤝", "💯", "✅", "📅", "⏰", "💰", "🛍️", "🏠", "☎️"
)

fun pickDateTime(context: Context, onPicked: (Long) -> Unit) {
    val now = Calendar.getInstance()
    val dateDialog = DatePickerDialog(
        context,
        { _, year, month, day ->
            TimePickerDialog(
                context,
                { _, hour, minute ->
                    val cal = Calendar.getInstance()
                    cal.set(year, month, day, hour, minute, 0)
                    cal.set(Calendar.MILLISECOND, 0)
                    onPicked(cal.timeInMillis)
                },
                now.get(Calendar.HOUR_OF_DAY),
                now.get(Calendar.MINUTE),
                DateFormat.is24HourFormat(context)
            ).show()
        },
        now.get(Calendar.YEAR), now.get(Calendar.MONTH), now.get(Calendar.DAY_OF_MONTH)
    )
    dateDialog.datePicker.minDate = System.currentTimeMillis() - 1000
    dateDialog.show()
}

@Composable
fun BroadcastScreen(nav: NavHostController, snackbar: SnackbarHostState, draftId: Long?) {
    val vm = repoViewModel(key = "broadcast_${draftId ?: "tab"}") { BroadcastViewModel(it, draftId) }
    val state by vm.ui.collectAsStateWithLifecycle()
    val recipients by vm.recipients.collectAsStateWithLifecycle()
    val matching by vm.matching.collectAsStateWithLifecycle()
    val contacts by vm.contacts.collectAsStateWithLifecycle()
    val groups by vm.groupsWithCount.collectAsStateWithLifecycle()
    val templates by vm.templates.collectAsStateWithLifecycle()
    val settings by vm.settings.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var showContactPicker by remember { mutableStateOf(false) }
    var showExcludePicker by remember { mutableStateOf(false) }
    var showTemplates by remember { mutableStateOf(false) }
    var showSaveTemplate by remember { mutableStateOf(false) }
    var previewImage by remember { mutableStateOf<AttachmentInfo?>(null) }
    var pendingSchedule by remember { mutableStateOf<Long?>(null) }

    CollectMessages(vm.messages, snackbar)

    val filePicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        vm.addAttachments(uris)
    }
    val notificationPermission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { _ ->
        pendingSchedule?.let { at -> vm.schedule(at) { nav.navigate(Routes.HISTORY) { popUpTo(Routes.HOME) } } }
        pendingSchedule = null
    }

    if (!state.loaded) {
        Column(Modifier.fillMaxSize()) {
            ScreenHeader("Edit draft", onBack = { nav.popBackStack() })
            LoadingBox()
        }
        return
    }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(
            title = if (draftId != null) "Edit draft" else "New broadcast",
            onBack = if (draftId != null) ({ nav.popBackStack() }) else null
        )
        StepIndicator(current = state.step, onStepClick = { target -> if (target < state.step) vm.goTo(target) })
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            when (state.step) {
                0 -> RecipientsStep(
                    state = state,
                    groups = groups,
                    recipientCount = recipients.size,
                    excludedCount = matching.size - recipients.size,
                    onSelectAll = vm::setSelectAll,
                    onToggleGroup = vm::toggleGroup,
                    onChooseContacts = { showContactPicker = true },
                    onExclude = { showExcludePicker = true },
                    onCreateGroup = { nav.navigate(Routes.groupEdit(null)) }
                )
                1 -> ComposeStep(
                    state = state,
                    sampleName = recipients.firstOrNull()?.contact?.name ?: "Alex",
                    samplePhone = recipients.firstOrNull()?.contact?.whatsappNumber ?: "15551234567",
                    sampleGroup = recipients.firstOrNull()?.groupName ?: "Friends",
                    vm = vm,
                    onTemplates = { showTemplates = true },
                    onSaveTemplate = { showSaveTemplate = true }
                )
                2 -> MediaStep(
                    attachments = state.attachments,
                    busy = state.busy,
                    onAdd = { filePicker.launch(arrayOf("*/*")) },
                    onRemove = vm::removeAttachment,
                    onPreview = { a ->
                        if (isImage(a)) previewImage = a else WhatsAppLauncher.viewFile(context, a)
                    }
                )
                3 -> PreviewStep(
                    state = state,
                    recipients = recipients,
                    matchingCount = matching.size,
                    groups = groups.filter { it.group.id in state.groupIds }.map { it.group.name },
                    excludedNames = contacts.filter { it.id in state.excludedIds }.map { it.name },
                    onSaveDraft = { vm.saveDraft { if (draftId != null) nav.popBackStack() } }
                )
                else -> SendStep(
                    state = state,
                    recipientCount = recipients.size,
                    whatsappPref = settings.whatsappPref,
                    onStart = { vm.start { id -> nav.navigate(Routes.queue(id)) { popUpTo(Routes.HOME) } } },
                    onSaveDraft = { vm.saveDraft { if (draftId != null) nav.popBackStack() } },
                    onPickTime = { pickDateTime(context) { vm.setScheduledAt(it) } },
                    onSchedule = { at ->
                        val needsPermission = Build.VERSION.SDK_INT >= 33 &&
                            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                            PackageManager.PERMISSION_GRANTED
                        if (needsPermission) {
                            pendingSchedule = at
                            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                        } else {
                            vm.schedule(at) { nav.navigate(Routes.HISTORY) { popUpTo(Routes.HOME) } }
                        }
                    }
                )
            }
            Spacer(Modifier.height(12.dp))
        }
        if (state.step < BroadcastViewModel.STEP_COUNT - 1 || state.step > 0) {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                horizontalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                if (state.step > 0) {
                    OutlinedButton(onClick = vm::back, modifier = Modifier.weight(1f)) { Text("Back") }
                }
                if (state.step < BroadcastViewModel.STEP_COUNT - 1) {
                    Button(onClick = vm::next, modifier = Modifier.weight(1f)) { Text("Next") }
                }
            }
        }
    }

    if (showContactPicker) {
        ContactPickerDialog(
            title = "Choose contacts",
            contacts = contacts,
            initial = state.contactIds,
            onConfirm = { vm.setContactIds(it); showContactPicker = false },
            onDismiss = { showContactPicker = false }
        )
    }
    if (showExcludePicker) {
        ContactPickerDialog(
            title = "Exclude contacts",
            contacts = matching.map { it.contact },
            initial = state.excludedIds,
            onConfirm = { vm.setExcluded(it); showExcludePicker = false },
            onDismiss = { showExcludePicker = false }
        )
    }
    if (showTemplates) {
        AlertDialog(
            onDismissRequest = { showTemplates = false },
            title = { Text("Choose a template") },
            text = {
                if (templates.isEmpty()) Text("You have no templates yet.")
                else LazyColumn(Modifier.height(380.dp)) {
                    items(templates, key = { it.id }) { t ->
                        Column(
                            Modifier.fillMaxWidth()
                                .clickable { vm.applyTemplate(t); showTemplates = false }
                                .padding(vertical = 10.dp)
                        ) {
                            Text(t.title, style = MaterialTheme.typography.titleSmall)
                            Text(t.category, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, fontSize = 12.sp)
                            Text(
                                t.body, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        HorizontalDivider()
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showTemplates = false }) { Text("Cancel") } }
        )
    }
    if (showSaveTemplate) {
        var title by remember { mutableStateOf("") }
        var category by remember { mutableStateOf("General") }
        AlertDialog(
            onDismissRequest = { showSaveTemplate = false },
            title = { Text("Save as template") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(title, { title = it }, label = { Text("Template name") }, singleLine = true)
                    OutlinedTextField(category, { category = it }, label = { Text("Category") }, singleLine = true)
                }
            },
            confirmButton = {
                Button(
                    enabled = title.isNotBlank(),
                    onClick = { vm.saveAsTemplate(title, category); showSaveTemplate = false }
                ) { Text("Save") }
            },
            dismissButton = { TextButton(onClick = { showSaveTemplate = false }) { Text("Cancel") } }
        )
    }
    previewImage?.let { ImagePreviewDialog(it) { previewImage = null } }
}

@Composable
private fun StepIndicator(current: Int, onStepClick: (Int) -> Unit) {
    Column(Modifier.padding(horizontal = 16.dp, vertical = 4.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
            BroadcastViewModel.STEP_LABELS.forEachIndexed { index, label ->
                val done = index < current
                val active = index == current
                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier.weight(1f).clickable(enabled = done) { onStepClick(index) }
                ) {
                    Box(
                        Modifier.size(30.dp).clip(CircleShape).background(
                            when {
                                done || active -> MaterialTheme.colorScheme.primary
                                else -> MaterialTheme.colorScheme.surfaceVariant
                            }
                        ),
                        contentAlignment = Alignment.Center
                    ) {
                        if (done) Icon(Icons.Filled.Check, null, tint = Color.White, modifier = Modifier.size(18.dp))
                        else Text(
                            "${index + 1}",
                            color = if (active) Color.White else MaterialTheme.colorScheme.onSurfaceVariant,
                            fontSize = 13.sp
                        )
                    }
                    Text(
                        label, fontSize = 11.sp, maxLines = 1,
                        color = if (active) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
        LinearProgressIndicator(
            progress = { (current + 1f) / BroadcastViewModel.STEP_COUNT },
            modifier = Modifier.fillMaxWidth().height(4.dp).clip(RoundedCornerShape(50))
        )
    }
}

@Composable
private fun RecipientsStep(
    state: BroadcastUiState,
    groups: List<com.nxthub.wabridge.data.database.dao.GroupWithCount>,
    recipientCount: Int,
    excludedCount: Int,
    onSelectAll: (Boolean) -> Unit,
    onToggleGroup: (Long) -> Unit,
    onChooseContacts: () -> Unit,
    onExclude: () -> Unit,
    onCreateGroup: () -> Unit
) {
    Text("Who should receive this message?", style = MaterialTheme.typography.titleMedium)
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        shape = RoundedCornerShape(20.dp)
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("All contacts", style = MaterialTheme.typography.titleSmall)
                Text("Send to everyone saved in WABridge", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
            Switch(checked = state.selectAll, onCheckedChange = onSelectAll)
        }
    }
    Text("Groups (everyone in a selected group is included)", style = MaterialTheme.typography.titleSmall)
    if (groups.isEmpty()) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(20.dp)) {
            Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("You have no groups yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                OutlinedButton(onClick = onCreateGroup) { Text("Create a group") }
            }
        }
    } else {
        groups.forEach { item ->
            val g = item.group
            val selected = g.id in state.groupIds
            Card(
                modifier = Modifier.fillMaxWidth().clickable { onToggleGroup(g.id) },
                colors = CardDefaults.cardColors(
                    containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
                ),
                shape = RoundedCornerShape(18.dp)
            ) {
                Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = selected, onCheckedChange = { onToggleGroup(g.id) })
                    GroupBadge(g.icon, g.color, 36.dp)
                    Text(g.name, Modifier.weight(1f).padding(start = 12.dp), style = MaterialTheme.typography.titleSmall)
                    Text("${item.memberCount}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
            }
        }
    }
    OutlinedButton(onClick = onChooseContacts, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Filled.Person, null)
        Spacer(Modifier.width(8.dp))
        Text("Choose individual contacts (${state.contactIds.size})")
    }
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(BrandGradient).padding(18.dp)) {
        Column {
            Text("$recipientCount unique recipient${if (recipientCount == 1) "" else "s"}", color = Color.White, style = MaterialTheme.typography.headlineSmall)
            Text(
                "Duplicate numbers across groups are removed automatically." +
                    if (excludedCount > 0) " $excludedCount excluded." else "",
                color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.bodySmall
            )
            Spacer(Modifier.height(10.dp))
            TextButton(onClick = onExclude, enabled = recipientCount + excludedCount > 0) {
                Icon(Icons.Filled.PersonOff, null, tint = Color.White)
                Spacer(Modifier.width(6.dp))
                Text("Exclude contacts", color = Color.White)
            }
        }
    }
}

@Composable
private fun ComposeStep(
    state: BroadcastUiState,
    sampleName: String,
    samplePhone: String,
    sampleGroup: String,
    vm: BroadcastViewModel,
    onTemplates: () -> Unit,
    onSaveTemplate: () -> Unit
) {
    OutlinedTextField(
        value = state.name,
        onValueChange = vm::setName,
        label = { Text("Campaign name") },
        placeholder = { Text("e.g. Festival Greetings") },
        singleLine = true,
        modifier = Modifier.fillMaxWidth(),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        OutlinedButton(onClick = onTemplates, modifier = Modifier.weight(1f)) {
            Icon(Icons.Filled.Description, null, Modifier.size(18.dp))
            Spacer(Modifier.width(6.dp))
            Text("Templates")
        }
        OutlinedButton(onClick = onSaveTemplate, modifier = Modifier.weight(1f)) { Text("Save as template") }
    }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = { vm.wrapSelection("*") }) { Icon(Icons.Filled.FormatBold, "Bold") }
                IconButton(onClick = { vm.wrapSelection("_") }) { Icon(Icons.Filled.FormatItalic, "Italic") }
                IconButton(onClick = { vm.wrapSelection("~") }) { Icon(Icons.Filled.FormatStrikethrough, "Strikethrough") }
                IconButton(onClick = { vm.insertAtCursor("https://") }) { Icon(Icons.Filled.Link, "Insert link") }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(MessageFormatter.SUPPORTED_VARIABLES) { v ->
                    AssistChip(onClick = { vm.insertAtCursor(v) }, label = { Text(v) })
                }
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(2.dp)) {
                items(EMOJIS) { e ->
                    Text(e, fontSize = 24.sp, modifier = Modifier.clickable { vm.insertAtCursor(e) }.padding(horizontal = 6.dp, vertical = 4.dp))
                }
            }
            OutlinedTextField(
                value = state.message,
                onValueChange = vm::setMessage,
                label = { Text("Message") },
                placeholder = { Text("Hello {name}, we have an exciting announcement for you!") },
                minLines = 6,
                maxLines = 14,
                modifier = Modifier.fillMaxWidth()
            )
            Text(
                "${state.message.text.length} characters • {name} {phone} {group} are replaced for each recipient",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
    Text("Preview for $sampleName", style = MaterialTheme.typography.titleSmall)
    MessageBubble(
        MessageFormatter.personalize(state.message.text, sampleName, PhoneUtils.displayFull(samplePhone), sampleGroup),
        Modifier.fillMaxWidth()
    )
}

@Composable
private fun MediaStep(
    attachments: List<AttachmentInfo>,
    busy: Boolean,
    onAdd: () -> Unit,
    onRemove: (String) -> Unit,
    onPreview: (AttachmentInfo) -> Unit
) {
    Text("Attach photos, videos or documents (optional)", style = MaterialTheme.typography.titleMedium)
    Button(onClick = onAdd, enabled = !busy, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Filled.AttachFile, null)
        Spacer(Modifier.width(8.dp))
        Text(if (busy) "Adding…" else "Add files")
    }
    Text(
        "JPG, PNG, WEBP, MP4, PDF, DOC, DOCX and other WhatsApp-supported files. Files are copied into the app " +
            "and shared with WhatsApp through a secure link. WhatsApp decides how many files can be sent at once.",
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    if (attachments.isEmpty()) {
        Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(20.dp)) {
            Text("No files attached.", Modifier.padding(20.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    attachments.forEach { a ->
        Card(
            modifier = Modifier.fillMaxWidth().clickable { onPreview(a) },
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            shape = RoundedCornerShape(18.dp)
        ) {
            Row(Modifier.padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                AttachmentThumb(a, 56.dp)
                Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                    Text(a.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                    Text("${formatSize(a.sizeBytes)} • tap to preview", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                IconButton(onClick = { onRemove(a.path) }) { Icon(Icons.Filled.Close, "Remove file") }
            }
        }
    }
}

@Composable
private fun PreviewStep(
    state: BroadcastUiState,
    recipients: List<com.nxthub.wabridge.domain.model.ResolvedRecipient>,
    matchingCount: Int,
    groups: List<String>,
    excludedNames: List<String>,
    onSaveDraft: () -> Unit
) {
    val first = recipients.firstOrNull()
    Text("Review your campaign", style = MaterialTheme.typography.titleMedium)
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(state.name.ifBlank { "Untitled campaign (name is set automatically)" }, style = MaterialTheme.typography.titleLarge)
            Text("Message preview for ${first?.contact?.name ?: "a recipient"}", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
            MessageBubble(
                MessageFormatter.personalize(
                    state.message.text,
                    first?.contact?.name ?: "Alex",
                    PhoneUtils.displayFull(first?.contact?.whatsappNumber ?: "15551234567"),
                    first?.groupName ?: ""
                ),
                Modifier.fillMaxWidth()
            )
            if (state.attachments.isNotEmpty()) {
                Text("Attachments (${state.attachments.size})", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(state.attachments, key = { it.path }) { AttachmentThumb(it, 72.dp) }
                }
            }
        }
    }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Text("Recipients", style = MaterialTheme.typography.titleSmall)
            Text("${recipients.size} unique recipient${if (recipients.size == 1) "" else "s"}", style = MaterialTheme.typography.headlineSmall, color = MaterialTheme.colorScheme.primary)
            val sources = buildList {
                if (state.selectAll) add("All contacts")
                addAll(groups)
                if (state.contactIds.isNotEmpty()) add("${state.contactIds.size} individually chosen")
            }
            if (sources.isNotEmpty()) Text("From: ${sources.joinToString(", ")}", style = MaterialTheme.typography.bodyMedium)
            if (excludedNames.isNotEmpty()) {
                Text(
                    "Excluded (${excludedNames.size}): ${excludedNames.take(8).joinToString(", ")}" + if (excludedNames.size > 8) "…" else "",
                    style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (matchingCount > recipients.size) {
                Text("${matchingCount - recipients.size} excluded", style = MaterialTheme.typography.bodySmall)
            }
            HorizontalDivider(Modifier.padding(vertical = 4.dp))
            recipients.take(5).forEach { r ->
                Text("${r.contact.name} • ${PhoneUtils.display(r.contact)}", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            if (recipients.size > 5) Text("+ ${recipients.size - 5} more", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    OutlinedButton(onClick = onSaveDraft, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Filled.Drafts, null)
        Spacer(Modifier.width(8.dp))
        Text("Save as draft")
    }
}

@Composable
private fun SendStep(
    state: BroadcastUiState,
    recipientCount: Int,
    whatsappPref: String,
    onStart: () -> Unit,
    onSaveDraft: () -> Unit,
    onPickTime: () -> Unit,
    onSchedule: (Long) -> Unit
) {
    val context = LocalContext.current
    val installed = WhatsAppLauncher.resolvePackage(context, whatsappPref) != null
    Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(BrandGradient).padding(20.dp)) {
        Column {
            Text("Ready to send", color = Color.White, style = MaterialTheme.typography.headlineSmall)
            Text(
                "$recipientCount people will be queued. WABridge opens each WhatsApp chat with the message already filled in.",
                color = Color.White.copy(alpha = 0.92f), style = MaterialTheme.typography.bodyMedium
            )
        }
    }
    if (!installed) {
        Card(colors = CardDefaults.cardColors(containerColor = Color(0xFFFFEFC7)), shape = RoundedCornerShape(18.dp)) {
            Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Filled.Warning, null, tint = Color(0xFF7A5200))
                Text(
                    WhatsAppLauncher.notInstalledMessage(whatsappPref),
                    Modifier.padding(start = 10.dp), color = Color(0xFF4D3300), style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("How it works", style = MaterialTheme.typography.titleSmall)
            Text("1.  Tap Open WhatsApp: the chat opens with the personalised message ready.", style = MaterialTheme.typography.bodyMedium)
            Text("2.  Press Send inside WhatsApp. WhatsApp does not allow apps to send messages silently, so you stay in control.", style = MaterialTheme.typography.bodyMedium)
            Text("3.  Come back and confirm. WABridge jumps to the next person so you can work through the whole group quickly.", style = MaterialTheme.typography.bodyMedium)
            Text("Progress is saved, so you can pause and resume any time.", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    Button(
        onClick = onStart,
        enabled = recipientCount > 0 && !state.busy,
        modifier = Modifier.fillMaxWidth().height(56.dp)
    ) {
        Icon(Icons.AutoMirrored.Filled.Send, null)
        Spacer(Modifier.width(10.dp))
        Text("Start broadcast to $recipientCount", fontSize = 16.sp)
    }
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(20.dp)) {
        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            Text("Or schedule a reminder", style = MaterialTheme.typography.titleSmall)
            Text(
                "WABridge will notify you when it is time to start. It cannot send anything while closed; you will still confirm each message. " +
                    "The reminder may arrive a few minutes late.",
                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            OutlinedButton(onClick = onPickTime, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Schedule, null)
                Spacer(Modifier.width(8.dp))
                Text(state.scheduledAt?.let { formatDateTime(it) } ?: "Pick date and time")
            }
            if (state.scheduledAt != null) {
                Button(onClick = { onSchedule(state.scheduledAt) }, enabled = recipientCount > 0 && !state.busy, modifier = Modifier.fillMaxWidth()) {
                    Text("Schedule reminder")
                }
            }
        }
    }
    OutlinedButton(onClick = onSaveDraft, enabled = !state.busy, modifier = Modifier.fillMaxWidth()) {
        Icon(Icons.Filled.Drafts, null)
        Spacer(Modifier.width(8.dp))
        Text("Save as draft")
    }
}
