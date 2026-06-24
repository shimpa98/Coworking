package com.example.coworking

import android.app.Application
import com.example.coworking.notifications.NotificationHelper
import com.example.coworking.notifications.ReminderScheduler
import com.example.coworking.supabase.SupabaseClient

class CoworkingApp : Application() {
    override fun onCreate() {
        super.onCreate()
        // Раньше клиент создавался в Activity — сессия из хранилища могла не успеть загрузиться.
        SupabaseClient.client
        NotificationHelper.createChannels(this)
        ReminderScheduler.schedule(this)
    }
}
