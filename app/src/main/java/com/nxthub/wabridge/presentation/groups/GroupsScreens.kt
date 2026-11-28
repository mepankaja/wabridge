package com.nxthub.wabridge.presentation.groups

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.Groups
import androidx.compose.material.icons.filled.PersonAdd
import androidx.compose.material.icons.filled.PersonRemove
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.SwapHoriz
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.text.KeyboardOptions
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.nxthub.wabridge.data.repository.GROUP_COLORS
import com.nxthub.wabridge.navigation.Routes
import com.nxthub.wabridge.presentation.components.Avatar
import com.nxthub.wabridge.presentation.components.CollectMessages
import com.nxthub.wabridge.presentation.components.ConfirmDialog
import com.nxthub.wabridge.presentation.components.EmptyState
import com.nxthub.wabridge.presentation.components.GroupStyle
import com.nxthub.wabridge.presentation.components.LoadingBox
import com.nxthub.wabridge.presentation.components.ScreenHeader
import com.nxthub.wabridge.presentation.components.SearchField
import com.nxthub.wabridge.utils.PhoneUtils
import com.nxthub.wabridge.utils.formatDate
import com.nxthub.wabridge.utils.repoViewModel
import kotlinx.coroutines.launch

@Composable
fun GroupsScreen(nav: NavHostController) {
    val vm = repoViewModel { GroupsViewModel(it) }
    val groups by vm.groups.collectAsStateWithLifecycle()

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            ScreenHeader("Groups")
            val list = groups
            when {
                list == null -> LoadingBox()
                list.isEmpty() -> EmptyState(
                    icon = Icons.Filled.Groups,
                    title = "No groups yet",
                    message = "Create groups such as Family, Customers or Team, then pick one or several when you broadcast.",
                    actionLabel = "Create group",
                    onAction = { nav.navigate(Routes.groupEdit(null)) }
                )
                else -> LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(list, key = { it.group.id }) { item ->
                        val g = item.group
                        Card(
                            modifier = Modifier.fillMaxWidth().clickable { nav.navigate(Routes.groupDetail(g.id)) },
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            elevation = CardDefaults.cardElevation(defaultElevation = 2.dp),
                            shape = RoundedCornerShape(22.dp)
                        ) {
                            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                GroupBadge(g.icon, g.color)
                                Column(Modifier.weight(1f).padding(horizontal = 14.dp)) {
                                    Text(g.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    if (g.description.isNotBlank()) {
                                        Text(
                                            g.description,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                                Text(
                                    "${item.memberCount}",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = Color(g.color)
                                )
                            }
                        }
                    }
                }
            }
        }
        ExtendedFloatingActionButton(
            onClick = { nav.navigate(Routes.groupEdit(null)) },
            icon = { Icon(Icons.Filled.Add, null) },
            text = { Text("New group") },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
        )
    }
}

@Composable
fun GroupBadge(icon: String, color: Int, size: androidx.compose.ui.unit.Dp = 48.dp) {
    Box(
        Modifier.size(size).clip(CircleShape).background(Color(color).copy(alpha = 0.16f)),
        contentAlignment = Alignment.Center
    ) {
        Icon(GroupStyle.icon(icon), contentDescription = null, tint = Color(color), modifier = Modifier.size(size * 0.5f))
    }
}

@Composable
fun GroupEditScreen(nav: NavHostController, groupId: Long) {
    val id = groupId.takeIf { it > 0 }
    val vm = repoViewModel(key = "group_edit_$groupId") { GroupEditViewModel(it, id) }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(if (id == null) "Create group" else "Edit group", onBack = { nav.popBackStack() })
        if (!vm.loaded) {
            LoadingBox()
            return@Column
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp)
        ) {
            OutlinedTextField(
                value = vm.name,
                onValueChange = { vm.name = it; vm.error = null },
                label = { Text("Group name *") },
                singleLine = true,
                isError = vm.error != null,
                supportingText = { vm.error?.let { Text(it) } },
                modifier = Modifier.fillMaxWidth(),
                keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words)
            )
            OutlinedTextField(
                value = vm.description,
                onValueChange = { vm.description = it },
                label = { Text("Description (optional)") },
                minLines = 2,
                maxLines = 4,
                modifier = Modifier.fillMaxWidth()
            )
            Text("Icon", style = MaterialTheme.typography.titleMedium)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(GroupStyle.icons.keys.toList()) { key ->
                    val selected = key == vm.icon
                    Box(
                        Modifier.size(52.dp).clip(CircleShape)
                            .background(if (selected) Color(vm.color).copy(alpha = 0.25f) else MaterialTheme.colorScheme.surfaceVariant)
                            .clickable { vm.icon = key },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(GroupStyle.icon(key), null, tint = if (selected) Color(vm.color) else MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
            }
            Text("Colour", style = MaterialTheme.typography.titleMedium)
            LazyRow(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                items(GROUP_COLORS) { c ->
                    Box(
                        Modifier.size(44.dp).clip(CircleShape).background(Color(c)).clickable { vm.color = c },
                        contentAlignment = Alignment.Center
                    ) {
                        if (c == vm.color) Icon(Icons.Filled.Check, null, tint = Color.White)
                    }
                }
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                GroupBadge(vm.icon, vm.color)
                Text(
                    vm.name.ifBlank { "Group preview" },
                    modifier = Modifier.padding(start = 12.dp),
                    style = MaterialTheme.typography.titleMedium
                )
            }
        }
        Button(
            onClick = {
                vm.save { savedId ->
                    if (id == null) {
                        nav.popBackStack()
                        nav.navigate(Routes.groupDetail(savedId))
                    } else {
                        nav.popBackStack()
                    }
                }
            },
            modifier = Modifier.fillMaxWidth().padding(16.dp)
        ) { Text(if (id == null) "Create group" else "Save changes") }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GroupDetailScreen(nav: NavHostController, snackbar: SnackbarHostState, groupId: Long) {
    val vm = repoViewModel(key = "group_detail_$groupId") { GroupDetailViewModel(it, groupId) }
    val groupItem by vm.group.collectAsStateWithLifecycle()
    val members by vm.members.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val others by vm.otherGroups.collectAsStateWithLifecycle()
    val selecting = selected.isNotEmpty()

    var confirmDeleteGroup by remember { mutableStateOf(false) }
    var confirmRemove by remember { mutableStateOf(false) }
    var showMove by remember { mutableStateOf(false) }
    var everLoaded by remember { mutableStateOf(false) }

    CollectMessages(vm.messages, snackbar)
    LaunchedEffect(groupItem) {
        if (groupItem != null) everLoaded = true
        else if (everLoaded) nav.popBackStack()
    }

    val g = groupItem?.group
    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            if (selecting) {
                ScreenHeader("${selected.size} selected", onBack = { vm.clearSelection() }) {
                    IconButton(onClick = { vm.selectAll() }) { Icon(Icons.Filled.SelectAll, "Select all") }
                    IconButton(onClick = { showMove = true }) { Icon(Icons.Filled.SwapHoriz, "Move to another group") }
                    IconButton(onClick = { confirmRemove = true }) { Icon(Icons.Filled.PersonRemove, "Remove from group") }
                }
            } else {
                ScreenHeader(g?.name ?: "Group", onBack = { nav.popBackStack() }) {
                    IconButton(onClick = { nav.navigate(Routes.groupEdit(groupId)) }) { Icon(Icons.Filled.Edit, "Edit group") }
                    IconButton(onClick = { confirmDeleteGroup = true }) { Icon(Icons.Filled.Delete, "Delete group") }
                }
            }
            if (g == null) {
                LoadingBox()
            } else {
                Row(Modifier.padding(horizontal = 16.dp, vertical = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    GroupBadge(g.icon, g.color, 56.dp)
                    Column(Modifier.padding(start = 14.dp)) {
                        Text("${groupItem?.memberCount ?: 0} members", style = MaterialTheme.typography.titleMedium)
                        if (g.description.isNotBlank()) {
                            Text(g.description, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                        Text(
                            "Created ${formatDate(g.createdAt)}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                SearchField(query, { vm.query.value = it }, "Search members", Modifier.padding(horizontal = 16.dp, vertical = 6.dp))
                val list = members
                when {
                    list == null -> LoadingBox()
                    list.isEmpty() -> EmptyState(
                        icon = Icons.Filled.Groups,
                        title = if (query.isBlank()) "No members yet" else "No matches",
                        message = if (query.isBlank()) "Add contacts to this group to include them in broadcasts." else "No members match your search.",
                        actionLabel = if (query.isBlank()) "Add members" else null,
                        onAction = if (query.isBlank()) ({ nav.navigate(Routes.groupAdd(groupId)) }) else null
                    )
                    else -> LazyColumn(
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        items(list, key = { it.id }) { c ->
                            val isSelected = c.id in selected
                            Card(
                                modifier = Modifier.fillMaxWidth().combinedClickable(
                                    onClick = { if (selecting) vm.toggle(c.id) },
                                    onLongClick = { vm.toggle(c.id) }
                                ),
                                colors = CardDefaults.cardColors(
                                    containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                    else MaterialTheme.colorScheme.surface
                                ),
                                shape = RoundedCornerShape(16.dp)
                            ) {
                                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                    if (selecting) Checkbox(checked = isSelected, onCheckedChange = { vm.toggle(c.id) })
                                    else Avatar(c.name, size = 40.dp)
                                    Column(Modifier.padding(start = 12.dp)) {
                                        Text(c.name, style = MaterialTheme.typography.titleSmall)
                                        Text(
                                            PhoneUtils.display(c),
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (!selecting && g != null) {
            ExtendedFloatingActionButton(
                onClick = { nav.navigate(Routes.groupAdd(groupId)) },
                icon = { Icon(Icons.Filled.PersonAdd, null) },
                text = { Text("Add members") },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
            )
        }
    }

    if (confirmDeleteGroup) {
        ConfirmDialog(
            title = "Delete group?",
            text = "\"${g?.name ?: "This group"}\" will be deleted. Its contacts will NOT be deleted; they stay in your contact list and in other groups.",
            confirmLabel = "Delete group",
            destructive = true,
            onConfirm = { confirmDeleteGroup = false; vm.deleteGroup { } },
            onDismiss = { confirmDeleteGroup = false }
        )
    }
    if (confirmRemove) {
        ConfirmDialog(
            title = "Remove ${selected.size} from group?",
            text = "The contacts stay in your contact list; they are only removed from this group.",
            confirmLabel = "Remove",
            onConfirm = { confirmRemove = false; vm.removeSelected() },
            onDismiss = { confirmRemove = false }
        )
    }
    if (showMove) {
        AlertDialog(
            onDismissRequest = { showMove = false },
            title = { Text("Move to group") },
            text = {
                if (others.isEmpty()) Text("There are no other groups yet. Create another group first.")
                else LazyColumn {
                    items(others, key = { it.id }) { target ->
                        TextButton(
                            onClick = { showMove = false; vm.moveSelected(target) },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text(target.name, Modifier.fillMaxWidth()) }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showMove = false }) { Text("Cancel") } }
        )
    }
}

@Composable
fun GroupAddMembersScreen(nav: NavHostController, groupId: Long) {
    val vm = repoViewModel(key = "group_add_$groupId") { GroupAddMembersViewModel(it, groupId) }
    val candidates by vm.candidates.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()

    Column(Modifier.fillMaxSize()) {
        ScreenHeader("Add members", onBack = { nav.popBackStack() }) {
            TextButton(onClick = { vm.selectAll() }) { Text("Select all") }
        }
        SearchField(query, { vm.query.value = it }, "Search contacts", Modifier.padding(horizontal = 16.dp))
        Spacer(Modifier.height(6.dp))
        val list = candidates
        when {
            list == null -> LoadingBox(Modifier.weight(1f))
            list.isEmpty() -> EmptyState(
                icon = Icons.Filled.GroupAdd,
                title = "Nobody to add",
                message = if (query.isBlank()) "All of your contacts are already in this group, or you have no contacts yet."
                else "No contacts match your search.",
                modifier = Modifier.weight(1f)
            )
            else -> LazyColumn(Modifier.weight(1f)) {
                items(list, key = { it.id }) { c ->
                    val isSelected = c.id in selected
                    Row(
                        Modifier.fillMaxWidth().clickable { vm.toggle(c.id) }.padding(horizontal = 16.dp, vertical = 6.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Checkbox(checked = isSelected, onCheckedChange = { vm.toggle(c.id) })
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
                }
            }
        }
        Button(
            onClick = { vm.add { nav.popBackStack() } },
            enabled = selected.isNotEmpty(),
            modifier = Modifier.fillMaxWidth().padding(16.dp)
        ) { Text("Add ${selected.size} to group") }
    }
}
