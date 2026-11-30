package com.nxthub.wabridge.presentation.broadcast

import android.content.Intent
import android.provider.Settings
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Pause
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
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
import com.nxthub.wabridge.autosend.AutoSendController
import com.nxthub.wabridge.domain.model.CampaignStatus
import com.nxthub.wabridge.domain.model.RecipientStatus
import com.nxthub.wabridge.navigation.Routes
import com.nxthub.wabridge.presentation.components.Avatar
import com.nxthub.wabridge.presentation.components.CollectMessages
import com.nxthub.wabridge.presentation.components.ConfirmDialog
import com.nxthub.wabridge.presentation.components.LoadingBox
import com.nxthub.wabridge.presentation.components.ScreenHeader
import com.nxthub.wabridge.presentation.components.StatusChip
import com.nxthub.wabridge.presentation.theme.BrandGradient
import com.nxthub.wabridge.utils.repoViewModel

@Composable
fun QueueScreen(nav: NavHostController, snackbar: SnackbarHostState, campaignId: Long) {
    val vm = repoViewModel(key = "queue_$campaignId") { QueueViewModel(it, campaignId) }
    val stats by vm.campaign.collectAsStateWithLifecycle()
    val recipients by vm.recipients.collectAsStateWithLifecycle()
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    var confirmStop by remember { mutableStateOf(false) }

    CollectMessages(vm.messages, snackbar)

    // Start automatically when the broadcast was just launched.
    LaunchedEffect(stats != null, recipients.isNotEmpty()) {
        if (stats != null && recipients.isNotEmpty() && AutoSendController.consumeAutoStart(campaignId)) {
            vm.startSending(context)
        }
    }
    // Coming back from the accessibility settings after enabling auto-send.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME && vm.needsAccessibility && AutoSendController.isEnabled) {
                vm.needsAccessibility = false
                vm.startSending(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val s = stats
    if (s == null || recipients.isEmpty()) {
        Column(Modifier.fillMaxSize()) {
            ScreenHeader("Broadcast", onBack = { nav.popBackStack() })
            if (s != null) Text("This campaign has no recipients.", Modifier.padding(24.dp), color = MaterialTheme.colorScheme.onSurfaceVariant)
            else LoadingBox()
        }
        return
    }

    val c = s.campaign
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
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(24.dp)).background(BrandGradient).padding(18.dp)) {
                Column {
                    Text(
                        if (vm.running) "Sending to ${vm.currentName ?: "…"}" else "Broadcast",
                        color = Color.White, style = MaterialTheme.typography.titleMedium
                    )
                    Spacer(Modifier.height(8.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                        StatNumber("Total", s.total)
                        StatNumber("Sent", s.sent)
                        StatNumber("Failed", s.skipped)
                        StatNumber("Remaining", remaining)
                    }
                    Spacer(Modifier.height(12.dp))
                    LinearProgressIndicator(
                        progress = { if (s.total == 0) 0f else (s.sent + s.skipped).toFloat() / s.total },
                        modifier = Modifier.fillMaxWidth().height(8.dp).clip(RoundedCornerShape(50)),
                        color = Color.White,
                        trackColor = Color.White.copy(alpha = 0.3f)
                    )
                    if (vm.running) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Keep your phone unlocked. WABridge will return here when it is done.",
                            color = Color.White.copy(alpha = 0.9f), style = MaterialTheme.typography.bodySmall
                        )
                    }
                }
            }

            if (vm.running) {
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
            } else if (c.status == CampaignStatus.COMPLETED || c.status == CampaignStatus.STOPPED) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer), shape = RoundedCornerShape(20.dp)) {
                    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                            Text(
                                if (c.status == CampaignStatus.COMPLETED) "  Broadcast complete" else "  Broadcast stopped",
                                style = MaterialTheme.typography.titleMedium
                            )
                        }
                        Text("${s.sent} sent, ${s.skipped} failed, $remaining not attempted.")
                        if (s.skipped + remaining > 0) {
                            Button(onClick = { vm.retry(context) }, modifier = Modifier.fillMaxWidth()) {
                                Icon(Icons.Filled.Refresh, null)
                                Spacer(Modifier.width(8.dp))
                                Text("Retry failed (${s.skipped + remaining})")
                            }
                        }
                    }
                }
            } else {
                Button(onClick = { vm.startSending(context) }, modifier = Modifier.fillMaxWidth().height(56.dp)) {
                    Icon(if (c.status == CampaignStatus.PAUSED) Icons.Filled.PlayArrow else Icons.AutoMirrored.Filled.Send, null)
                    Spacer(Modifier.width(10.dp))
                    Text(if (c.status == CampaignStatus.PAUSED) "Resume sending" else "Start sending", fontSize = 16.sp)
                }
            }

            if (vm.errorText.isNotEmpty()) {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer), shape = RoundedCornerShape(16.dp)) {
                    Column(Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(vm.errorText, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onErrorContainer)
                        OutlinedButton(onClick = { vm.copyDebug(context) }, modifier = Modifier.fillMaxWidth()) {
                            Text("Copy debug info")
                        }
                    }
                }
            }
            TextButton(onClick = { vm.captureScreen(context) }) {
                Text("Debug: capture WhatsApp screen (6 s)")
            }

            recipients.forEach { r ->
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface), shape = RoundedCornerShape(16.dp)) {
                    Row(Modifier.fillMaxWidth().padding(10.dp), verticalAlignment = Alignment.CenterVertically) {
                        Avatar(r.name, size = 40.dp)
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(r.name, maxLines = 1, overflow = TextOverflow.Ellipsis, style = MaterialTheme.typography.titleSmall)
                            Text("+${r.phone}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        RecipientStatusPill(r.status, active = vm.running && vm.currentName == r.name)
                    }
                }
            }
            Spacer(Modifier.height(16.dp))
        }
    }

    if (confirmStop) {
        ConfirmDialog(
            title = "Stop this broadcast?",
            text = "People who were not reached yet stay pending. You can retry them later.",
            confirmLabel = "Stop",
            destructive = true,
            onConfirm = { confirmStop = false; vm.stop() },
            onDismiss = { confirmStop = false }
        )
    }
    if (vm.needsAccessibility) {
        AlertDialog(
            onDismissRequest = { vm.needsAccessibility = false },
            title = { Text("Turn on auto-send") },
            text = {
                Text(
                    "To send messages without tapping Send each time, enable \"WABridge auto-send\" in Accessibility settings " +
                        "(under Installed or Downloaded apps), then come back. It only acts inside WhatsApp.\n\n" +
                        "Note: WhatsApp can restrict accounts that send many messages automatically, so keep groups small and use only people who expect your messages."
                )
            },
            confirmButton = {
                Button(onClick = { context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) }) { Text("Open settings") }
            },
            dismissButton = { TextButton(onClick = { vm.needsAccessibility = false }) { Text("Cancel") } }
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
private fun RecipientStatusPill(status: String, active: Boolean) {
    val (bg, fg, label) = when {
        active -> Triple(Color(0xFFD6E4FF), Color(0xFF1A3C7A), "Sending…")
        status == RecipientStatus.SENT -> Triple(Color(0xFFD7F0DD), Color(0xFF1B5E20), "Sent ✓")
        status == RecipientStatus.SKIPPED -> Triple(Color(0xFFFFE0DC), Color(0xFF8C1D18), "Failed")
        else -> Triple(Color(0xFFE6E3EA), Color(0xFF49454F), "Pending")
    }
    Box(Modifier.clip(RoundedCornerShape(50)).background(bg).padding(horizontal = 10.dp, vertical = 4.dp)) {
        Text(label, color = fg, fontSize = 12.sp, style = MaterialTheme.typography.labelLarge)
    }
}
