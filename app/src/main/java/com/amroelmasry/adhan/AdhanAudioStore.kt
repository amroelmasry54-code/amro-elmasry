package com.amroelmasry.adhan

import android.content.Context
import android.media.AudioAttributes
import android.media.MediaPlayer
import android.widget.Toast
import java.io.File
import java.net.HttpURLConnection
import java.net.URL

data class AdhanAudioOption(val id: String, val title: String, val url: String, val extension: String = "ogg")

object AdhanAudioStore {
    val options = listOf(
        AdhanAudioOption("adhan_1", "أذان 1 – تسجيل كامل (2:35)", "https://commons.wikimedia.org/wiki/Special:Redirect/file/Beautiful_adhan.ogg"),
        AdhanAudioOption("adhan_2", "أذان 2 – تسجيل كامل (1:42)", "https://commons.wikimedia.org/wiki/Special:Redirect/file/Muslim_calling_to_prayer.ogg"),
        AdhanAudioOption("mishary_alafasy", "الشيخ مشاري راشد العفاسي", "https://raw.githubusercontent.com/Kiwifu/adhan-mp3/main/Mishary_Rashid_Alafasy_1_-_Kuwait_%28%D9%85%D8%B4%D8%A7%D8%B1%D9%8A_%D8%B1%D8%A7%D8%B4%D8%AF_%D8%A7%D9%84%D8%B9%D9%81%D8%A7%D8%B3%D9%8A_-_%D8%A7%D9%84%D9%83%D9%88%D9%8A%D8%AA%29.mp3", "mp3"),
        AdhanAudioOption("abdulbasit", "الشيخ عبدالباسط عبدالصمد", "https://raw.githubusercontent.com/Kiwifu/adhan-mp3/main/Abdulbasit_Abdusamad_1_-_Egypt_%28%D8%B9%D8%A8%D8%AF_%D8%A7%D9%84%D8%A8%D8%A7%D8%B3%D8%B7_%D8%B9%D8%A8%D8%AF_%D8%A7%D9%84%D8%B5%D9%85%D8%AF_-_%D9%85%D8%B5%D8%B1%29.mp3", "mp3")
    )
    private var previewPlayer: MediaPlayer? = null

    fun file(context: Context, id: String): File {
        val extension = options.firstOrNull { it.id == id }?.extension ?: "ogg"
        return File(context.filesDir, "$id.$extension")
    }

    fun isReady(context: Context): Boolean =
        options.all { file(context, it.id).exists() && file(context, it.id).length() > 1000 }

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
                    instanceFollowRedirects = true
                    setRequestProperty("User-Agent", "AdhanAmro/1.0")
                }
                connection.connect()
                if (connection.responseCode !in 200..299) throw IllegalStateException("HTTP ${connection.responseCode}")
                val temp = File(context.filesDir, "${option.id}.download")
                connection.inputStream.use { input -> temp.outputStream().use { output -> input.copyTo(output) } }
                if (temp.length() > 1000) {
                    if (target.exists()) target.delete()
                    if (!temp.renameTo(target)) {
                        temp.copyTo(target, overwrite = true)
                        temp.delete()
                    }
                } else temp.delete()
            } catch (_: Exception) {
                File(context.filesDir, "${option.id}.download").delete()
            } finally {
                connection?.disconnect()
            }
        }
    }

    @Synchronized
    fun stopPreview() {
        previewPlayer?.let { player ->
            try { if (player.isPlaying) player.stop() } catch (_: Exception) { }
            try { player.release() } catch (_: Exception) { }
        }
        previewPlayer = null
    }

    fun preview(context: Context, id: String) {
        val audio = file(context, id)
        if (!audio.exists()) {
            Toast.makeText(context, "الأذان لسه بيتحمّل. افتح التطبيق مع الإنترنت وجرب تاني.", Toast.LENGTH_LONG).show()
            Thread { downloadAll(context.applicationContext) }.start()
            return
        }
        try {
            stopPreview()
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
