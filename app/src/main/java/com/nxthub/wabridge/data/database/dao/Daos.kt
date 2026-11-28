package com.nxthub.wabridge.data.database.dao

import androidx.room.Dao
import androidx.room.Delete
import androidx.room.Embedded
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.nxthub.wabridge.data.database.entities.AppSettings
import com.nxthub.wabridge.data.database.entities.Attachment
import com.nxthub.wabridge.data.database.entities.BroadcastCampaign
import com.nxthub.wabridge.data.database.entities.BroadcastRecipient
import com.nxthub.wabridge.data.database.entities.Contact
import com.nxthub.wabridge.data.database.entities.ContactGroup
import com.nxthub.wabridge.data.database.entities.GroupMembership
import com.nxthub.wabridge.data.database.entities.MessageTemplate
import kotlinx.coroutines.flow.Flow

data class GroupWithCount(
    @Embedded val group: ContactGroup,
    val memberCount: Int
)

data class CampaignWithStats(
    @Embedded val campaign: BroadcastCampaign,
    val total: Int,
    val sent: Int,
    val skipped: Int,
    val attachmentCount: Int
) {
    val pending: Int get() = total - sent - skipped
}

@Dao
interface ContactDao {
    @Query("SELECT * FROM contacts ORDER BY name COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<Contact>>

    @Query("SELECT COUNT(*) FROM contacts")
    fun observeCount(): Flow<Int>

    @Query("SELECT * FROM contacts WHERE id = :id")
    suspend fun get(id: Long): Contact?

    @Query("SELECT * FROM contacts WHERE whatsappNumber = :number LIMIT 1")
    suspend fun findByNumber(number: String): Contact?

    @Query("SELECT * FROM contacts ORDER BY name COLLATE NOCASE ASC")
    suspend fun getAll(): List<Contact>

    @Query("SELECT * FROM contacts WHERE id IN (:ids)")
    suspend fun getByIds(ids: List<Long>): List<Contact>

    @Insert(onConflict = OnConflictStrategy.ABORT)
    suspend fun insert(contact: Contact): Long

    /** Returns -1 when the number already exists. */
    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun insertIgnore(contact: Contact): Long

    @Update
    suspend fun update(contact: Contact)

    @Delete
    suspend fun delete(contact: Contact)

    @Query("DELETE FROM contacts WHERE id IN (:ids)")
    suspend fun deleteByIds(ids: List<Long>)
}

@Dao
interface GroupDao {
    @Query(
        "SELECT g.*, (SELECT COUNT(*) FROM group_memberships m WHERE m.groupId = g.id) AS memberCount " +
            "FROM contact_groups g ORDER BY g.name COLLATE NOCASE ASC"
    )
    fun observeWithCounts(): Flow<List<GroupWithCount>>

    @Query("SELECT COUNT(*) FROM contact_groups")
    fun observeCount(): Flow<Int>

    @Query("SELECT * FROM contact_groups WHERE id = :id")
    suspend fun get(id: Long): ContactGroup?

    @Query("SELECT * FROM contact_groups")
    suspend fun getAll(): List<ContactGroup>

    @Query("SELECT COUNT(*) FROM contact_groups WHERE LOWER(name) = LOWER(:name) AND id != :excludeId")
    suspend fun countByName(name: String, excludeId: Long): Int

    @Insert
    suspend fun insert(group: ContactGroup): Long

    @Update
    suspend fun update(group: ContactGroup)

    @Delete
    suspend fun delete(group: ContactGroup)

    @Query("SELECT * FROM group_memberships")
    fun observeMemberships(): Flow<List<GroupMembership>>

    @Query("SELECT contactId FROM group_memberships WHERE groupId = :groupId")
    fun observeMemberIds(groupId: Long): Flow<List<Long>>

    @Query("SELECT * FROM group_memberships")
    suspend fun getAllMemberships(): List<GroupMembership>

    @Query("SELECT groupId FROM group_memberships WHERE contactId = :contactId")
    suspend fun getGroupIdsForContact(contactId: Long): List<Long>

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addMembers(memberships: List<GroupMembership>)

    @Query("DELETE FROM group_memberships WHERE groupId = :groupId AND contactId IN (:contactIds)")
    suspend fun removeMembers(groupId: Long, contactIds: List<Long>)

    @Query("DELETE FROM group_memberships WHERE contactId = :contactId")
    suspend fun clearForContact(contactId: Long)
}

@Dao
interface CampaignDao {
    @Query(
        "SELECT c.*, " +
            "(SELECT COUNT(*) FROM broadcast_recipients r WHERE r.campaignId = c.id) AS total, " +
            "(SELECT COUNT(*) FROM broadcast_recipients r WHERE r.campaignId = c.id AND r.status = 'SENT') AS sent, " +
            "(SELECT COUNT(*) FROM broadcast_recipients r WHERE r.campaignId = c.id AND r.status = 'SKIPPED') AS skipped, " +
            "(SELECT COUNT(*) FROM attachments a WHERE a.campaignId = c.id) AS attachmentCount " +
            "FROM broadcast_campaigns c ORDER BY c.createdAt DESC"
    )
    fun observeAllWithStats(): Flow<List<CampaignWithStats>>

    @Query(
        "SELECT c.*, " +
            "(SELECT COUNT(*) FROM broadcast_recipients r WHERE r.campaignId = c.id) AS total, " +
            "(SELECT COUNT(*) FROM broadcast_recipients r WHERE r.campaignId = c.id AND r.status = 'SENT') AS sent, " +
            "(SELECT COUNT(*) FROM broadcast_recipients r WHERE r.campaignId = c.id AND r.status = 'SKIPPED') AS skipped, " +
            "(SELECT COUNT(*) FROM attachments a WHERE a.campaignId = c.id) AS attachmentCount " +
            "FROM broadcast_campaigns c ORDER BY c.createdAt DESC LIMIT :limit"
    )
    fun observeRecent(limit: Int): Flow<List<CampaignWithStats>>

    @Query(
        "SELECT c.*, " +
            "(SELECT COUNT(*) FROM broadcast_recipients r WHERE r.campaignId = c.id) AS total, " +
            "(SELECT COUNT(*) FROM broadcast_recipients r WHERE r.campaignId = c.id AND r.status = 'SENT') AS sent, " +
            "(SELECT COUNT(*) FROM broadcast_recipients r WHERE r.campaignId = c.id AND r.status = 'SKIPPED') AS skipped, " +
            "(SELECT COUNT(*) FROM attachments a WHERE a.campaignId = c.id) AS attachmentCount " +
            "FROM broadcast_campaigns c WHERE c.id = :id"
    )
    fun observeWithStats(id: Long): Flow<CampaignWithStats?>

    @Query("SELECT COUNT(*) FROM broadcast_campaigns")
    fun observeCount(): Flow<Int>

    @Query("SELECT COUNT(*) FROM broadcast_recipients WHERE status = 'SENT'")
    fun observeSentTotal(): Flow<Int>

    @Query("SELECT * FROM broadcast_campaigns WHERE id = :id")
    suspend fun get(id: Long): BroadcastCampaign?

    @Insert
    suspend fun insert(campaign: BroadcastCampaign): Long

    @Update
    suspend fun update(campaign: BroadcastCampaign)

    @Query("DELETE FROM broadcast_campaigns WHERE id = :id")
    suspend fun delete(id: Long)

    @Query("UPDATE broadcast_campaigns SET status = :status WHERE id = :id")
    suspend fun setStatus(id: Long, status: String)

    @Query("SELECT * FROM broadcast_recipients WHERE campaignId = :campaignId ORDER BY position ASC")
    fun observeRecipients(campaignId: Long): Flow<List<BroadcastRecipient>>

    @Insert
    suspend fun insertRecipients(recipients: List<BroadcastRecipient>)

    @Query("DELETE FROM broadcast_recipients WHERE campaignId = :campaignId")
    suspend fun deleteRecipients(campaignId: Long)

    @Query("UPDATE broadcast_recipients SET status = :status, actedAt = :at WHERE id = :id")
    suspend fun setRecipientStatus(id: Long, status: String, at: Long?)

    @Query(
        "UPDATE broadcast_recipients SET status = 'PENDING', actedAt = NULL " +
            "WHERE campaignId = :campaignId AND status = 'SKIPPED'"
    )
    suspend fun resetSkipped(campaignId: Long)

    @Query("SELECT COUNT(*) FROM broadcast_recipients WHERE campaignId = :campaignId AND status = 'PENDING'")
    suspend fun countPending(campaignId: Long): Int
}

@Dao
interface TemplateDao {
    @Query("SELECT * FROM message_templates ORDER BY category COLLATE NOCASE ASC, title COLLATE NOCASE ASC")
    fun observeAll(): Flow<List<MessageTemplate>>

    @Query("SELECT * FROM message_templates WHERE id = :id")
    suspend fun get(id: Long): MessageTemplate?

    @Insert
    suspend fun insert(template: MessageTemplate): Long

    @Update
    suspend fun update(template: MessageTemplate)

    @Query("DELETE FROM message_templates WHERE id = :id")
    suspend fun delete(id: Long)
}

@Dao
interface AttachmentDao {
    @Query("SELECT * FROM attachments WHERE campaignId = :id ORDER BY id ASC")
    fun observeForCampaign(id: Long): Flow<List<Attachment>>

    @Query("SELECT * FROM attachments WHERE campaignId = :id ORDER BY id ASC")
    suspend fun getForCampaign(id: Long): List<Attachment>

    @Query("SELECT * FROM attachments WHERE templateId = :id ORDER BY id ASC")
    suspend fun getForTemplate(id: Long): List<Attachment>

    @Insert
    suspend fun insertAll(attachments: List<Attachment>)

    @Query("DELETE FROM attachments WHERE campaignId = :id")
    suspend fun deleteForCampaign(id: Long)

    @Query("DELETE FROM attachments WHERE templateId = :id")
    suspend fun deleteForTemplate(id: Long)

    @Query("SELECT filePath FROM attachments")
    suspend fun getAllPaths(): List<String>
}

@Dao
interface SettingsDao {
    @Query("SELECT * FROM app_settings WHERE id = 1")
    fun observe(): Flow<AppSettings?>

    @Query("SELECT * FROM app_settings WHERE id = 1")
    suspend fun get(): AppSettings?

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsert(settings: AppSettings)
}
