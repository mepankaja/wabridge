package com.nxthub.wabridge.presentation.broadcast

import android.content.Context
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.nxthub.wabridge.autosend.AutoSendController
import com.nxthub.wabridge.autosend.ForwardFlow
import com.nxthub.wabridge.autosend.ForwardPrefs
import com.nxthub.wabridge.autosend.MetaAiFlow
import com.nxthub.wabridge.data.database.dao.CampaignWithStats
import com.nxthub.wabridge.data.database.entities.AppSettings
import com.nxthub.wabridge.data.database.entities.BroadcastRecipient
import com.nxthub.wabridge.data.repository.Repository
import com.nxthub.wabridge.domain.model.CampaignStatus
import com.nxthub.wabridge.domain.model.RecipientStatus
import com.nxthub.wabridge.domain.usecase.MessageFormatter
import com.nxthub.wabridge.utils.asState
import com.nxthub.wabridge.whatsapp.WhatsAppLauncher
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.launch

/** Sends the campaign automatically, one person after another. */
class QueueViewModel(private val repo: Repository, private val campaignId: Long) : ViewModel() {

    val campaign = repo.observeCampaign(campaignId).asState(viewModelScope, null as CampaignWithStats?)
    val recipients = repo.observeRecipients(campaignId).asState(viewModelScope, emptyList<BroadcastRecipient>())
    val settings = repo.settings.asState(viewModelScope, AppSettings())

    var running by mutableStateOf(false)
        private set
    var currentName by mutableStateOf<String?>(null)
        private set
    var notInstalled by mutableStateOf<String?>(null)
    var needsAccessibility by mutableStateOf(false)

    private var job: Job? = null

    private val _messages = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val messages: SharedFlow<String> = _messages

    private fun personalMessage(r: BroadcastRecipient): String {
        val template = campaign.value?.campaign?.message.orEmpty()
        return MessageFormatter.personalize(template, r.name, "+${r.phone}", r.groupName)
    }

    private fun isActive(): Boolean {
        val s = campaign.value?.campaign?.status
        return s == CampaignStatus.IN_PROGRESS || s == CampaignStatus.PENDING
    }

    fun startSending(context: Context) {
        if (running) return
        val pref = settings.value.whatsappPref
        val pkg = WhatsAppLauncher.resolvePackage(context, pref)
        if (pkg == null) {
            notInstalled = WhatsAppLauncher.notInstalledMessage(pref)
            return
        }
        if (!AutoSendController.isEnabled) {
            needsAccessibility = true
            return
        }
        val appContext = context.applicationContext
        val forward = ForwardPrefs.isForward(appContext, campaignId)
        val helperNumber = ForwardPrefs.helperPhone(appContext)
        val mainNumber = ForwardPrefs.mainPhone(appContext)
        val helperPkg = if (pkg == WhatsAppLauncher.PKG_WHATSAPP) WhatsAppLauncher.PKG_BUSINESS else WhatsAppLauncher.PKG_WHATSAPP
        val metaAi = ForwardPrefs.useMetaAi(appContext)
        if (forward && !metaAi) {
            if (helperNumber == null || mainNumber == null) {
                _messages.tryEmit("Set both WhatsApp numbers in Settings first.")
                return
            }
            if (!WhatsAppLauncher.isInstalled(appContext, helperPkg)) {
                _messages.tryEmit("Send as forwarded needs both WhatsApp and WhatsApp Business installed.")
                return
            }
        }
        job = viewModelScope.launch {
            running = true
            repo.setCampaignStatus(campaignId, CampaignStatus.IN_PROGRESS)
            // Wait for the status change to show up so the loop's active check is correct.
            var waited = 0
            while (!isActive() && waited < 10) { delay(100); waited++ }
            try {
                val queue = recipients.value.filter { it.status == RecipientStatus.PENDING }
                val template = campaign.value?.campaign?.message.orEmpty()
                val generic = MessageFormatter.personalize(template, "there", "", "")
                // Chat that holds the incoming copy of the message, which is the one that gets forwarded.
                var sourceChat: String? = null
                if (forward && metaAi) {
                    currentName = "Meta AI"
                    val problem = MetaAiFlow.prepareReply(pkg, generic)
                    if (problem != null) {
                        _messages.tryEmit("Meta AI: $problem")
                        repo.setCampaignStatus(campaignId, CampaignStatus.PAUSED)
                        return@launch
                    }
                    sourceChat = MetaAiFlow.NUMBER
                    delay(1000)
                } else if (forward && helperNumber != null && mainNumber != null) {
                    // The other WhatsApp app sends the message to this one, so it arrives as an incoming message.
                    currentName = "other WhatsApp"
                    if (!AutoSendController.sendTo(helperPkg, mainNumber, generic)) {
                        _messages.tryEmit("Could not send the message from the other WhatsApp. Check both numbers in Settings.")
                        repo.setCampaignStatus(campaignId, CampaignStatus.PAUSED)
                        return@launch
                    }
                    sourceChat = helperNumber
                    delay(3500) // give it time to be delivered
                }
                for (r in queue) {
                    if (!isActive()) break
                    currentName = r.name
                    val ok = if (forward && sourceChat != null) {
                        val last10 = r.phone.takeLast(10)
                        val isOwnAccount = !metaAi && helperNumber != null && mainNumber != null &&
                            (last10 == helperNumber.takeLast(10) || last10 == mainNumber.takeLast(10))
                        if (isOwnAccount) true
                        else ForwardFlow.forwardTo(pkg, sourceChat, r.name, r.phone, generic, useReplyButton = metaAi)
                    } else {
                        AutoSendController.sendTo(pkg, r.phone, personalMessage(r))
                    }
                    if (!ok && forward && AutoSendController.lastFailure.isNotEmpty()) {
                        _messages.tryEmit("${r.name}: ${AutoSendController.lastFailure}")
                        AutoSendController.lastFailure = ""
                    }
                    repo.setRecipientStatus(r.id, if (ok) RecipientStatus.SENT else RecipientStatus.SKIPPED)
                    delay(2000)
                }
                if (repo.countPending(campaignId) == 0 && isActive()) {
                    repo.setCampaignStatus(campaignId, CampaignStatus.COMPLETED)
                    _messages.tryEmit("Broadcast finished")
                }
            } finally {
                running = false
                currentName = null
                AutoSendController.bringAppToFront(appContext)
            }
        }
    }

    fun pause() {
        viewModelScope.launch { repo.setCampaignStatus(campaignId, CampaignStatus.PAUSED) }
    }

    fun stop() {
        viewModelScope.launch { repo.setCampaignStatus(campaignId, CampaignStatus.STOPPED) }
    }

    fun retry(context: Context) {
        viewModelScope.launch {
            repo.retryCampaign(campaignId)
            delay(400)
            startSending(context)
        }
    }
}
