package com.nxthub.wabridge.whatsapp

import android.app.Activity
import android.content.ActivityNotFoundException
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import com.nxthub.wabridge.domain.model.AttachmentInfo
import com.nxthub.wabridge.domain.model.WhatsAppPref
import com.nxthub.wabridge.utils.AttachmentStorage

/**
 * Opens the installed WhatsApp / WhatsApp Business using official Android mechanisms only.
 * Nothing is ever sent automatically: the user reviews the message and presses Send in WhatsApp.
 */
object WhatsAppLauncher {
    const val PKG_WHATSAPP = "com.whatsapp"
    const val PKG_BUSINESS = "com.whatsapp.w4b"

    sealed class Result {
        data object Opened : Result()
        data class Failed(val reason: String) : Result()
    }

    @Suppress("DEPRECATION")
    fun isInstalled(context: Context, pkg: String): Boolean = try {
        context.packageManager.getPackageInfo(pkg, 0)
        true
    } catch (e: PackageManager.NameNotFoundException) {
        false
    }

    fun resolvePackage(context: Context, pref: String): String? {
        val wa = isInstalled(context, PKG_WHATSAPP)
        val biz = isInstalled(context, PKG_BUSINESS)
        return when (pref) {
            WhatsAppPref.WHATSAPP -> if (wa) PKG_WHATSAPP else null
            WhatsAppPref.BUSINESS -> if (biz) PKG_BUSINESS else null
            else -> if (wa) PKG_WHATSAPP else if (biz) PKG_BUSINESS else null
        }
    }

    fun notInstalledMessage(pref: String): String = when (pref) {
        WhatsAppPref.WHATSAPP -> "WhatsApp is not installed. Install it from Google Play, or choose another app in Settings."
        WhatsAppPref.BUSINESS -> "WhatsApp Business is not installed. Install it from Google Play, or choose another app in Settings."
        else -> "Neither WhatsApp nor WhatsApp Business is installed. Install one from Google Play, then try again."
    }

    /**
     * Text only: https://wa.me/PHONENUMBER?text=ENCODED_MESSAGE (official click-to-chat format).
     * With attachments: ACTION_SEND / ACTION_SEND_MULTIPLE with content:// URIs through FileProvider.
     * wa.me cannot attach media, and WhatsApp has no public API to choose the chat for shared media,
     * so the chat is only pre-selected on a best-effort basis; WhatsApp may ask the user to pick it.
     */
    fun open(
        context: Context,
        pkg: String,
        phoneDigits: String,
        message: String,
        attachments: List<AttachmentInfo>
    ): Result {
        return try {
            val intent = if (attachments.isEmpty()) buildChatIntent(pkg, phoneDigits, message)
            else buildShareIntent(context, pkg, phoneDigits, message, attachments)
            if (context !is Activity) intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            Result.Opened
        } catch (e: ActivityNotFoundException) {
            Result.Failed("WhatsApp could not open this chat. Make sure it is installed and set up.")
        } catch (e: SecurityException) {
            Result.Failed("Android blocked the request: ${e.message}")
        } catch (e: IllegalArgumentException) {
            Result.Failed("An attached file could not be shared: ${e.message}")
        }
    }

    private fun buildChatIntent(pkg: String, phone: String, message: String): Intent {
        val url = buildString {
            append("https://wa.me/").append(phone)
            if (message.isNotEmpty()) append("?text=").append(Uri.encode(message))
        }
        return Intent(Intent.ACTION_VIEW, Uri.parse(url)).setPackage(pkg)
    }

    private fun buildShareIntent(
        context: Context,
        pkg: String,
        phone: String,
        message: String,
        attachments: List<AttachmentInfo>
    ): Intent {
        val uris = ArrayList<Uri>(attachments.map { AttachmentStorage.uriFor(context, it.path) })
        val intent = if (uris.size == 1) {
            Intent(Intent.ACTION_SEND).apply {
                type = attachments[0].mimeType
                putExtra(Intent.EXTRA_STREAM, uris[0])
            }
        } else {
            Intent(Intent.ACTION_SEND_MULTIPLE).apply {
                type = commonMimeType(attachments)
                putParcelableArrayListExtra(Intent.EXTRA_STREAM, uris)
            }
        }
        if (message.isNotEmpty()) intent.putExtra(Intent.EXTRA_TEXT, message)
        // Best effort: WhatsApp honours this extra to pre-select the chat on most versions.
        intent.putExtra("jid", "$phone@s.whatsapp.net")
        intent.setPackage(pkg)
        intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        val clip = ClipData.newRawUri("attachments", uris[0])
        uris.drop(1).forEach { clip.addItem(ClipData.Item(it)) }
        intent.clipData = clip
        uris.forEach { context.grantUriPermission(pkg, it, Intent.FLAG_GRANT_READ_URI_PERMISSION) }
        return intent
    }

    private fun commonMimeType(items: List<AttachmentInfo>): String {
        val majors = items.map { it.mimeType.substringBefore('/') }.toSet()
        return if (majors.size == 1) "${majors.first()}/*" else "*/*"
    }

    fun copyToClipboard(context: Context, label: String, text: String) {
        val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        cm.setPrimaryClip(ClipData.newPlainText(label, text))
    }

    /** Opens an attachment in any viewer app (used for document preview). */
    fun viewFile(context: Context, attachment: AttachmentInfo): Boolean = try {
        val uri = AttachmentStorage.uriFor(context, attachment.path)
        val view = Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, attachment.mimeType)
            addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        }
        context.startActivity(Intent.createChooser(view, "Open with").apply {
            if (context !is Activity) addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        })
        true
    } catch (e: Exception) {
        false
    }
}
