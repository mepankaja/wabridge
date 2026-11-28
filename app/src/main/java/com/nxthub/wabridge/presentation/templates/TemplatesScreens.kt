package com.nxthub.wabridge.presentation.templates

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.AttachFile
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Description
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.AssistChip
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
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
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.ViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.navigation.NavHostController
import com.nxthub.wabridge.data.database.entities.MessageTemplate
import com.nxthub.wabridge.data.repository.Repository
import com.nxthub.wabridge.data.repository.toInfo
import com.nxthub.wabridge.domain.model.AttachmentInfo
import com.nxthub.wabridge.navigation.Routes
import com.nxthub.wabridge.presentation.components.AttachmentThumb
import com.nxthub.wabridge.presentation.components.ConfirmDialog
import com.nxthub.wabridge.presentation.components.EmptyState
import com.nxthub.wabridge.presentation.components.LoadingBox
import com.nxthub.wabridge.presentation.components.ScreenHeader
import com.nxthub.wabridge.utils.AttachmentStorage
import com.nxthub.wabridge.utils.asState
import com.nxthub.wabridge.utils.formatSize
import com.nxthub.wabridge.utils.repoViewModel
import kotlinx.coroutines.launch
import java.io.File

class TemplatesViewModel(private val repo: Repository) : ViewModel() {
    val templates = repo.templates.asState(viewModelScope, null as List<MessageTemplate>?)

    fun delete(id: Long) {
        viewModelScope.launch { repo.deleteTemplate(id) }
    }
}

class TemplateEditViewModel(private val repo: Repository, private val templateId: Long?) : ViewModel() {
    var loaded by mutableStateOf(templateId == null)
        private set
    var title by mutableStateOf("")
    var category by mutableStateOf("General")
    var body by mutableStateOf("")
    var attachments by mutableStateOf<List<AttachmentInfo>>(emptyList())
    var error by mutableStateOf<String?>(null)
    var busy by mutableStateOf(false)
        private set

    private var original: MessageTemplate? = null
    val categories = repo.templates.asState(viewModelScope, emptyList<MessageTemplate>())

    init {
        if (templateId != null) {
            viewModelScope.launch {
                repo.getTemplate(templateId)?.let { t ->
                    original = t
                    title = t.title
                    category = t.category
                    body = t.body
                    attachments = repo.getTemplateAttachments(templateId).map { it.toInfo() }.filter { File(it.path).exists() }
                }
                loaded = true
            }
        }
    }

    fun addFiles(uris: List<Uri>) {
        viewModelScope.launch {
            busy = true
            val added = ArrayList<AttachmentInfo>()
            for (uri in uris) {
                AttachmentStorage.importFile(repo.appContext, uri)
                    .onSuccess { added.add(it) }
                    .onFailure { error = it.message }
            }
            attachments = attachments + added
            busy = false
        }
    }

    fun save(onDone: () -> Unit) {
        if (title.isBlank()) {
            error = "Please enter a template name."
            return
        }
        if (body.isBlank() && attachments.isEmpty()) {
            error = "Add message text or an attachment."
            return
        }
        viewModelScope.launch {
            val base = original
            repo.saveTemplate(
                MessageTemplate(
                    id = base?.id ?: 0,
                    title = title.trim(),
                    category = category.trim().ifBlank { "General" },
                    body = body,
                    isDefault = base?.isDefault ?: false,
                    createdAt = base?.createdAt ?: System.currentTimeMillis()
                ),
                attachments
            )
            onDone()
        }
    }
}

@Composable
fun TemplatesScreen(nav: NavHostController) {
    val vm = repoViewModel { TemplatesViewModel(it) }
    val templates by vm.templates.collectAsStateWithLifecycle()
    var deleteTarget by remember { mutableStateOf<MessageTemplate?>(null) }

    Box(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            ScreenHeader("Message templates", onBack = { nav.popBackStack() })
            val list = templates
            when {
                list == null -> LoadingBox()
                list.isEmpty() -> EmptyState(
                    icon = Icons.Filled.Description,
                    title = "No templates",
                    message = "Save messages you send often and reuse them in the broadcast composer.",
                    actionLabel = "New template",
                    onAction = { nav.navigate(Routes.templateEdit(null)) }
                )
                else -> {
                    val grouped = list.groupBy { it.category }.toSortedMap(String.CASE_INSENSITIVE_ORDER)
                    LazyColumn(
                        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 4.dp, bottom = 96.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        grouped.forEach { (category, items) ->
                            item(key = "h_$category") {
                                Text(category, style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.primary, modifier = Modifier.padding(top = 8.dp))
                            }
                            items(items, key = { it.id }) { t ->
                                Card(
                                    modifier = Modifier.fillMaxWidth().clickable { nav.navigate(Routes.templateEdit(t.id)) },
                                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                                    elevation = CardDefaults.cardElevation(defaultElevation = 1.dp),
                                    shape = RoundedCornerShape(18.dp)
                                ) {
                                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                        Column(Modifier.weight(1f)) {
                                            Text(t.title, style = MaterialTheme.typography.titleMedium)
                                            Text(
                                                t.body, maxLines = 2, overflow = TextOverflow.Ellipsis,
                                                style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant
                                            )
                                        }
                                        IconButton(onClick = { nav.navigate(Routes.templateEdit(t.id)) }) { Icon(Icons.Filled.Edit, "Edit template") }
                                        IconButton(onClick = { deleteTarget = t }) { Icon(Icons.Filled.Delete, "Delete template") }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
        ExtendedFloatingActionButton(
            onClick = { nav.navigate(Routes.templateEdit(null)) },
            icon = { Icon(Icons.Filled.Add, null) },
            text = { Text("New template") },
            modifier = Modifier.align(Alignment.BottomEnd).padding(16.dp)
        )
    }

    deleteTarget?.let { t ->
        ConfirmDialog(
            title = "Delete template?",
            text = "\"${t.title}\" will be removed. Campaigns already created from it are not affected.",
            confirmLabel = "Delete",
            destructive = true,
            onConfirm = { deleteTarget = null; vm.delete(t.id) },
            onDismiss = { deleteTarget = null }
        )
    }
}

@Composable
fun TemplateEditScreen(nav: NavHostController, snackbar: SnackbarHostState, templateId: Long) {
    val id = templateId.takeIf { it > 0 }
    val vm = repoViewModel(key = "template_edit_$templateId") { TemplateEditViewModel(it, id) }
    val all by vm.categories.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { vm.addFiles(it) }

    Column(Modifier.fillMaxSize()) {
        ScreenHeader(if (id == null) "New template" else "Edit template", onBack = { nav.popBackStack() })
        if (!vm.loaded) {
            LoadingBox()
            return@Column
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).padding(horizontal = 16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            OutlinedTextField(vm.title, { vm.title = it; vm.error = null }, label = { Text("Template name *") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            OutlinedTextField(vm.category, { vm.category = it }, label = { Text("Category") }, singleLine = true, modifier = Modifier.fillMaxWidth())
            val categories = all.map { it.category }.distinct().sortedBy { it.lowercase() }
            if (categories.isNotEmpty()) {
                LazyRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    items(categories) { cat -> AssistChip(onClick = { vm.category = cat }, label = { Text(cat) }) }
                }
            }
            OutlinedTextField(
                vm.body, { vm.body = it; vm.error = null },
                label = { Text("Message") },
                supportingText = { Text("Use {name}, {phone} and {group}. *bold* _italic_ ~strike~") },
                minLines = 6, maxLines = 14, modifier = Modifier.fillMaxWidth()
            )
            OutlinedButton(onClick = { picker.launch(arrayOf("*/*")) }, enabled = !vm.busy, modifier = Modifier.fillMaxWidth()) {
                Icon(Icons.Filled.AttachFile, null)
                Spacer(Modifier.width(8.dp))
                Text("Attach files")
            }
            vm.attachments.forEach { a ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    AttachmentThumb(a, 48.dp)
                    Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                        Text(a.name, maxLines = 1, overflow = TextOverflow.Ellipsis)
                        Text(formatSize(a.sizeBytes), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                    IconButton(onClick = { vm.attachments = vm.attachments.filter { it.path != a.path } }) { Icon(Icons.Filled.Close, "Remove file") }
                }
            }
            vm.error?.let { Text(it, color = MaterialTheme.colorScheme.error) }
            Spacer(Modifier.height(8.dp))
        }
        Button(
            onClick = {
                vm.save {
                    scope.launch { snackbar.showSnackbar("Template saved") }
                    nav.popBackStack()
                }
            },
            modifier = Modifier.fillMaxWidth().padding(16.dp)
        ) { Text("Save template") }
    }
}
