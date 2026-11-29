package com.nxthub.wabridge.presentation.broadcast

import android.net.Uri
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nxthub.wabridge.data.database.dao.GroupWithCount
import com.nxthub.wabridge.data.database.entities.BroadcastCampaign
import com.nxthub.wabridge.data.database.entities.Contact
import com.nxthub.wabridge.data.database.entities.ContactGroup
import com.nxthub.wabridge.data.database.entities.GroupMembership
import com.nxthub.wabridge.data.database.entities.MessageTemplate
import com.nxthub.wabridge.data.repository.Repository
import com.nxthub.wabridge.data.repository.toInfo
import com.nxthub.wabridge.domain.model.AttachmentInfo
import com.nxthub.wabridge.domain.model.CampaignStatus
import com.nxthub.wabridge.domain.model.ResolvedRecipient
import com.nxthub.wabridge.domain.model.Selection
import com.nxthub.wabridge.domain.usecase.RecipientResolver
import com.nxthub.wabridge.utils.AttachmentStorage
import com.nxthub.wabridge.utils.asState
import com.nxthub.wabridge.utils.formatDateTime
import com.nxthub.wabridge.utils.joinIds
import com.nxthub.wabridge.utils.parseIds
import com.nxthub.wabridge.work.CampaignScheduler
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.File

data class BroadcastUiState(
    val step: Int = 0,
    val name: String = "",
    val selectAll: Boolean = false,
    val groupIds: Set<Long> = emptySet(),
    val contactIds: Set<Long> = emptySet(),
    val excludedIds: Set<Long> = emptySet(),
    val message: TextFieldValue = TextFieldValue(""),
    val attachments: List<AttachmentInfo> = emptyList(),
    val scheduledAt: Long? = null,
    val draftId: Long? = null,
    val busy: Boolean = false,
    val forward: Boolean = false,
    val loaded: Boolean = true
)

class BroadcastViewModel(private val repo: Repository, draftId: Long?) : ViewModel() {
    companion object {
        const val STEP_COUNT = 5
        val STEP_LABELS = listOf("Recipients", "Message", "Media", "Preview", "Send")
    }

    val ui = MutableStateFlow(BroadcastUiState(draftId = draftId, loaded = draftId == null))

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages

    val contacts = repo.contacts.asState(viewModelScope, emptyList<Contact>())
    val groups = repo.groups.asState(viewModelScope, emptyList<ContactGroup>())
    val groupsWithCount = repo.groupsWithCount.asState(viewModelScope, emptyList<GroupWithCount>())
    val memberships = repo.memberships.asState(viewModelScope, emptyList<GroupMembership>())
    val templates = repo.templates.asState(viewModelScope, emptyList<MessageTemplate>())
    val settings = repo.settings.asState(viewModelScope, com.nxthub.wabridge.data.database.entities.AppSettings())

    private val selectionNoExclusions = ui
        .map { Selection(it.selectAll, it.groupIds, it.contactIds) }
        .distinctUntilChanged()

    /** Everyone matched by the selection, before exclusions. */
    val matching = combine(selectionNoExclusions, repo.contacts, repo.memberships, repo.groups) { sel, c, m, g ->
        RecipientResolver.resolve(sel, c, m, g)
    }.flowOn(Dispatchers.Default).asState(viewModelScope, emptyList<ResolvedRecipient>())

    /** Final unique recipients after exclusions. */
    val recipients = combine(matching, ui.map { it.excludedIds }.distinctUntilChanged()) { list, excluded ->
        list.filter { it.contact.id !in excluded }
    }.asState(viewModelScope, emptyList<ResolvedRecipient>())

    init {
        if (draftId != null) {
            viewModelScope.launch {
                val c = repo.getCampaign(draftId)
                if (c != null) {
                    val atts = repo.getCampaignAttachments(draftId).map { it.toInfo() }.filter { File(it.path).exists() }
                    ui.value = BroadcastUiState(
                        name = c.name,
                        selectAll = c.selectAll,
                        groupIds = parseIds(c.groupIds),
                        contactIds = parseIds(c.contactIds),
                        excludedIds = parseIds(c.excludedIds),
                        message = TextFieldValue(c.message, TextRange(c.message.length)),
                        attachments = atts,
                        scheduledAt = c.scheduledAt,
                        draftId = draftId,
                        loaded = true
                    )
                } else {
                    ui.value = ui.value.copy(loaded = true, draftId = null)
                }
            }
        }
    }

    private fun update(block: (BroadcastUiState) -> BroadcastUiState) {
        ui.value = block(ui.value)
    }

    private fun say(text: String) {
        _messages.tryEmit(text)
    }

    fun notify(text: String) = say(text)

    fun setForward(value: Boolean) = update { it.copy(forward = value) }

    // ----- step 1: recipients -----
    fun setSelectAll(value: Boolean) = update { it.copy(selectAll = value) }

    fun toggleGroup(id: Long) = update {
        it.copy(groupIds = if (id in it.groupIds) it.groupIds - id else it.groupIds + id)
    }

    fun setContactIds(ids: Set<Long>) = update { it.copy(contactIds = ids) }

    fun setExcluded(ids: Set<Long>) = update { it.copy(excludedIds = ids) }

    // ----- step 2: message -----
    fun setName(value: String) = update { it.copy(name = value) }

    fun setMessage(value: TextFieldValue) = update { it.copy(message = value) }

    fun insertAtCursor(text: String) = update {
        val m = it.message
        val s = m.selection.min
        val e = m.selection.max
        val newText = m.text.substring(0, s) + text + m.text.substring(e)
        it.copy(message = TextFieldValue(newText, TextRange(s + text.length)))
    }

    /** Wraps the selection (or places the cursor between) WhatsApp format markers such as * or _. */
    fun wrapSelection(marker: String) = update {
        val m = it.message
        val s = m.selection.min
        val e = m.selection.max
        val text = m.text
        val newText: String
        val cursor: Int
        if (s == e) {
            newText = text.substring(0, s) + marker + marker + text.substring(e)
            cursor = s + marker.length
        } else {
            newText = text.substring(0, s) + marker + text.substring(s, e) + marker + text.substring(e)
            cursor = e + marker.length * 2
        }
        it.copy(message = TextFieldValue(newText, TextRange(cursor)))
    }

    fun applyTemplate(template: MessageTemplate) {
        viewModelScope.launch {
            update { it.copy(message = TextFieldValue(template.body, TextRange(template.body.length))) }
            say("Template \"${template.title}\" applied")
        }
    }

    fun saveAsTemplate(title: String, category: String) {
        val state = ui.value
        if (state.message.text.isBlank() && state.attachments.isEmpty()) {
            say("Write a message first")
            return
        }
        viewModelScope.launch {
            repo.saveTemplate(
                MessageTemplate(title = title.trim(), category = category.trim().ifBlank { "General" }, body = state.message.text),
                state.attachments
            )
            say("Saved as template \"${title.trim()}\"")
        }
    }

    // ----- step 3: media -----
    fun addAttachments(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            update { it.copy(busy = true) }
            val added = ArrayList<AttachmentInfo>()
            for (uri in uris) {
                AttachmentStorage.importFile(repo.appContext, uri)
                    .onSuccess { added.add(it) }
                    .onFailure { say(it.message ?: "Could not add file") }
            }
            update { it.copy(attachments = it.attachments + added, busy = false) }
            if (added.isNotEmpty()) say("${added.size} file${if (added.size == 1) "" else "s"} attached")
        }
    }

    fun removeAttachment(path: String) = update { it.copy(attachments = it.attachments.filter { a -> a.path != path }) }

    // ----- navigation between steps -----
    fun goTo(step: Int) = update { it.copy(step = step.coerceIn(0, STEP_COUNT - 1)) }

    fun next() {
        val s = ui.value
        when (s.step) {
            0 -> if (recipients.value.isEmpty()) {
                say("Choose at least one recipient: a group, individual contacts, or all contacts.")
                return
            }
            1 -> if (s.message.text.isBlank() && s.attachments.isEmpty()) {
                say("Write a message or attach a file first.")
                return
            }
        }
        goTo(s.step + 1)
    }

    fun back() = goTo(ui.value.step - 1)

    // ----- saving / starting -----
    private fun campaignName(): String =
        ui.value.name.trim().ifBlank { "Campaign ${formatDateTime(System.currentTimeMillis())}" }

    private fun selectionLabel(): String {
        val s = ui.value
        val parts = ArrayList<String>()
        if (s.selectAll) parts.add("All contacts")
        parts.addAll(groups.value.filter { it.id in s.groupIds }.map { it.name })
        if (s.contactIds.isNotEmpty()) parts.add("${s.contactIds.size} selected contact${if (s.contactIds.size == 1) "" else "s"}")
        return parts.joinToString(", ")
    }

    private fun buildCampaign(status: String, scheduledAt: Long?): BroadcastCampaign {
        val s = ui.value
        return BroadcastCampaign(
            id = s.draftId ?: 0,
            name = campaignName(),
            message = s.message.text,
            status = status,
            scheduledAt = scheduledAt,
            selectAll = s.selectAll,
            groupIds = joinIds(s.groupIds),
            groupNames = selectionLabel(),
            contactIds = joinIds(s.contactIds),
            excludedIds = joinIds(s.excludedIds)
        )
    }

    fun saveDraft(onDone: () -> Unit) {
        viewModelScope.launch {
            update { it.copy(busy = true) }
            val existing = ui.value.draftId?.let { repo.getCampaign(it) }
            val base = buildCampaign(CampaignStatus.DRAFT, null)
            val id = repo.saveDraft(base.copy(createdAt = existing?.createdAt ?: base.createdAt), emptyList())
            update { it.copy(draftId = id, busy = false) }
            say("Draft saved")
            onDone()
        }
    }

    /** Creates the queue for everyone in the selected groups / contacts and opens it. */
    fun start(onStarted: (Long) -> Unit) {
        val list = recipients.value
        if (list.isEmpty()) {
            say("There are no recipients to send to.")
            return
        }
        val forward = ui.value.forward
        if (forward && com.nxthub.wabridge.autosend.ForwardPrefs.ownerPhone(repo.appContext) == null) {
            say("Set the owner number in Settings to send as forwarded.")
            return
        }
        viewModelScope.launch {
            update { it.copy(busy = true) }
            val id = repo.createCampaign(buildCampaign(CampaignStatus.IN_PROGRESS, null), list, emptyList())
            com.nxthub.wabridge.autosend.ForwardPrefs.setForward(repo.appContext, id, forward)
            ui.value.draftId?.let { CampaignScheduler.cancel(repo.appContext, it) }
            ui.value = BroadcastUiState()
            com.nxthub.wabridge.autosend.AutoSendController.autoStartCampaignId = id
            onStarted(id)
        }
    }

    fun schedule(atMillis: Long, onDone: () -> Unit) {
        val list = recipients.value
        if (list.isEmpty()) {
            say("There are no recipients to send to.")
            return
        }
        if (atMillis <= System.currentTimeMillis()) {
            say("Pick a time in the future.")
            return
        }
        viewModelScope.launch {
            update { it.copy(busy = true) }
            val id = repo.createCampaign(buildCampaign(CampaignStatus.PENDING, atMillis), list, emptyList())
            CampaignScheduler.schedule(repo.appContext, id, atMillis)
            ui.value = BroadcastUiState()
            say("Reminder set for ${formatDateTime(atMillis)}")
            onDone()
        }
    }

    fun setScheduledAt(value: Long?) = update { it.copy(scheduledAt = value) }
}
