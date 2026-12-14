package com.amroelmasry.adhan

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import com.batoulapps.adhan.CalculationMethod
import com.batoulapps.adhan.Coordinates
import com.batoulapps.adhan.data.DateComponents
import com.batoulapps.adhan.PrayerTimes
import java.util.Calendar
import java.util.Date

object AlarmScheduler {
    private val cities = mapOf(
        "الجيزة" to Coordinates(30.0131, 31.2089),
        "القاهرة" to Coordinates(30.0444, 31.2357)
    )
    private val prayerNames = listOf("الفجر", "الظهر", "العصر", "المغرب", "العشاء")

    fun scheduleNextDays(context: Context) {
        val prefs = context.getSharedPreferences("adhan_settings", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("alarms_enabled", false)) {
            cancelAll(context)
            return
        }
        cancelAll(context)
        val cityName = prefs.getString("city", "الجيزة") ?: "الجيزة"
        val coordinates = cities[cityName] ?: cities.getValue("الجيزة")
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val calendar = Calendar.getInstance()

        for (offset in 0..6) {
            val day = (calendar.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, offset) }
            val date = DateComponents(day.get(Calendar.YEAR), day.get(Calendar.MONTH) + 1, day.get(Calendar.DAY_OF_MONTH))
            val times = PrayerTimes(coordinates, date, CalculationMethod.EGYPTIAN.parameters)
            val prayerDates = listOf(times.fajr, times.dhuhr, times.asr, times.maghrib, times.isha)
            prayerDates.forEachIndexed { index, prayerDate ->
                if (prayerDate.after(Date())) {
                    val requestCode = day.get(Calendar.DAY_OF_YEAR) * 10 + index
                    val intent = Intent(context, PrayerAlarmReceiver::class.java)
                        .putExtra("prayer_name", prayerNames[index])
                    val pending = PendingIntent.getBroadcast(
                        context, requestCode, intent,
                        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                    )
                    if (android.os.Build.VERSION.SDK_INT >= 31 && alarmManager.canScheduleExactAlarms()) {
                        alarmManager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, prayerDate.time, pending)
                    } else {
                        alarmManager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, prayerDate.time, pending)
                    }
                }
            }
        }
    }

    fun cancelAll(context: Context) {
        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as AlarmManager
        val calendar = Calendar.getInstance()
        for (offset in 0..7) {
            val day = (calendar.clone() as Calendar).apply { add(Calendar.DAY_OF_YEAR, offset) }
            for (index in prayerNames.indices) {
                val requestCode = day.get(Calendar.DAY_OF_YEAR) * 10 + index
                val pending = PendingIntent.getBroadcast(
                    context, requestCode, Intent(context, PrayerAlarmReceiver::class.java),
                    PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
                )
                if (pending != null) alarmManager.cancel(pending)
            }
        }
    }
}
