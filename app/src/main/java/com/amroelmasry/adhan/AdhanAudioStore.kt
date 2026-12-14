package com.amroelmasry.adhan

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.widget.Toast
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class AdhanAudioOption(val id: String, val title: String, val url: String)

object AdhanAudioStore {
    val options = listOf(
        AdhanAudioOption("adhan_1", "أذان 1 – تسجيل كامل (2:35)", "https://commons.wikimedia.org/wiki/Special:Redirect/file/Beautiful_adhan.ogg"),
        AdhanAudioOption("adhan_2", "أذان 2 – تسجيل كامل (1:42)", "https://commons.wikimedia.org/wiki/Special:Redirect/file/Muslim_calling_to_prayer.ogg")
    )
    private var previewPlayer: MediaPlayer? = null

    fun file(context: Context, id: String): File = File(context.filesDir, "$id.ogg")
    fun isReady(context: Context): Boolean = options.all { file(context, it.id).exists() && file(context, it.id).length() > 1000 }

    @Synchronized
    fun downloadAll(context: Context) {
        options.forEach { option ->
            val target = file(context, option.id)
            if (target.exists() && target.length() > 1000) return@forEach
            var connection: HttpURLConnection? = null
            try {
                connection = (URL(option.url).openConnection() as HttpURLConnection).apply {
                    connectTimeout = 15000
                    readTimeout = 30000
                    requestMethod = "GET"
                    setRequestProperty("User-Agent", "AdhanAmro/1.0")
                }
                connection.connect()
                if (connection.responseCode !in 200..299) throw IllegalStateException("HTTP ${connection.responseCode}")
                val temp = File(context.filesDir, "${option.id}.download")
                connection.inputStream.use { input -> temp.outputStream().use { output -> input.copyTo(output) } }
                if (temp.length() > 1000) {
                    if (target.exists()) target.delete()
                    temp.renameTo(target)
                } else temp.delete()
            } catch (_: Exception) {
                File(context.filesDir, "${option.id}.download").delete()
            } finally {
                connection?.disconnect()
            }
        }
    }

    fun preview(context: Context, id: String) {
        val audio = file(context, id)
        if (!audio.exists()) {
            Toast.makeText(context, "الأذان لسه بيتحمّل. افتح التطبيق مع الإنترنت وجرب تاني.", Toast.LENGTH_LONG).show()
            Thread { downloadAll(context.applicationContext) }.start()
            return
        }
        try {
            previewPlayer?.release()
            previewPlayer = MediaPlayer().apply {
                setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_MUSIC).build())
                setDataSource(audio.absolutePath)
                setOnCompletionListener { it.release(); if (previewPlayer === it) previewPlayer = null }
                setOnErrorListener { player, _, _ -> player.release(); if (previewPlayer === player) previewPlayer = null; true }
                prepare()
                start()
            }
        } catch (_: Exception) {
            previewPlayer?.release()
            previewPlayer = null
            Toast.makeText(context, "تعذر تشغيل التسجيل.", Toast.LENGTH_SHORT).show()
        }
    }
}
