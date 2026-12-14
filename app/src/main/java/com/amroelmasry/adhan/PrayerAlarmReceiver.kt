package com.amroelmasry.adhan

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.os.Build

class PrayerAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val prayerName = intent.getStringExtra("prayer_name") ?: "الصلاة"
        val prefs = context.getSharedPreferences("adhan_settings", Context.MODE_PRIVATE)
        val soundId = prefs.getString("adhan_sound_uri", "adhan_1") ?: "adhan_1"
        val playIntent = Intent(context, AdhanPlaybackService::class.java)
            .setAction(AdhanPlaybackService.ACTION_PLAY)
            .putExtra(AdhanPlaybackService.EXTRA_SOUND_ID, soundId)
            .putExtra(AdhanPlaybackService.EXTRA_PRAYER_NAME, prayerName)
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) context.startForegroundService(playIntent)
            else context.startService(playIntent)
        } catch (_: Exception) { }
        AlarmScheduler.scheduleNextDays(context)
    }
}

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        when (intent.action) {
            Intent.ACTION_BOOT_COMPLETED,
            Intent.ACTION_TIME_CHANGED,
            Intent.ACTION_TIMEZONE_CHANGED,
            Intent.ACTION_DATE_CHANGED,
            Intent.ACTION_MY_PACKAGE_REPLACED -> {
                AlarmScheduler.cancelAll(context)
                AlarmScheduler.scheduleNextDays(context)
            }
        }
    }
}
