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
    val groups by vm.groupsWithCount.collectAsStateWithLifecycle()
    val templates by vm.templates.collectAsStateWithLifecycle()
    val context = LocalContext.current

    var showTemplates by remember { mutableStateOf(false) }
    var pendingSchedule by remember { mutableStateOf<Long?>(null) }

    CollectMessages(vm.messages, snackbar)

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
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            Text("Choose groups", style = MaterialTheme.typography.titleMedium)
            if (groups.isEmpty()) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text("You have no groups yet.", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        OutlinedButton(onClick = { nav.navigate(Routes.groupEdit(null)) }) { Text("Create a group") }
                    }
                }
            } else {
                groups.forEach { item ->
                    val g = item.group
                    val selected = g.id in state.groupIds
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable { vm.toggleGroup(g.id) },
                        colors = CardDefaults.cardColors(
                            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer else MaterialTheme.colorScheme.surface
                        ),
                        shape = RoundedCornerShape(18.dp)
                    ) {
                        Row(Modifier.padding(horizontal = 12.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(checked = selected, onCheckedChange = { vm.toggleGroup(g.id) })
                            GroupBadge(g.icon, g.color, 36.dp)
                            Text(g.name, Modifier.weight(1f).padding(start = 12.dp), style = MaterialTheme.typography.titleSmall)
                            Text("${item.memberCount}", color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                }
            }

            Text("Message", style = MaterialTheme.typography.titleMedium)
            OutlinedButton(onClick = { showTemplates = true }, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.Description, null, Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("Use a template")
            }
            LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                items(MessageFormatter.SUPPORTED_VARIABLES) { v ->
                    AssistChip(onClick = { vm.insertAtCursor(v) }, label = { Text(v) })
                }
            }
            OutlinedTextField(
                value = state.message,
                onValueChange = vm::setMessage,
                label = { Text("Message") },
                placeholder = { Text("Hello {name}, we have an exciting announcement for you!") },
                minLines = 5,
                maxLines = 12,
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences)
            )

            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(18.dp)) {
                Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text("Send as forwarded", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Your other WhatsApp (e.g. WhatsApp Business) sends the message to this one, then it is forwarded to each person so WhatsApp shows \"Forwarded\". {name} is not personalized.",
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(checked = state.forward, onCheckedChange = vm::setForward)
                    }
                    if (state.forward) {
                        if (!com.nxthub.wabridge.autosend.ForwardPrefs.isReady(context)) {
                            OutlinedButton(onClick = { nav.navigate(Routes.SETTINGS) }, modifier = Modifier.fillMaxWidth()) {
                                Text("Set the two WhatsApp numbers in Settings")
                            }
                        } else {
                            Text("Needs WhatsApp and WhatsApp Business installed (numbers saved in Settings).", style = MaterialTheme.typography.bodySmall)
                        }
                    }
                }
            }

            Button(
                onClick = {
                    when {
                        recipients.isEmpty() -> vm.notify("Choose at least one group.")
                        state.message.text.isBlank() -> vm.notify("Write a message first.")
                        else -> vm.start { id -> nav.navigate(Routes.queue(id)) { popUpTo(Routes.HOME) } }
                    }
                },
                enabled = !state.busy,
                modifier = Modifier.fillMaxWidth().height(56.dp)
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, null)
                Spacer(Modifier.width(10.dp))
                Text("Send to ${recipients.size} ${if (recipients.size == 1) "person" else "people"}", fontSize = 16.sp)
            }
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedButton(
                    onClick = {
                        pickDateTime(context) { at ->
                            val needsPermission = Build.VERSION.SDK_INT >= 33 &&
                                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) !=
                                PackageManager.PERMISSION_GRANTED
                            if (recipients.isEmpty() || state.message.text.isBlank()) {
                                vm.notify("Choose a group and write a message first.")
                            } else if (needsPermission) {
                                pendingSchedule = at
                                notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
                            } else {
                                vm.schedule(at) { nav.navigate(Routes.HISTORY) { popUpTo(Routes.HOME) } }
                            }
                        }
                    },
                    enabled = !state.busy,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.Schedule, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Remind me later")
                }
                OutlinedButton(
                    onClick = { vm.saveDraft { if (draftId != null) nav.popBackStack() } },
                    enabled = !state.busy,
                    modifier = Modifier.weight(1f)
                ) {
                    Icon(Icons.Filled.Drafts, null)
                    Spacer(Modifier.width(6.dp))
                    Text("Save draft")
                }
            }
            Spacer(Modifier.height(12.dp))
        }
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
}
