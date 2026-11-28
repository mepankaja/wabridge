package com.nxthub.wabridge.data.repository

import android.content.Context
import androidx.room.withTransaction
import com.nxthub.wabridge.data.database.AppDatabase
import com.nxthub.wabridge.data.database.dao.CampaignWithStats
import com.nxthub.wabridge.data.database.dao.GroupWithCount
import com.nxthub.wabridge.data.database.entities.AppSettings
import com.nxthub.wabridge.data.database.entities.Attachment
import com.nxthub.wabridge.data.database.entities.BroadcastCampaign
import com.nxthub.wabridge.data.database.entities.BroadcastRecipient
import com.nxthub.wabridge.data.database.entities.Contact
import com.nxthub.wabridge.data.database.entities.ContactGroup
import com.nxthub.wabridge.data.database.entities.GroupMembership
import com.nxthub.wabridge.data.database.entities.MessageTemplate
import com.nxthub.wabridge.domain.model.AttachmentInfo
import com.nxthub.wabridge.domain.model.CampaignStatus
import com.nxthub.wabridge.domain.model.ImportResult
import com.nxthub.wabridge.domain.model.ImportRow
import com.nxthub.wabridge.domain.model.RecipientStatus
import com.nxthub.wabridge.domain.model.ResolvedRecipient
import com.nxthub.wabridge.utils.AttachmentStorage
import com.nxthub.wabridge.utils.PhoneUtils
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

sealed class SaveContactResult {
    data class Saved(val id: Long) : SaveContactResult()
    data class Duplicate(val existing: Contact) : SaveContactResult()
}

val GROUP_COLORS = listOf(
    0xFF6750A4.toInt(), 0xFF1E88E5.toInt(), 0xFF00897B.toInt(), 0xFFE53935.toInt(),
    0xFFF4511E.toInt(), 0xFF8E24AA.toInt(), 0xFF3949AB.toInt(), 0xFF6D4C41.toInt()
)

class Repository(private val context: Context, private val db: AppDatabase) {
    private val contactDao = db.contactDao()
    private val groupDao = db.groupDao()
    private val campaignDao = db.campaignDao()
    private val templateDao = db.templateDao()
    private val attachmentDao = db.attachmentDao()
    private val settingsDao = db.settingsDao()

    val database: AppDatabase get() = db
    val appContext: Context get() = context

    // ---------- streams ----------
    val contacts: Flow<List<Contact>> = contactDao.observeAll()
    val contactCount: Flow<Int> = contactDao.observeCount()
    val groupsWithCount: Flow<List<GroupWithCount>> = groupDao.observeWithCounts()
    val groups: Flow<List<ContactGroup>> = groupsWithCount.map { list -> list.map { it.group } }
    val groupCount: Flow<Int> = groupDao.observeCount()
    val memberships: Flow<List<GroupMembership>> = groupDao.observeMemberships()
    val campaigns: Flow<List<CampaignWithStats>> = campaignDao.observeAllWithStats()
    val recentCampaigns: Flow<List<CampaignWithStats>> = campaignDao.observeRecent(5)
    val campaignCount: Flow<Int> = campaignDao.observeCount()
    val sentTotal: Flow<Int> = campaignDao.observeSentTotal()
    val templates: Flow<List<MessageTemplate>> = templateDao.observeAll()
    val settings: Flow<AppSettings> = settingsDao.observe().map { it ?: AppSettings() }

    suspend fun getSettings(): AppSettings = settingsDao.get() ?: AppSettings()

    suspend fun updateSettings(transform: (AppSettings) -> AppSettings) {
        settingsDao.upsert(transform(getSettings()).copy(id = 1))
    }

    // ---------- contacts ----------
    suspend fun getContact(id: Long): Contact? = contactDao.get(id)

    suspend fun getAllContacts(): List<Contact> = contactDao.getAll()

    suspend fun getGroupIdsForContact(id: Long): List<Long> = groupDao.getGroupIdsForContact(id)

    suspend fun saveContact(contact: Contact, groupIds: Set<Long>): SaveContactResult = db.withTransaction {
        val existing = contactDao.findByNumber(contact.whatsappNumber)
        if (existing != null && existing.id != contact.id) {
            return@withTransaction SaveContactResult.Duplicate(existing)
        }
        val id = if (contact.id == 0L) {
            contactDao.insert(contact)
        } else {
            contactDao.update(contact)
            contact.id
        }
        groupDao.clearForContact(id)
        if (groupIds.isNotEmpty()) groupDao.addMembers(groupIds.map { GroupMembership(it, id) })
        SaveContactResult.Saved(id)
    }

    suspend fun deleteContacts(ids: Collection<Long>) = db.withTransaction {
        ids.chunked(500).forEach { contactDao.deleteByIds(it) }
    }

    suspend fun addContactsToGroup(groupId: Long, contactIds: Collection<Long>) = db.withTransaction {
        groupDao.addMembers(contactIds.map { GroupMembership(groupId, it) })
    }

    suspend fun importContacts(
        rows: List<ImportRow>,
        defaultCountryCode: String,
        applyDefaultCountryCode: Boolean,
        mergeDuplicates: Boolean,
        targetGroupId: Long?
    ): ImportResult = db.withTransaction {
        var added = 0
        var duplicates = 0
        var invalid = 0
        var groupsCreated = 0
        val groupCache = groupDao.getAll().associateBy { it.name.lowercase() }.toMutableMap()

        suspend fun groupId(name: String): Long {
            val key = name.lowercase()
            groupCache[key]?.let { return it.id }
            val group = ContactGroup(name = name, color = GROUP_COLORS[groupCache.size % GROUP_COLORS.size])
            val id = groupDao.insert(group)
            groupCache[key] = group.copy(id = id)
            groupsCreated++
            return id
        }

        for (row in rows) {
            val cc = when {
                row.countryCode.isNotBlank() -> row.countryCode
                applyDefaultCountryCode -> defaultCountryCode
                else -> ""
            }
            val parsed = PhoneUtils.parse(cc, row.phone)
            if (parsed == null) {
                invalid++
                continue
            }
            val contact = Contact(
                name = row.name.trim().ifBlank { "+${parsed.full}" },
                mobile = parsed.national,
                countryCode = parsed.countryCode,
                email = row.email.trim(),
                notes = row.notes.trim(),
                whatsappNumber = parsed.full
            )
            var id = contactDao.insertIgnore(contact)
            val isNew = id != -1L
            if (isNew) {
                added++
            } else {
                duplicates++
                id = contactDao.findByNumber(parsed.full)?.id ?: continue
            }
            if (isNew || mergeDuplicates) {
                val ids = row.groups.map { groupId(it) }.toMutableSet()
                if (targetGroupId != null) ids.add(targetGroupId)
                if (ids.isNotEmpty()) groupDao.addMembers(ids.map { GroupMembership(it, id) })
            }
        }
        ImportResult(added, duplicates, invalid, groupsCreated)
    }

    // ---------- groups ----------
    suspend fun getGroup(id: Long): ContactGroup? = groupDao.get(id)

    suspend fun getAllGroups(): List<ContactGroup> = groupDao.getAll()

    suspend fun getAllMemberships(): List<GroupMembership> = groupDao.getAllMemberships()

    suspend fun groupNameExists(name: String, excludeId: Long): Boolean =
        groupDao.countByName(name.trim(), excludeId) > 0

    suspend fun saveGroup(group: ContactGroup): Long =
        if (group.id == 0L) groupDao.insert(group) else {
            groupDao.update(group)
            group.id
        }

    /** Deleting a group only removes memberships; contacts are kept. */
    suspend fun deleteGroup(group: ContactGroup) = groupDao.delete(group)

    fun observeMemberIds(groupId: Long): Flow<List<Long>> = groupDao.observeMemberIds(groupId)

    suspend fun removeMembers(groupId: Long, contactIds: Collection<Long>) = db.withTransaction {
        contactIds.chunked(500).forEach { groupDao.removeMembers(groupId, it) }
    }

    suspend fun moveMembers(fromGroupId: Long, toGroupId: Long, contactIds: Collection<Long>) = db.withTransaction {
        groupDao.addMembers(contactIds.map { GroupMembership(toGroupId, it) })
        contactIds.chunked(500).forEach { groupDao.removeMembers(fromGroupId, it) }
    }

    // ---------- campaigns ----------
    suspend fun getCampaign(id: Long): BroadcastCampaign? = campaignDao.get(id)

    fun observeCampaign(id: Long): Flow<CampaignWithStats?> = campaignDao.observeWithStats(id)

    fun observeRecipients(id: Long): Flow<List<BroadcastRecipient>> = campaignDao.observeRecipients(id)

    fun observeCampaignAttachments(id: Long): Flow<List<Attachment>> = attachmentDao.observeForCampaign(id)

    suspend fun getCampaignAttachments(id: Long): List<Attachment> = attachmentDao.getForCampaign(id)

    suspend fun saveDraft(campaign: BroadcastCampaign, attachments: List<AttachmentInfo>): Long = db.withTransaction {
        val id = upsertCampaign(campaign)
        replaceCampaignAttachments(id, attachments)
        id
    }

    /** Creates the campaign together with its recipient snapshot (the queue). */
    suspend fun createCampaign(
        campaign: BroadcastCampaign,
        recipients: List<ResolvedRecipient>,
        attachments: List<AttachmentInfo>
    ): Long = db.withTransaction {
        val id = upsertCampaign(campaign)
        replaceCampaignAttachments(id, attachments)
        campaignDao.deleteRecipients(id)
        campaignDao.insertRecipients(
            recipients.mapIndexed { index, r ->
                BroadcastRecipient(
                    campaignId = id,
                    contactId = r.contact.id,
                    name = r.contact.name,
                    phone = r.contact.whatsappNumber,
                    groupName = r.groupName,
                    position = index
                )
            }
        )
        id
    }

    private suspend fun upsertCampaign(campaign: BroadcastCampaign): Long =
        if (campaign.id == 0L) campaignDao.insert(campaign) else {
            campaignDao.update(campaign)
            campaign.id
        }

    private suspend fun replaceCampaignAttachments(campaignId: Long, attachments: List<AttachmentInfo>) {
        attachmentDao.deleteForCampaign(campaignId)
        if (attachments.isNotEmpty()) {
            attachmentDao.insertAll(
                attachments.map {
                    Attachment(
                        campaignId = campaignId, filePath = it.path, name = it.name,
                        mimeType = it.mimeType, sizeBytes = it.sizeBytes
                    )
                }
            )
        }
    }

    suspend fun setCampaignStatus(id: Long, status: String) = campaignDao.setStatus(id, status)

    suspend fun setRecipientStatus(recipientId: Long, status: String) {
        val at = if (status == RecipientStatus.PENDING) null else System.currentTimeMillis()
        campaignDao.setRecipientStatus(recipientId, status, at)
    }

    suspend fun countPending(campaignId: Long): Int = campaignDao.countPending(campaignId)

    /** Retry: skipped recipients go back to pending and the campaign continues. */
    suspend fun retryCampaign(id: Long) = db.withTransaction {
        campaignDao.resetSkipped(id)
        campaignDao.setStatus(id, CampaignStatus.IN_PROGRESS)
    }

    suspend fun deleteCampaign(id: Long) {
        campaignDao.delete(id)
        cleanupFiles()
    }

    // ---------- templates ----------
    suspend fun getTemplate(id: Long): MessageTemplate? = templateDao.get(id)

    suspend fun getTemplateAttachments(id: Long): List<Attachment> = attachmentDao.getForTemplate(id)

    suspend fun saveTemplate(template: MessageTemplate, attachments: List<AttachmentInfo>): Long = db.withTransaction {
        val id = if (template.id == 0L) templateDao.insert(template) else {
            templateDao.update(template)
            template.id
        }
        attachmentDao.deleteForTemplate(id)
        if (attachments.isNotEmpty()) {
            attachmentDao.insertAll(
                attachments.map {
                    Attachment(
                        templateId = id, filePath = it.path, name = it.name,
                        mimeType = it.mimeType, sizeBytes = it.sizeBytes
                    )
                }
            )
        }
        id
    }

    suspend fun deleteTemplate(id: Long) {
        templateDao.delete(id)
        cleanupFiles()
    }

    private suspend fun cleanupFiles() {
        AttachmentStorage.cleanup(context, attachmentDao.getAllPaths().toSet())
    }
}

fun Attachment.toInfo() = AttachmentInfo(filePath, name, mimeType, sizeBytes)
