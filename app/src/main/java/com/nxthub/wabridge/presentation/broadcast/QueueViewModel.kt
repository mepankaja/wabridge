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
        val owner = ForwardPrefs.ownerPhone(appContext)
        if (forward && owner == null) {
            _messages.tryEmit("Set the owner number in Settings first.")
            return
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
                if (forward && owner != null) {
                    // Send the message once to the owner, then forward that message to everyone.
                    currentName = "owner"
                    val generic = MessageFormatter.personalize(template, "there", "", "")
                    if (!AutoSendController.sendTo(pkg, owner, generic)) {
                        _messages.tryEmit("Could not send the message to the owner chat.")
                        repo.setCampaignStatus(campaignId, CampaignStatus.PAUSED)
                        return@launch
                    }
                    delay(1500)
                }
                for (r in queue) {
                    if (!isActive()) break
                    currentName = r.name
                    val ok = if (forward && owner != null) {
                        if (r.phone.takeLast(10) == owner.takeLast(10)) true
                        else ForwardFlow.forwardTo(pkg, owner, r.name, r.phone, template)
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
