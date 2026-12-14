package com.amroelmasry.adhan

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import com.batoulapps.adhan.CalculationMethod
import com.batoulapps.adhan.Coordinates
import com.batoulapps.adhan.data.DateComponents
import com.batoulapps.adhan.PrayerTimes
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan
import kotlin.math.PI

private data class City(val name: String, val lat: Double, val lon: Double)
private val cities = listOf(
    City("الجيزة", 30.0131, 31.2089),
    City("القاهرة", 30.0444, 31.2357)
)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AdhanApp() }
    }
}

@Composable
private fun AdhanApp() {
    val context = androidx.compose.ui.platform.LocalContext.current
    val prefs = remember { context.getSharedPreferences("adhan_settings", android.content.Context.MODE_PRIVATE) }
    var city by remember {
        mutableStateOf(cities.firstOrNull { it.name == prefs.getString("city", "الجيزة") } ?: cities[0])
    }
    var alarmsEnabled by remember { mutableStateOf(prefs.getBoolean("alarms_enabled", false)) }
    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted && alarmsEnabled) AlarmScheduler.scheduleNextDays(context)
    }

    val prayerRows = remember(city) {
        val params = CalculationMethod.EGYPTIAN.parameters
        val times = PrayerTimes(
            Coordinates(city.lat, city.lon),
            DateComponents.from(Date()),
            params
        )
        val formatter = SimpleDateFormat("hh:mm a", Locale("ar", "EG"))
        listOf(
            "الفجر" to times.fajr,
            "الشروق" to times.sunrise,
            "الظهر" to times.dhuhr,
            "العصر" to times.asr,
            "المغرب" to times.maghrib,
            "العشاء" to times.isha
        ).map { it.first to formatter.format(it.second) }
    }
    val qiblaBearing = remember(city) { calculateQiblaBearing(city.lat, city.lon) }

    MaterialTheme(colorScheme = darkColorScheme(
        primary = androidx.compose.ui.graphics.Color(0xFFB7D7C2),
        background = androidx.compose.ui.graphics.Color(0xFF101A17),
        surface = androidx.compose.ui.graphics.Color(0xFF192722)
    )) {
        Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
            Column(
                Modifier.fillMaxSize().padding(20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("أذان عمرو", style = MaterialTheme.typography.headlineLarge)
                Text("مواقيت الصلاة", style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(18.dp))
                Text("اختر المدينة", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    cities.forEach { item ->
                        FilterChip(
                            selected = city == item,
                            onClick = {
                                city = item
                                prefs.edit().putString("city", item.name).apply()
                                if (alarmsEnabled) AlarmScheduler.scheduleNextDays(context)
                            },
                            label = { Text(item.name) }
                        )
                    }
                }
                Spacer(Modifier.height(14.dp))
                Text(
                    SimpleDateFormat("EEEE، d MMMM yyyy", Locale("ar", "EG")).format(Date()),
                    style = MaterialTheme.typography.bodyLarge
                )
                Spacer(Modifier.height(14.dp))
                LazyColumn(
                    modifier = Modifier.weight(1f, fill = false),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    items(prayerRows) { (name, time) ->
                        Card(Modifier.fillMaxWidth()) {
                            Row(
                                Modifier.fillMaxWidth().padding(16.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(name, style = MaterialTheme.typography.titleLarge)
                                Text(time, style = MaterialTheme.typography.titleLarge)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Card(Modifier.fillMaxWidth()) {
                    Column(Modifier.fillMaxWidth().padding(16.dp)) {
                        Text("اتجاه القبلة", style = MaterialTheme.typography.titleLarge)
                        Text("اتجاه مكة من " + city.name + ": " + qiblaBearing.toInt() + "° من الشمال")
                        Text("وجّه هاتفك نحو هذا الاتجاه باستخدام البوصلة.")
                    }
                }
                Spacer(Modifier.height(8.dp))
                Card(Modifier.fillMaxWidth()) {
                    Row(
                        Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(Modifier.weight(1f)) {
                            Text("تنبيهات الصلاة", style = MaterialTheme.typography.titleMedium)
                            Text("إشعار عند دخول وقت الصلوات الخمس", style = MaterialTheme.typography.bodySmall)
                        }
                        Switch(
                            checked = alarmsEnabled,
                            onCheckedChange = { enabled ->
                                alarmsEnabled = enabled
                                prefs.edit().putBoolean("alarms_enabled", enabled).apply()
                                if (enabled) {
                                    if (Build.VERSION.SDK_INT >= 33 &&
                                        ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED
                                    ) {
                                        permissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                    } else {
                                        AlarmScheduler.scheduleNextDays(context)
                                    }
                                } else {
                                    AlarmScheduler.cancelAll(context)
                                }
                            }
                        )
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "الحساب بالطريقة المصرية. قد تختلف المواقيت دقائق بسيطة عن بعض المساجد المحلية.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}

private fun calculateQiblaBearing(latitude: Double, longitude: Double): Double {
    val kaabaLat = 21.4225 * PI / 180.0
    val kaabaLon = 39.8262 * PI / 180.0
    val lat = latitude * PI / 180.0
    val deltaLon = kaabaLon - longitude * PI / 180.0
    val y = sin(deltaLon)
    val x = cos(lat) * tan(kaabaLat) - sin(lat) * cos(deltaLon)
    return (atan2(y, x) * 180.0 / PI + 360.0) % 360.0
}
