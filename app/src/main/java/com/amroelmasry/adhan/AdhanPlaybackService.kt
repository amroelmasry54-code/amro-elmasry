package com.amroelmasry.adhan

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.os.PowerManager
import androidx.core.app.NotificationCompat

class AdhanPlaybackService : Service() {
    private var player: MediaPlayer? = null
    private val mainHandler = Handler(Looper.getMainLooper())

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        val soundId = intent?.getStringExtra(EXTRA_SOUND_ID) ?: "adhan_1"
        val prayerName = intent?.getStringExtra(EXTRA_PRAYER_NAME) ?: "الصلاة"
        createChannel()
        val notification = buildNotification(prayerName)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
            startForeground(NOTIFICATION_ID, notification, ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK)
        } else {
            startForeground(NOTIFICATION_ID, notification)
        }
        Thread {
            AdhanAudioStore.downloadAll(applicationContext)
            val audio = AdhanAudioStore.file(applicationContext, soundId)
            mainHandler.post {
                if (!audio.exists()) {
                    stopSelf()
                    return@post
                }
                try {
                    player?.release()
                    player = MediaPlayer().apply {
                        setWakeMode(applicationContext, PowerManager.PARTIAL_WAKE_LOCK)
                        setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                        setDataSource(audio.absolutePath)
                        setOnCompletionListener { stopSelf() }
                        setOnErrorListener { _, _, _ -> stopSelf(); true }
                        prepare()
                        start()
                    }
                } catch (_: Exception) {
                    stopSelf()
                }
            }
        }.start()
        return START_NOT_STICKY
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val manager = getSystemService(NotificationManager::class.java)
            if (manager.getNotificationChannel(CHANNEL_ID) == null) {
                manager.createNotificationChannel(NotificationChannel(CHANNEL_ID, "تشغيل الأذان", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "يظهر أثناء تشغيل الأذان"
                    setSound(null, null)
                })
            }
        }
    }

    private fun buildNotification(prayerName: String): Notification {
        val stopIntent = Intent(this, AdhanPlaybackService::class.java).setAction(ACTION_STOP)
        val stopPending = PendingIntent.getService(this, 77, stopIntent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("حان الآن وقت صلاة $prayerName")
            .setContentText("الأذان يعمل الآن")
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .addAction(android.R.drawable.ic_media_pause, "إيقاف الأذان", stopPending)
            .build()
    }

    override fun onDestroy() {
        player?.stop()
        player?.release()
        player = null
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_PLAY = "com.amroelmasry.adhan.PLAY_ADHAN"
        const val ACTION_STOP = "com.amroelmasry.adhan.STOP_ADHAN"
        const val EXTRA_SOUND_ID = "sound_id"
        const val EXTRA_PRAYER_NAME = "prayer_name"
        private const val CHANNEL_ID = "adhan_playback"
        private const val NOTIFICATION_ID = 913
    }
}
