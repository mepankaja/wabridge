package com.nxthub.wabridge

import android.app.Application
import com.nxthub.wabridge.data.database.AppDatabase
import com.nxthub.wabridge.data.repository.Repository
import com.nxthub.wabridge.work.CampaignScheduler

class WABridgeApp : Application() {
    val database: AppDatabase by lazy { AppDatabase.get(this) }
    val repository: Repository by lazy { Repository(this, database) }

    override fun onCreate() {
        super.onCreate()
        CampaignScheduler.createChannel(this)
    }
}
