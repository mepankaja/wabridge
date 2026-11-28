package com.nxthub.wabridge.presentation.broadcast

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.NavigateBefore
import androidx.compose.material.icons.filled.NavigateNext
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Schedule
import androidx.compose.material.icons.filled.SkipNext
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.nxthub.wabridge.data.database.entities.BroadcastRecipient
import com.nxthub.wabridge.domain.model.CampaignStatus
import com.nxthub.wabridge.domain.model.RecipientStatus
import com.nxthub.wabridge.navigation.Routes
import com.nxthub.wabridge.presentation.components.Avatar
import com.nxthub.wabridge.presentation.components.AttachmentThumb
import com.nxthub.wabridge.presentation.components.CollectMessages
import com.nxthub.wabridge.presentation.components.ConfirmDialog
import com.nxthub.wabridge.presentation.components.LoadingBox
import com.nxthub.wabridge.presentation.components.MessageBubble
import com.nxthub.wabridge.presentation.components.ScreenHeader
import com.nxthub.wabridge.presentation.components.StatusChip
import com.nxthub.wabridge.presentation.theme.BrandGradient
import com.nxthub.wabridge.utils.formatDateTime
import com.nxthub.wabridge.utils.repoViewModel

@Composable
fun QueueScreen(nav: NavHostController, snackbar: SnackbarHostState, campaignId: Long) {
    val vm = repoViewModel(key = "queue_$campaignId") { QueueViewModel(it, campaignId) }
    val stats by vm.campaign.collectAsStateWithLifecycle()
    val recipients by vm.recipients.collectAsStateWithLifecycle()
    val attachments by vm.attachments.collectAsStateWithLifecycle()
    val index by vm.viewIndex.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current

    var showConfirm by remember { mutableStateOf(false) }
    var confirmStop by remember { mutableStateOf(false) }
    var markAnyway by remember { mutableStateOf<BroadcastRecipient?>(null) }

    CollectMessages(vm.messages, snackbar)

    // When the user returns from WhatsApp, ask them to confirm what happened.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && vm.awaiting != null) showConfirm = true
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val s = stats
    if (s == null || recipients.isEmpty() || index < 0) {
        Column(Modifier.fillMaxSize()) {
            ScreenHeader("Campaign", onBack = { nav.popBackStack() })
            if (s != null && recipients.isEmpty()) {
                Text("This campaign has no recipients.", Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                LoadingBox()
            }
        }
        return
    }

    val c = s.campaign
    val current = recipients.getOrNull(index.coerceIn(0, recipients.size - 1)) ?: return
    val nextRecipient = recipients.getOrNull(index + 1)
    val active = c.status == CampaignStatus.IN_PROGRESS || c.status == CampaignStatus.PENDING
    val finished = c.status == CampaignStatus.COMPLETED || c.status == CampaignStatus.STOPPED
    val remaining = s.pending

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(c.name, onBack = { nav.popBackStack() }) {
            StatusChip(c.status, Modifier.padding(end = 12.dp))
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp, vertical = 6.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            // ----- progress -----
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(BrandGradient).padding(18.dp)) {
                Column {
                    Text("Campaign: ${c.name}", color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(4.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        StatNumber("Total", s.total)
                        StatNumber("Completed by you", s.sent)
                        StatNumber("Skipped", s.skipped)
                        StatNumber("Remaining", remaining)
                    }
                    Spacer(Modifier.height(12.dp))
                    LinearProgressIndicator(
                        progress = { if (s.total == 0) 0f else (s.sent + s.skipped).toFloat() / s.total },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)),
                        color = Color.White,
                        trackColor = Color.White.copy(alpha = 0.3f)
                    )
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "\"Completed\" means you confirmed pressing Send. WhatsApp does not report delivery to apps.",
                        color = Color.White.copy(alpha = 0.85f), style = MaterialTheme.typography.bodySmall
                    )
                }
            }

            if (c.status == CampaignStatus.PENDING && c.scheduledAt != null) {
                InfoBanner("Scheduled for ${formatDateTime(c.scheduledAt)}. You can also start right now.", Icons.Filled.Schedule)
            }
            if (c.status == CampaignStatus.PAUSED) {
                InfoBanner("Campaign paused. Resume to keep sending.", Icons.Filled.Pause)
            }

            // ----- current recipient -----
            Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(24.dp)) {
                Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        IconButton(onClick = vm::previous, enabled = index > 0) { Icon(Icons.Filled.NavigateBefore, "Previous recipient") }
                        Text(
                            "Recipient ${index + 1} of ${recipients.size}",
                            Modifier.weight(1f), style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        IconButton(onClick = vm::next, enabled = index < recipients.size - 1) { Icon(Icons.Filled.NavigateNext, "Next recipient") }
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Avatar(current.name, size = 56.dp)
                        Column(Modifier.weight(1f).padding(start = 14.dp)) {
                            Text(current.name, style = MaterialTheme.typography.titleLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            Text("+${current.phone}", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.primary)
                            if (current.groupName.isNotBlank()) {
                                Text(current.groupName, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                        RecipientStatusPill(current.status)
                    }
                    Text("Personalised message", style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary)
                    MessageBubble(vm.personalMessage(current), Modifier.fillMaxWidth())
                    if (attachments.isNotEmpty()) {
                        LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            items(attachments, key = { it.path }) { AttachmentThumb(it, 64.dp) }
                        }
                        Text(
                            "With attachments, WhatsApp may ask you to choose this chat. The message is copied so you can paste it as the caption.",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        TextButton(onClick = { vm.copyMessage(context, current) }) {
                            Icon(Icons.Filled.ContentCopy, null, Modifier.height(16.dp))
                            Spacer(Modifier.width(6.dp))
                            Text("Copy message")
                        }
                        TextButton(onClick = { vm.copyNumber(context, current) }) { Text("Copy number") }
                    }
                    if (nextRecipient != null) {
                        Text(
                            "Next: ${nextRecipient.name} (+${nextRecipient.phone})",
                            style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
                            maxLines = 1, overflow = TextOverflow.Ellipsis
                        )
                    }
                }
            }

            // ----- actions -----
            if (active) {
                Button(
                    onClick = { vm.openWhatsApp(context) },
                    modifier = Modifier.fillMaxWidth().height(56.dp)
                ) {
                    Icon(Icons.AutoMirrored.Filled.Send, null)
                    Spacer(Modifier.width(10.dp))
                    Text("Open WhatsApp", fontSize = 16.sp)
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    FilledTonalButton(
                        onClick = {
                            if (vm.hasOpened(current) || current.status == RecipientStatus.SENT) vm.markSent(context, current, openNext = false)
                            else markAnyway = current
                        },
                        modifier = Modifier.weight(1f)
                    ) {
                        Icon(Icons.Filled.Check, null)
                        Spacer(Modifier.width(6.dp))
                        Text("Mark as Sent")
                    }
                    OutlinedButton(onClick = { vm.skip(context, current, openNext = false) }, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.SkipNext, null)
                        Spacer(Modifier.width(6.dp))
                        Text("Skip")
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(onClick = vm::pause, modifier = Modifier.weight(1f)) {
                        Icon(Icons.Filled.Pause, null)
                        Spacer(Modifier.width(6.dp))
                        Text("Pause")
                    }
                    OutlinedButton(
                        onClick = { confirmStop = true },
                        modifier = Modifier.weight(1f),
                        colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                    ) {
                        Icon(Icons.Filled.Stop, null)
                        Spacer(Modifier.width(6.dp))
                        Text("Stop")
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = vm.autoContinue, onCheckedChange = { vm.autoContinue = it })
                    Text(
                        "After I confirm, open the next chat automatically",
                        style = MaterialTheme.typography.bodySmall
                    )
                }
            } else if (c.status == CampaignStatus.PAUSED) {
                Button(onClick = vm::resume, modifier = Modifier.fillMaxWidth().height(52.dp)) {
                    Icon(Icons.Filled.PlayArrow, null)
                    Spacer(Modifier.width(8.dp))
                    Text("Resume campaign")
                }
                OutlinedButton(
                    onClick = { confirmStop = true },
                    modifier = Modifier.fillMaxWidth(),
                    colors = ButtonDefaults.outlinedButtonColors(contentColor = MaterialTheme.colorScheme.error)
                ) { Text("Stop campaign") }
            } else if (finished) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer), shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                if (c.status == CampaignStatus.COMPLETED) "  Campaign complete" else "  Campaign stopped",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        Text("You confirmed ${s.sent} sent, skipped ${s.skipped}, ${remaining} still pending.")
                        if (s.skipped + remaining > 0) {
                            Button(onClick = vm::retry, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Filled.Refresh, null)
                                Spacer(Modifier.width(8.dp))
                                Text("Retry skipped and pending (${s.skipped + remaining})")
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    // ----- dialogs -----
    val awaiting = vm.awaiting
    if (showConfirm && awaiting != null) {
        AlertDialog(
            onDismissRequest = { showConfirm = false; vm.dismissAwaiting() },
            title = { Text("Did you send it to ${awaiting.name}?") },
            text = {
                Column {
                    Text("Only confirm if you pressed Send in WhatsApp. WABridge cannot see whether the message was delivered.")
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = vm.autoContinue, onCheckedChange = { vm.autoContinue = it })
                        Text("Open the next chat automatically", style = MaterialTheme.typography.bodySmall)
                    }
                }
            },
            confirmButton = {
                Button(onClick = { showConfirm = false; vm.markSent(context, awaiting, openNext = true) }) { Text("Yes, I sent it") }
            },
            dismissButton = {
                Row {
                    TextButton(onClick = { showConfirm = false; vm.dismissAwaiting() }) { Text("Not yet") }
                    TextButton(onClick = { showConfirm = false; vm.skip(context, awaiting, openNext = true) }) { Text("Skip") }
                }
            }
        )
    }
    markAnyway?.let { r ->
        ConfirmDialog(
            title = "Mark ${r.name} as sent?",
            text = "You haven't opened WhatsApp for this person in this session. Only continue if you already sent the message yourself.",
            confirmLabel = "Mark as sent",
            onConfirm = { markAnyway = null; vm.markSent(context, r, openNext = false) },
            onDismiss = { markAnyway = null }
        )
    }
    if (confirmStop) {
        ConfirmDialog(
            title = "Stop this campaign?",
            text = "Remaining recipients stay pending. You can retry them later from History.",
            confirmLabel = "Stop campaign",
            destructive = true,
            onConfirm = { confirmStop = false; vm.stop() },
            onDismiss = { confirmStop = false }
        )
    }
    vm.notInstalled?.let { message ->
        AlertDialog(
            onDismissRequest = { vm.notInstalled = null },
            title = { Text("WhatsApp not available") },
            text = { Text(message) },
            confirmButton = { TextButton(onClick = { vm.notInstalled = null; nav.navigate(Routes.SETTINGS) }) { Text("Open settings") } },
            dismissButton = { TextButton(onClick = { vm.notInstalled = null }) { Text("OK") } }
        )
    }
}

@Composable
private fun StatNumber(label: String, value: Int) {
    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Text("$value", color = Color.White, style = MaterialTheme.typography.headlineSmall)
        Text(label, color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp)
    }
}

@Composable
private fun InfoBanner(text: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer), shape = RoundedCornerShape(16.dp)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.onSecondaryContainer)
            Text(text, Modifier.padding(start = 10.dp), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSecondaryContainer)
        }
    }
}

@Composable
private fun RecipientStatusPill(status: String) {
    val (bg, fg, label) = when (status) {
        RecipientStatus.SENT -> Triple(Color(0xFFD7F0DD), Color(0xFF1B5E20), "Sent ✓")
        RecipientStatus.SKIPPED -> Triple(Color(0xFFFFEFC7), Color(0xFF7A5200), "Skipped")
        else -> Triple(Color(0xFFE6E3EA), Color(0xFF49454F), "Pending")
    }
    Box(Modifier.clip(RoundedCornerShape(50)).background(bg).padding(horizontal = 10.dp, vertical = 4.dp)) {
        Text(label, color = fg, fontSize = 12.sp, style = MaterialTheme.typography.labelLarge)
    }
}
