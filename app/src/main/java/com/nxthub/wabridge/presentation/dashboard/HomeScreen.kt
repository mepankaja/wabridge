package com.nxthub.wabridge.presentation.dashboard

import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.width
import com.nxthub.wabridge.presentation.components.AppLogo
import com.nxthub.wabridge.presentation.components.GlassCard
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Campaign
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.Send
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import com.nxthub.wabridge.data.repository.Repository
import com.nxthub.wabridge.navigation.Routes
import com.nxthub.wabridge.navigation.navigateTab
import com.nxthub.wabridge.presentation.components.EmptyState
import com.nxthub.wabridge.presentation.components.StatusChip
import com.nxthub.wabridge.presentation.theme.BrandGradient
import com.nxthub.wabridge.utils.asState
import com.nxthub.wabridge.utils.formatDate
import com.nxthub.wabridge.utils.repoViewModel

class HomeViewModel(repo: Repository) : ViewModel() {
    val contacts = repo.contactCount.asState(viewModelScope, 0)
    val groups = repo.groupCount.asState(viewModelScope, 0)
    val campaigns = repo.campaignCount.asState(viewModelScope, 0)
    val sent = repo.sentTotal.asState(viewModelScope, 0)
    val recent = repo.recentCampaigns.asState(viewModelScope, null as List<com.nxthub.wabridge.data.database.dao.CampaignWithStats>?)
}

@Composable
fun HomeScreen(nav: NavHostController) {
    val vm = repoViewModel { HomeViewModel(it) }
    val contacts by vm.contacts.collectAsStateWithLifecycle()
    val groups by vm.groups.collectAsStateWithLifecycle()
    val campaigns by vm.campaigns.collectAsStateWithLifecycle()
    val sent by vm.sent.collectAsStateWithLifecycle()
    val recent by vm.recent.collectAsStateWithLifecycle()

    LazyColumn(
        modifier = Modifier.fillMaxWidth(),
        contentPadding = androidx.compose.foundation.layout.PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        item {
            Box(
                Modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(BrandGradient)
                    .border(1.dp, Brush.linearGradient(listOf(Color.White.copy(alpha = 0.7f), Color.White.copy(alpha = 0.1f))), RoundedCornerShape(28.dp))
                    .padding(22.dp)
            ) {
                Column {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        AppLogo(56.dp)
                        Spacer(Modifier.width(14.dp))
                        Column(Modifier.weight(1f)) {
                            Text("Welcome to WABridge", style = MaterialTheme.typography.headlineSmall, color = Color.White)
                            Spacer(Modifier.height(6.dp))
                            Text(
                                "Organise contacts, build groups and work through your WhatsApp broadcasts step by step.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = Color.White.copy(alpha = 0.9f)
                            )
                        }
                        IconButton(onClick = { nav.navigate(Routes.SETTINGS) }) {
                            Icon(Icons.Filled.Settings, contentDescription = "Settings", tint = Color.White)
                        }
                    }
                }
            }
        }
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatCard("Total Contacts", contacts, Icons.Filled.Contacts, Modifier.weight(1f))
                    StatCard("Total Groups", groups, Icons.Filled.Groups, Modifier.weight(1f))
                }
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    StatCard("Total Campaigns", campaigns, Icons.Filled.Campaign, Modifier.weight(1f))
                    StatCard("Messages Initiated", sent, Icons.Filled.Send, Modifier.weight(1f))
                }
            }
        }
        item {
            Column {
                Text("Quick actions", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(10.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    QuickAction("Add Contact", Icons.Filled.PersonAdd, Modifier.weight(1f)) { nav.navigate(Routes.contactEdit(null)) }
                    QuickAction("Create Group", Icons.Filled.GroupAdd, Modifier.weight(1f)) { nav.navigate(Routes.groupEdit(null)) }
                }
                Spacer(Modifier.height(12.dp))
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                    QuickAction("Import Contacts", Icons.Filled.FileUpload, Modifier.weight(1f)) { nav.navigate(Routes.IMPORT) }
                    QuickAction("New Broadcast", Icons.Filled.Add, Modifier.weight(1f)) { nav.navigateTab(Routes.BROADCAST) }
                }
                Spacer(Modifier.height(12.dp))
                QuickAction("Message Templates", Icons.Filled.Description, Modifier.fillMaxWidth()) { nav.navigate(Routes.TEMPLATES) }
            }
        }
        item {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text("Recent broadcasts", style = MaterialTheme.typography.titleMedium, modifier = Modifier.weight(1f))
                TextButton(onClick = { nav.navigateTab(Routes.HISTORY) }) { Text("See all") }
            }
        }
        val list = recent
        if (list != null && list.isEmpty()) {
            item {
                GlassCard(
                    tint = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(24.dp)
                ) {
                    EmptyState(
                        icon = Icons.Filled.Campaign,
                        title = "No broadcasts yet",
                        message = "Create your first campaign and it will show up here.",
                        modifier = Modifier.height(300.dp),
                        actionLabel = "New Broadcast",
                        onAction = { nav.navigateTab(Routes.BROADCAST) }
                    )
                }
            }
        } else if (list != null) {
            items(list, key = { it.campaign.id }) { item ->
                val c = item.campaign
                GlassCard(
                    modifier = Modifier.fillMaxWidth().clickable {
                        if (c.status == "DRAFT") nav.navigate(Routes.draft(c.id)) else nav.navigate(Routes.queue(c.id))
                    },
                    tint = MaterialTheme.colorScheme.surface,
                    shape = RoundedCornerShape(20.dp)
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text(
                                c.name,
                                style = MaterialTheme.typography.titleMedium,
                                modifier = Modifier.weight(1f),
                                maxLines = 1
                            )
                            StatusChip(c.status)
                        }
                        Spacer(Modifier.height(6.dp))
                        Text(
                            "${formatDate(c.createdAt)}  •  ${item.total} recipients",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }
    }
}

@Composable
private fun StatCard(label: String, value: Int, icon: ImageVector, modifier: Modifier = Modifier) {
    GlassCard(
        modifier = modifier,
        tint = MaterialTheme.colorScheme.surface,
        shape = RoundedCornerShape(20.dp)
    ) {
        Column(Modifier.padding(16.dp)) {
            Box(
                Modifier.size(36.dp).clip(CircleShape).background(MaterialTheme.colorScheme.primaryContainer),
                contentAlignment = Alignment.Center
            ) { Icon(icon, null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(20.dp)) }
            Spacer(Modifier.height(10.dp))
            Text(value.toString(), style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
            Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

@Composable
private fun QuickAction(label: String, icon: ImageVector, modifier: Modifier = Modifier, onClick: () -> Unit) {
    GlassCard(
        modifier = modifier.clickable(onClick = onClick),
        tint = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
        shape = RoundedCornerShape(20.dp)
    ) {
        Row(Modifier.padding(horizontal = 14.dp, vertical = 16.dp), verticalAlignment = Alignment.CenterVertically) {
            Icon(icon, null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.size(10.dp))
            Text(label, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onPrimaryContainer)
        }
    }
}
