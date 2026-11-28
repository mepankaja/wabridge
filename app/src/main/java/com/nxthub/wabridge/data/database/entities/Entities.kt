package com.nxthub.wabridge.data.database.entities

import androidx.room.Entity
import androidx.room.ForeignKey
import androidx.room.Index
import androidx.room.PrimaryKey

@Entity(
    tableName = "contacts",
    indices = [Index(value = ["whatsappNumber"], unique = true), Index(value = ["name"])]
)
data class Contact(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    /** National part of the number, digits only. */
    val mobile: String,
    /** Country calling code, digits only (may be empty when unknown). */
    val countryCode: String,
    val email: String = "",
    val notes: String = "",
    /** Full international number, digits only, e.g. 919876543210. Used for wa.me links. Unique. */
    val whatsappNumber: String,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(tableName = "contact_groups")
data class ContactGroup(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val description: String = "",
    val icon: String = "groups",
    val color: Int,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "group_memberships",
    primaryKeys = ["groupId", "contactId"],
    foreignKeys = [
        ForeignKey(
            entity = ContactGroup::class,
            parentColumns = ["id"],
            childColumns = ["groupId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = Contact::class,
            parentColumns = ["id"],
            childColumns = ["contactId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["contactId"])]
)
data class GroupMembership(
    val groupId: Long,
    val contactId: Long
)

@Entity(
    tableName = "broadcast_campaigns",
    indices = [Index(value = ["status"]), Index(value = ["createdAt"])]
)
data class BroadcastCampaign(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val name: String,
    val message: String,
    val status: String = "DRAFT",
    val createdAt: Long = System.currentTimeMillis(),
    val scheduledAt: Long? = null,
    // Recipient selection (kept so a draft can be reopened and edited)
    val selectAll: Boolean = false,
    val groupIds: String = "",
    val groupNames: String = "",
    val contactIds: String = "",
    val excludedIds: String = ""
)

@Entity(
    tableName = "broadcast_recipients",
    foreignKeys = [
        ForeignKey(
            entity = BroadcastCampaign::class,
            parentColumns = ["id"],
            childColumns = ["campaignId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["campaignId"]), Index(value = ["campaignId", "position"])]
)
data class BroadcastRecipient(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val campaignId: Long,
    /** Snapshot reference; contact may be deleted later, so no foreign key. */
    val contactId: Long?,
    val name: String,
    /** Full international number, digits only. */
    val phone: String,
    val groupName: String = "",
    val position: Int,
    /** PENDING, SENT (user-confirmed) or SKIPPED. */
    val status: String = "PENDING",
    val actedAt: Long? = null
)

@Entity(tableName = "message_templates", indices = [Index(value = ["category"])])
data class MessageTemplate(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val title: String,
    val category: String = "General",
    val body: String,
    val isDefault: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

@Entity(
    tableName = "attachments",
    foreignKeys = [
        ForeignKey(
            entity = BroadcastCampaign::class,
            parentColumns = ["id"],
            childColumns = ["campaignId"],
            onDelete = ForeignKey.CASCADE
        ),
        ForeignKey(
            entity = MessageTemplate::class,
            parentColumns = ["id"],
            childColumns = ["templateId"],
            onDelete = ForeignKey.CASCADE
        )
    ],
    indices = [Index(value = ["campaignId"]), Index(value = ["templateId"])]
)
data class Attachment(
    @PrimaryKey(autoGenerate = true) val id: Long = 0,
    val campaignId: Long? = null,
    val templateId: Long? = null,
    /** Absolute path of the app-private copy of the file. */
    val filePath: String,
    val name: String,
    val mimeType: String,
    val sizeBytes: Long
)

@Entity(tableName = "app_settings")
data class AppSettings(
    @PrimaryKey val id: Int = 1,
    /** AUTO, WHATSAPP or BUSINESS */
    val whatsappPref: String = "AUTO",
    val defaultCountryCode: String = "91",
    /** LIGHT, DARK or SYSTEM */
    val themePref: String = "LIGHT",
    val importApplyDefaultCountryCode: Boolean = true,
    val importMergeDuplicates: Boolean = true
)
