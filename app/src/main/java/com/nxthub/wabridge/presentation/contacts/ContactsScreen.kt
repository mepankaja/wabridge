package com.nxthub.wabridge.presentation.contacts

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.FileUpload
import androidx.compose.material.icons.filled.GroupAdd
import androidx.compose.material.icons.filled.SelectAll
import androidx.compose.material.icons.filled.SortByAlpha
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavHostController
import com.nxthub.wabridge.navigation.Routes
import com.nxthub.wabridge.presentation.components.Avatar
import com.nxthub.wabridge.presentation.components.CollectMessages
import com.nxthub.wabridge.presentation.components.ConfirmDialog
import com.nxthub.wabridge.presentation.components.EmptyState
import com.nxthub.wabridge.presentation.components.LoadingBox
import com.nxthub.wabridge.presentation.components.ScreenHeader
import com.nxthub.wabridge.presentation.components.SearchField
import com.nxthub.wabridge.utils.PhoneUtils
import com.nxthub.wabridge.utils.repoViewModel

@OptIn(ExperimentalFoundationApi::class)
@Composable
fun ContactsScreen(nav: NavHostController, snackbar: SnackbarHostState) {
    val vm = repoViewModel { ContactsViewModel(it) }
    val contacts by vm.visible.collectAsStateWithLifecycle()
    val groups by vm.groups.collectAsStateWithLifecycle()
    val query by vm.query.collectAsStateWithLifecycle()
    val filter by vm.groupFilter.collectAsStateWithLifecycle()
    val ascending by vm.ascending.collectAsStateWithLifecycle()
    val selected by vm.selected.collectAsStateWithLifecycle()
    val groupNames by vm.groupNamesByContact.collectAsStateWithLifecycle()
    val total by vm.totalCount.collectAsStateWithLifecycle()

    var confirmDelete by remember { mutableStateOf(false) }
    var showGroupPicker by remember { mutableStateOf(false) }
    val selecting = selected.isNotEmpty()

    CollectMessages(vm.messages, snackbar)

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            if (selecting) {
                ScreenHeader("${selected.size} selected", onBack = { vm.clearSelection() }) {
                    IconButton(onClick = { vm.selectAllVisible() }) { Icon(Icons.Filled.SelectAll, "Select all") }
                    IconButton(onClick = { showGroupPicker = true }) { Icon(Icons.Filled.GroupAdd, "Add to group") }
                    IconButton(onClick = { confirmDelete = true }) { Icon(Icons.Filled.Delete, "Delete") }
                }
            } else {
                ScreenHeader("Contacts") {
                    IconButton(onClick = { vm.ascending.value = !ascending }) {
                        Icon(Icons.Filled.SortByAlpha, contentDescription = if (ascending) "Sorted A to Z" else "Sorted Z to A")
                    }
                    IconButton(onClick = { nav.navigate(Routes.IMPORT) }) { Icon(Icons.Filled.FileUpload, "Import or export") }
                }
            }
            SearchField(query, { vm.query.value = it }, "Search name, number or email", Modifier.padding(horizontal = 16.dp))
            LazyRow(
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    FilterChip(
                        selected = filter == null,
                        onClick = { vm.groupFilter.value = null },
                        label = { Text("All ($total)") }
                    )
                }
                items(groups, key = { it.id }) { g ->
                    FilterChip(
                        selected = filter == g.id,
                        onClick = { vm.groupFilter.value = if (filter == g.id) null else g.id },
                        label = { Text(g.name) }
                    )
                }
            }

            val list = contacts
            when {
                list == null -> LoadingBox()
                list.isEmpty() && total == 0 -> EmptyState(
                    icon = Icons.Filled.Contacts,
                    title = "No contacts yet",
                    message = "Add contacts manually, or import them from a CSV file or your phone.",
                    actionLabel = "Add contact",
                    onAction = { nav.navigate(Routes.contactEdit(null)) }
                )
                list.isEmpty() -> EmptyState(
                    icon = Icons.Filled.Contacts,
                    title = "No matches",
                    message = "No contacts match your search or group filter."
                )
                else -> LazyColumn(
                    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    items(list, key = { it.id }) { c ->
                        val isSelected = c.id in selected
                        Card(
                            modifier = Modifier.fillMaxWidth().combinedClickable(
                                onClick = {
                                    if (selecting) vm.toggleSelect(c.id) else nav.navigate(Routes.contactEdit(c.id))
                                },
                                onLongClick = { vm.toggleSelect(c.id) }
                            ),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isSelected) MaterialTheme.colorScheme.primaryContainer
                                else MaterialTheme.colorScheme.surface
                            ),
                            elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                            shape = RoundedCornerShape(18.dp)
                        ) {
                            Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                                if (selecting) {
                                    Checkbox(checked = isSelected, onCheckedChange = { vm.toggleSelect(c.id) })
                                } else {
                                    Avatar(c.name)
                                }
                                Column(Modifier.weight(1f).padding(start = 12.dp)) {
                                    Text(c.name, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                                    Text(
                                        PhoneUtils.display(c),
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant
                                    )
                                    val names = groupNames[c.id].orEmpty().filter { it.isNotBlank() }
                                    if (names.isNotEmpty()) {
                                        Text(
                                            names.take(3).joinToString(" • ") + if (names.size > 3) " +${names.size - 3}" else "",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        if (!selecting) {
            ExtendedFloatingActionButton(
                onClick = { nav.navigate(Routes.contactEdit(null)) },
                icon = { Icon(Icons.Filled.Add, null) },
                text = { Text("Add") },
                modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
            )
        }
    }

    if (confirmDelete) {
        ConfirmDialog(
            title = "Delete ${selected.size} contact${if (selected.size == 1) "" else "s"}?",
            text = "They will also be removed from all groups. This cannot be undone.",
            confirmLabel = "Delete",
            destructive = true,
            onConfirm = { confirmDelete = false; vm.deleteSelected() },
            onDismiss = { confirmDelete = false }
        )
    }
    if (showGroupPicker) {
        AlertDialog(
            onDismissRequest = { showGroupPicker = false },
            title = { Text("Add to group") },
            text = {
                if (groups.isEmpty()) {
                    Text("You have no groups yet. Create one from the Groups tab first.")
                } else {
                    LazyColumn {
                        items(groups, key = { it.id }) { g ->
                            TextButton(
                                onClick = { showGroupPicker = false; vm.addSelectedToGroup(g) },
                                modifier = Modifier.fillMaxWidth()
                            ) { Text(g.name, modifier = Modifier.fillMaxWidth()) }
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showGroupPicker = false }) { Text("Cancel") } }
        )
    }
}
