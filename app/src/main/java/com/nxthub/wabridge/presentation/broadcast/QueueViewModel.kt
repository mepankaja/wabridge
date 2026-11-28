package com.nxthub.wabridge.presentation.broadcast

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nxthub.wabridge.data.database.dao.CampaignWithStats
import com.nxthub.wabridge.data.database.entities.AppSettings
import com.nxthub.wabridge.data.database.entities.BroadcastRecipient
import com.nxthub.wabridge.data.repository.Repository
import com.nxthub.wabridge.data.repository.toInfo
import com.nxthub.wabridge.domain.model.AttachmentInfo
import com.nxthub.wabridge.domain.model.CampaignStatus
import com.nxthub.wabridge.domain.model.RecipientStatus
import com.nxthub.wabridge.domain.usecase.MessageFormatter
import com.nxthub.wabridge.utils.asState
import com.nxthub.wabridge.whatsapp.WhatsAppLauncher
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import java.io.File

class QueueViewModel(private val repo: Repository, private val campaignId: Long) : ViewModel() {

    val campaign = repo.observeCampaign(campaignId).asState(viewModelScope, null as CampaignWithStats?)
    val recipients = repo.observeRecipients(campaignId).asState(viewModelScope, emptyList<BroadcastRecipient>())
    val attachments = repo.observeCampaignAttachments(campaignId)
        .map { list -> list.map { it.toInfo() }.filter { File(it.path).exists() } }
        .asState(viewModelScope, emptyList<AttachmentInfo>())
    val settings = repo.settings.asState(viewModelScope, AppSettings())

    /** Index of the recipient currently shown. -1 until the list has loaded. */
    val viewIndex = MutableStateFlow(-1)

    /** Recipient whose WhatsApp chat was opened and who still has to be confirmed. */
    var awaiting by mutableStateOf<BroadcastRecipient?>(null)
    var notInstalled by mutableStateOf<String?>(null)
    var autoContinue by mutableStateOf(true)
    private val openedIds = HashSet<Long>()

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages

    init {
        viewModelScope.launch {
            val list = repo.observeRecipients(campaignId).first { it.isNotEmpty() }
            val firstPending = list.indexOfFirst { it.status == RecipientStatus.PENDING }
            viewIndex.value = if (firstPending >= 0) firstPending else 0
        }
    }

    fun current(): BroadcastRecipient? = recipients.value.getOrNull(viewIndex.value)

    fun personalMessage(r: BroadcastRecipient): String {
        val template = campaign.value?.campaign?.message.orEmpty()
        return MessageFormatter.personalize(template, r.name, "+${r.phone}", r.groupName)
    }

    fun previous() {
        if (viewIndex.value > 0) viewIndex.value = viewIndex.value - 1
    }

    fun next() {
        if (viewIndex.value < recipients.value.size - 1) viewIndex.value = viewIndex.value + 1
    }

    fun hasOpened(r: BroadcastRecipient) = r.id in openedIds

    private suspend fun ensureStarted() {
        val c = campaign.value?.campaign ?: return
        if (c.status == CampaignStatus.PENDING) repo.setCampaignStatus(campaignId, CampaignStatus.IN_PROGRESS)
    }

    private fun isActive(): Boolean {
        val s = campaign.value?.campaign?.status
        return s == CampaignStatus.IN_PROGRESS || s == CampaignStatus.PENDING
    }

    /** Opens the chat for the recipient currently on screen. Returns true if WhatsApp was launched. */
    fun openWhatsApp(context: Context, target: BroadcastRecipient? = null): Boolean {
        val r = target ?: current() ?: return false
        if (!isActive()) {
            _messages.tryEmit("Resume the campaign first.")
            return false
        }
        val pref = settings.value.whatsappPref
        val pkg = WhatsAppLauncher.resolvePackage(context, pref)
        if (pkg == null) {
            notInstalled = WhatsAppLauncher.notInstalledMessage(pref)
            return false
        }
        val message = personalMessage(r)
        val atts = attachments.value
        if (atts.size > 1 || (atts.isNotEmpty() && message.isNotEmpty())) {
            // Handy fallback: WhatsApp sometimes drops the caption for shared media.
            WhatsAppLauncher.copyToClipboard(context, "Message", message)
        }
        return when (val result = WhatsAppLauncher.open(context, pkg, r.phone, message, atts)) {
            is WhatsAppLauncher.Result.Opened -> {
                openedIds.add(r.id)
                awaiting = r
                viewModelScope.launch { ensureStarted() }
                if (atts.isNotEmpty()) {
                    _messages.tryEmit("Message copied. If WhatsApp asks, choose ${r.name} and paste it as the caption.")
                }
                true
            }
            is WhatsAppLauncher.Result.Failed -> {
                _messages.tryEmit(result.reason)
                false
            }
        }
    }

    fun copyMessage(context: Context, r: BroadcastRecipient) {
        WhatsAppLauncher.copyToClipboard(context, "Message", personalMessage(r))
        _messages.tryEmit("Message copied")
    }

    fun copyNumber(context: Context, r: BroadcastRecipient) {
        WhatsAppLauncher.copyToClipboard(context, "Number", "+${r.phone}")
        _messages.tryEmit("Number copied")
    }

    /**
     * The user confirms that they pressed Send in WhatsApp. This is NOT verified delivery.
     * If [openNext] is true the next pending chat is opened straight away.
     */
    fun markSent(context: Context, r: BroadcastRecipient, openNext: Boolean) = finish(context, r, RecipientStatus.SENT, openNext)

    fun skip(context: Context, r: BroadcastRecipient, openNext: Boolean) = finish(context, r, RecipientStatus.SKIPPED, openNext)

    private fun finish(context: Context, r: BroadcastRecipient, status: String, openNext: Boolean) {
        awaiting = null
        viewModelScope.launch {
            repo.setRecipientStatus(r.id, status)
            ensureStarted()
            val list = recipients.value
            val pos = list.indexOfFirst { it.id == r.id }
            // Next pending after this one, wrapping around to the start.
            val after = list.drop(pos + 1).firstOrNull { it.status == RecipientStatus.PENDING && it.id != r.id }
            val before = list.take(maxOf(pos, 0)).firstOrNull { it.status == RecipientStatus.PENDING }
            val target = after ?: before
            if (target == null) {
                repo.setCampaignStatus(campaignId, CampaignStatus.COMPLETED)
                _messages.tryEmit("Campaign complete")
            } else {
                viewIndex.value = list.indexOfFirst { it.id == target.id }
                if (openNext && autoContinue) openWhatsApp(context, target)
            }
        }
    }

    fun dismissAwaiting() {
        awaiting = null
    }

    fun pause() {
        viewModelScope.launch { repo.setCampaignStatus(campaignId, CampaignStatus.PAUSED) }
    }

    fun resume() {
        viewModelScope.launch { repo.setCampaignStatus(campaignId, CampaignStatus.IN_PROGRESS) }
    }

    fun stop() {
        awaiting = null
        viewModelScope.launch { repo.setCampaignStatus(campaignId, CampaignStatus.STOPPED) }
    }

    fun retry() {
        viewModelScope.launch {
            repo.retryCampaign(campaignId)
            val list = recipients.value
            val first = list.indexOfFirst { it.status == RecipientStatus.PENDING || it.status == RecipientStatus.SKIPPED }
            if (first >= 0) viewIndex.value = first
            _messages.tryEmit("Skipped and pending recipients are ready again")
        }
    }
}
