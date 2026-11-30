package com.nxthub.wabridge.autosend

import android.content.Context
import android.content.Intent
import com.nxthub.wabridge.MainActivity
import com.nxthub.wabridge.whatsapp.WhatsAppLauncher
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.delay
import kotlinx.coroutines.withTimeoutOrNull

/** Bridge between the campaign runner and the accessibility service. */
object AutoSendController {
    @Volatile var service: AutoSendService? = null
    @Volatile var waiting: CompletableDeferred<Boolean>? = null

    /** Short reason for the last failed forward, shown to the user. */
    @Volatile var lastFailure: String = ""

    /** What WhatsApp's screen looked like to the service at the last failure (for debugging). */
    @Volatile var lastDump: String = ""

    fun captureScreen() {
        val root = service?.rootInActiveWindow
        lastDump = if (root == null) "no WhatsApp window was readable" else ScreenDump.dump(root)
    }

    /** Campaign that should start sending as soon as its screen opens. */
    @Volatile var autoStartCampaignId: Long = -1L

    val isEnabled: Boolean get() = service != null

    fun consumeAutoStart(campaignId: Long): Boolean {
        if (autoStartCampaignId != campaignId) return false
        autoStartCampaignId = -1L
        return true
    }

    fun report(ok: Boolean) {
        waiting?.complete(ok)
    }

    /** Opens the chat with the message prefilled and waits until Send was pressed. */
    suspend fun sendTo(pkg: String, phone: String, message: String): Boolean {
        val svc = service ?: return false
        val done = CompletableDeferred<Boolean>()
        waiting = done
        return try {
            val intent = WhatsAppLauncher.buildChatIntent(pkg, phone, message).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            svc.startActivity(intent)
            val ok = withTimeoutOrNull(20_000) { done.await() } ?: false
            if (ok) delay(1500) // let WhatsApp finish sending before the next chat opens
            ok
        } catch (e: Exception) {
            false
        } finally {
            waiting = null
        }
    }

    fun bringAppToFront(context: Context) {
        val ctx = service ?: context
        ctx.startActivity(
            Intent(ctx, MainActivity::class.java)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_REORDER_TO_FRONT or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        )
    }
}
