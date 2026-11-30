package com.nxthub.wabridge.presentation.broadcast

import android.content.ClipData
import android.content.ClipboardManager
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

    /** Last problem in "Send as forwarded", kept on screen so it can be read and copied. */
    var errorText by mutableStateOf("")
        private set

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
        errorText = ""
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
                if (forward) {
                    // Meta AI repeats the message; its reply is an incoming message that gets forwarded.
                    currentName = "Meta AI"
                    val problem = MetaAiFlow.prepareReply(pkg, generic)
                    if (problem != null) {
                        errorText = "Meta AI: $problem"
                        _messages.tryEmit("Meta AI: $problem")
                        repo.setCampaignStatus(campaignId, CampaignStatus.PAUSED)
                        return@launch
                    }
                    delay(1000)
                }
                for (r in queue) {
                    if (!isActive()) break
                    currentName = r.name
                    val ok = if (forward) {
                        ForwardFlow.forwardTo(pkg, r.name, r.phone, generic)
                    } else {
                        AutoSendController.sendTo(pkg, r.phone, personalMessage(r))
                    }
                    if (!ok && forward && AutoSendController.lastFailure.isNotEmpty()) {
                        errorText = "${r.name}: ${AutoSendController.lastFailure}"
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

    /** Copies the last problem and what WhatsApp's screen looked like, to paste into the support chat. */
    fun copyDebug(context: Context) {
        val text = "WABridge v${com.nxthub.wabridge.BuildConfig.VERSION_NAME}\n$errorText\n\n${AutoSendController.lastDump}"
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText("WABridge debug", text))
        _messages.tryEmit("Debug info copied. Paste it in the chat.")
    }

    /** Open the Meta AI chat within 6 seconds; the screen is captured and copied. */
    fun captureScreen(context: Context) {
        viewModelScope.launch {
            _messages.tryEmit("Open the Meta AI chat in WhatsApp now. Capturing in 6 seconds…")
            delay(6000)
            AutoSendController.captureScreen()
            errorText = "Manual capture"
            copyDebug(context)
        }
    }
}
