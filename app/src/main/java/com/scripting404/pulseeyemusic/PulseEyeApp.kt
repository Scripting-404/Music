package com.scripting404.pulseeyemusic

import android.app.Application
import android.app.NotificationChannel
import android.app.NotificationManager
import android.os.Build
import com.scripting404.pulseeyemusic.data.AppPrefs

class PulseEyeApp : Application() {
    override fun onCreate() {
        super.onCreate()
        AppPrefs.init(this)
        createNotificationChannels()
    }

    private fun createNotificationChannels() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val nm = getSystemService(NotificationManager::class.java) ?: return
            val playback = NotificationChannel(
                CHANNEL_PLAYBACK,
                getString(R.string.notif_channel_playback),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setShowBadge(false)
            }
            val overlay = NotificationChannel(
                CHANNEL_OVERLAY,
                getString(R.string.notif_channel_overlay),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                setShowBadge(false)
            }
            nm.createNotificationChannel(playback)
            nm.createNotificationChannel(overlay)
        }
    }

    companion object {
        const val CHANNEL_PLAYBACK = "pulseeye_playback"
        const val CHANNEL_OVERLAY = "pulseeye_overlay"
    }
}
