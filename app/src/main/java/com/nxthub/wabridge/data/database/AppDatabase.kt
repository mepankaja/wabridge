package com.nxthub.wabridge.data.database

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import androidx.sqlite.db.SupportSQLiteDatabase
import com.nxthub.wabridge.data.database.dao.AttachmentDao
import com.nxthub.wabridge.data.database.dao.CampaignDao
import com.nxthub.wabridge.data.database.dao.ContactDao
import com.nxthub.wabridge.data.database.dao.GroupDao
import com.nxthub.wabridge.data.database.dao.SettingsDao
import com.nxthub.wabridge.data.database.dao.TemplateDao
import com.nxthub.wabridge.data.database.entities.AppSettings
import com.nxthub.wabridge.data.database.entities.Attachment
import com.nxthub.wabridge.data.database.entities.BroadcastCampaign
import com.nxthub.wabridge.data.database.entities.BroadcastRecipient
import com.nxthub.wabridge.data.database.entities.Contact
import com.nxthub.wabridge.data.database.entities.ContactGroup
import com.nxthub.wabridge.data.database.entities.GroupMembership
import com.nxthub.wabridge.data.database.entities.MessageTemplate

@Database(
    entities = [
        Contact::class,
        ContactGroup::class,
        GroupMembership::class,
        BroadcastCampaign::class,
        BroadcastRecipient::class,
        MessageTemplate::class,
        Attachment::class,
        AppSettings::class
    ],
    version = 1,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun contactDao(): ContactDao
    abstract fun groupDao(): GroupDao
    abstract fun campaignDao(): CampaignDao
    abstract fun templateDao(): TemplateDao
    abstract fun attachmentDao(): AttachmentDao
    abstract fun settingsDao(): SettingsDao

    companion object {
        const val NAME = "wabridge.db"
        const val SCHEMA_VERSION = 1

        @Volatile
        private var instance: AppDatabase? = null

        fun get(context: Context): AppDatabase =
            instance ?: synchronized(this) {
                instance ?: build(context.applicationContext).also { instance = it }
            }

        fun closeInstance() {
            synchronized(this) {
                instance?.close()
                instance = null
            }
        }

        private fun build(context: Context): AppDatabase =
            Room.databaseBuilder(context, AppDatabase::class.java, NAME)
                .addCallback(SeedCallback)
                .build()
    }

    private object SeedCallback : RoomDatabase.Callback() {
        override fun onCreate(db: SupportSQLiteDatabase) {
            super.onCreate(db)
            db.execSQL(
                "INSERT INTO app_settings (id, whatsappPref, defaultCountryCode, themePref, " +
                    "importApplyDefaultCountryCode, importMergeDuplicates) VALUES (1, 'AUTO', '91', 'LIGHT', 1, 1)"
            )
            val now = System.currentTimeMillis()
            val templates = listOf(
                Triple(
                    "Welcome", "General",
                    "Hello {name}, welcome! We're happy to have you with us. Reply to this message any time if you need help."
                ),
                Triple(
                    "Announcement", "Announcements",
                    "Hello {name}, we have an *exciting announcement* for you! \uD83C\uDF89 Stay tuned for more details very soon."
                ),
                Triple(
                    "Festival Greetings", "Greetings",
                    "Dear {name}, wishing you and your family a very happy festival filled with joy, peace and prosperity! \uD83E\uDE94"
                ),
                Triple(
                    "Promotional Offer", "Promotions",
                    "Hi {name}, enjoy a special offer made just for you! \uD83C\uDF81 Visit https://example.com to know more. Offer valid for a limited time."
                ),
                Triple(
                    "Important Notice", "Notices",
                    "Dear {name}, this is an *important notice*. Please read carefully and get in touch if you have any questions."
                ),
                Triple(
                    "Payment Reminder", "Payments",
                    "Hello {name}, this is a friendly reminder that your payment is due. Please complete it at your earliest convenience. Thank you! \uD83D\uDE4F"
                )
            )
            templates.forEach { (title, category, body) ->
                db.execSQL(
                    "INSERT INTO message_templates (title, category, body, isDefault, createdAt) VALUES (?, ?, ?, 1, ?)",
                    arrayOf<Any?>(title, category, body, now)
                )
            }
        }
    }
}
