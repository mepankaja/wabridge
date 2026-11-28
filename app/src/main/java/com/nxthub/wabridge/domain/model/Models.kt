package com.nxthub.wabridge.domain.model

import com.nxthub.wabridge.data.database.entities.Contact

object CampaignStatus {
    const val DRAFT = "DRAFT"
    const val PENDING = "PENDING"
    const val IN_PROGRESS = "IN_PROGRESS"
    const val PAUSED = "PAUSED"
    const val COMPLETED = "COMPLETED"
    const val STOPPED = "STOPPED"

    fun label(status: String): String = when (status) {
        DRAFT -> "Draft"
        PENDING -> "Pending"
        IN_PROGRESS -> "In Progress"
        PAUSED -> "Paused"
        COMPLETED -> "Completed"
        STOPPED -> "Stopped"
        else -> status
    }
}

object RecipientStatus {
    const val PENDING = "PENDING"
    const val SENT = "SENT"
    const val SKIPPED = "SKIPPED"
}

object WhatsAppPref {
    const val AUTO = "AUTO"
    const val WHATSAPP = "WHATSAPP"
    const val BUSINESS = "BUSINESS"
}

object ThemePref {
    const val LIGHT = "LIGHT"
    const val DARK = "DARK"
    const val SYSTEM = "SYSTEM"
}

/** A file attached to a campaign or template (app-private copy). */
data class AttachmentInfo(
    val path: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long
)

data class ParsedPhone(
    val countryCode: String,
    val national: String,
    /** Full international number, digits only. */
    val full: String
)

data class Selection(
    val all: Boolean = false,
    val groupIds: Set<Long> = emptySet(),
    val contactIds: Set<Long> = emptySet(),
    val excludedIds: Set<Long> = emptySet()
)

data class ResolvedRecipient(
    val contact: Contact,
    val groupName: String
)

data class ImportRow(
    val name: String,
    val phone: String,
    val countryCode: String = "",
    val email: String = "",
    val notes: String = "",
    val groups: List<String> = emptyList()
)

data class ImportResult(
    val added: Int,
    val duplicates: Int,
    val invalid: Int,
    val groupsCreated: Int
)
