package com.nxthub.wabridge.presentation.history

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import com.nxthub.wabridge.data.database.dao.CampaignWithStats
import com.nxthub.wabridge.data.repository.Repository
import com.nxthub.wabridge.domain.model.CampaignStatus
import com.nxthub.wabridge.navigation.Routes
import com.nxthub.wabridge.navigation.navigateTab
import com.nxthub.wabridge.presentation.components.CollectMessages
import com.nxthub.wabridge.presentation.components.ConfirmDialog
import com.nxthub.wabridge.presentation.components.EmptyState
import com.nxthub.wabridge.presentation.components.LoadingBox
import com.nxthub.wabridge.presentation.components.ScreenHeader
import com.nxthub.wabridge.presentation.components.StatusChip
import com.nxthub.wabridge.utils.asState
import com.nxthub.wabridge.utils.formatDateTime
import com.nxthub.wabridge.utils.repoViewModel
import com.nxthub.wabridge.work.CampaignScheduler
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.launch

class HistoryViewModel(private val repo: Repository) : ViewModel() {
    val statusFilter = MutableStateFlow<String?>(null)

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages

    val campaigns = combine(repo.campaigns, statusFilter) { list, filter ->
        val result: List<CampaignWithStats> = if (filter == null) list else list.filter { it.campaign.status == filter }
        result
    }.asState(viewModelScope, null as List<CampaignWithStats>?)

    fun delete(id: Long) {
        viewModelScope.launch {
            CampaignScheduler.cancel(repo.appContext, id)
            repo.deleteCampaign(id)
            _messages.tryEmit("Campaign deleted")
        }
    }

    fun retry(id: Long, onReady: () -> Unit) {
        viewModelScope.launch {
            repo.retryCampaign(id)
            onReady()
        }
    }
}

private val FILTERS = listOf(
    CampaignStatus.DRAFT, CampaignStatus.PENDING, CampaignStatus.IN_PROGRESS,
    CampaignStatus.PAUSED, CampaignStatus.COMPLETED, CampaignStatus.STOPPED
)

@Composable
fun HistoryScreen(nav: NavHostController, snackbar: SnackbarHostState) {
    val vm = repoViewModel { HistoryViewModel(it) }
    val campaigns by vm.campaigns.collectAsStateWithLifecycle()
    val filter by vm.statusFilter.collectAsStateWithLifecycle()
    var deleteTarget by remember { mutableStateOf<CampaignWithStats?>(null) }

    CollectMessages(vm.messages, snackbar)

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("History")
        LazyRow(
            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 4.dp),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            item { FilterChip(selected = filter == null, onClick = { vm.statusFilter.value = null }, label = { Text("All") }) }
            items(FILTERS) { status ->
                FilterChip(
                    selected = filter == status,
                    onClick = { vm.statusFilter.value = if (filter == status) null else status },
                    label = { Text(CampaignStatus.label(status)) }
                )
            }
        }
        val list = campaigns
        when {
            list == null -> LoadingBox()
            list.isEmpty() -> EmptyState(
                icon = Icons.Filled.History,
                title = if (filter == null) "No campaigns yet" else "Nothing here",
                message = if (filter == null) "Your broadcast campaigns and their progress will appear here."
                else "No campaigns have this status.",
                actionLabel = if (filter == null) "New broadcast" else null,
                onAction = if (filter == null) ({ nav.navigateTab(Routes.BROADCAST) }) else null
            )
            else -> LazyColumn(
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 24.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(list, key = { it.campaign.id }) { item ->
                    val c = item.campaign
                    val isDraft = c.status == CampaignStatus.DRAFT
                    val openCampaign: () -> Unit = {
                        if (isDraft) {
                            nav.navigate(Routes.draft(c.id))
                        } else {
                            nav.navigate(Routes.queue(c.id))
                        }
                    }
                    val reminder = c.scheduledAt?.let { "  •  reminder ${formatDateTime(it)}" } ?: ""
                    Card(
                        modifier = Modifier.fillMaxWidth().clickable { openCampaign() },
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                        elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                        shape = RoundedCornerShape(22.dp)
                    ) {
                        Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(c.name, Modifier.weight(1f), style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                StatusChip(c.status)
                            }
                            Text(
                                formatDateTime(c.createdAt) + reminder,
                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            if (c.groupNames.isNotBlank()) {
                                Text("To: ${c.groupNames}", style = MaterialTheme.typography.bodySmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            }
                            if (c.message.isNotBlank()) {
                                Text(
                                    c.message, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                    style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (!isDraft) {
                                LinearProgressIndicator(
                                    progress = { if (item.total == 0) 0f else (item.sent + item.skipped).toFloat() / item.total },
                                    modifier = Modifier.fillMaxWidth().height(6.dp)
                                )
                                Text(
                                    "${item.total} recipients  •  ${item.sent} confirmed sent  •  ${item.skipped} skipped  •  ${item.pending} pending",
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                            if (item.attachmentCount > 0) {
                                Row(verticalAlignment = Alignment.CenterVertically) {
                                    Icon(Icons.Filled.AttachFile, null, Modifier.height(16.dp))
                                    Text(
                                        "${item.attachmentCount} attachment${if (item.attachmentCount == 1) "" else "s"}",
                                        style = MaterialTheme.typography.bodySmall
                                    )
                                }
                            }
                            Row(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                                Button(onClick = { openCampaign() }, modifier = Modifier.weight(1f)) {
                                    Text(if (isDraft) "Continue editing" else "Open progress")
                                }
                                if (!isDraft && item.skipped + item.pending > 0 && c.status != CampaignStatus.IN_PROGRESS) {
                                    OutlinedButton(onClick = { vm.retry(c.id) { nav.navigate(Routes.queue(c.id)) } }) {
                                        Icon(Icons.Filled.Refresh, null)
                                        Spacer(Modifier.height(0.dp))
                                        Text(" Retry")
                                    }
                                }
                                IconButton(onClick = { deleteTarget = item }) { Icon(Icons.Filled.Delete, "Delete campaign") }
                            }
                        }
                    }
                }
            }
        }
    }

    deleteTarget?.let { item ->
        ConfirmDialog(
            title = "Delete campaign?",
            text = "\"${item.campaign.name}\" and its progress will be removed from this device. This does not unsend anything.",
            confirmLabel = "Delete",
            destructive = true,
            onConfirm = { deleteTarget = null; vm.delete(item.campaign.id) },
            onDismiss = { deleteTarget = null }
        )
    }
}
