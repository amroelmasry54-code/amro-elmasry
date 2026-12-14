package com.amroelmasry.adhan

import android.Manifest
import android.app.Activity
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.hardware.Sensor
import android.hardware.SensorEvent
import android.hardware.SensorEventListener
import android.hardware.SensorManager
import android.media.MediaPlayer
import android.os.Bundle
import android.os.Build
import android.provider.Settings
import android.net.Uri
import android.view.Surface
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.foundation.background
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.batoulapps.adhan.CalculationMethod
import com.batoulapps.adhan.Coordinates
import com.batoulapps.adhan.PrayerTimes
import com.batoulapps.adhan.data.DateComponents
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.PI
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.tan

private data class City(val name: String, val lat: Double, val lon: Double)
private data class PrayerRow(val name: String, val time: Date)
private data class AdhanSound(val title: String, val uri: String)
private val cities = listOf(City("الجيزة", 30.0131, 31.2089), City("القاهرة", 30.0444, 31.2357))

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent { AdhanApp() }
    }

    override fun onStop() {
        AdhanAudioStore.stopPreview()
        super.onStop()
    }

    override fun onResume() {
        super.onResume()
        val prefs = getSharedPreferences("adhan_settings", Context.MODE_PRIVATE)
        if (prefs.getBoolean("alarms_enabled", false)) {
            AlarmScheduler.cancelAll(this)
            AlarmScheduler.scheduleNextDays(this)
        }
    }
}

@Composable
private fun AdhanApp() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("adhan_settings", Context.MODE_PRIVATE) }
    var city by remember { mutableStateOf(cities.firstOrNull { it.name == prefs.getString("city", "الجيزة") } ?: cities[0]) }
    var alarmsEnabled by remember { mutableStateOf(prefs.getBoolean("alarms_enabled", false)) }
    var showSoundPicker by remember { mutableStateOf(false) }
    var audioRetry by remember { mutableIntStateOf(0) }
    var audioReady by remember { mutableStateOf(false) }
    var audioStatus by remember { mutableStateOf("جاري تجهيز أصوات الأذان...") }
    var selectedSound by remember { mutableStateOf(prefs.getString("adhan_sound_uri", "adhan_1") ?: "adhan_1") }
    var now by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var azimuth by remember { mutableFloatStateOf(0f) }
    var sensorAvailable by remember { mutableStateOf(false) }
    var permissionMessage by remember { mutableStateOf<String?>(null) }
    val notificationPermissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        if (granted) {
            alarmsEnabled = true
            prefs.edit().putBoolean("alarms_enabled", true).apply()
            AlarmScheduler.cancelAll(context)
            AlarmScheduler.scheduleNextDays(context)
            permissionMessage = null
        } else {
            alarmsEnabled = false
            prefs.edit().putBoolean("alarms_enabled", false).apply()
            permissionMessage = "لازم تسمح بإشعارات التطبيق علشان توصلك تنبيهات الصلاة."
        }
    }

    LaunchedEffect(audioRetry) {
        audioStatus = "جاري تحميل أصوات الأذان..."
        audioReady = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            AdhanAudioStore.downloadAll(context)
            AdhanAudioStore.isReady(context)
        }
        audioStatus = if (audioReady) "تم تجهيز الأصوات الأربعة، ويمكن تشغيلها بدون إنترنت."
            else "تعذر تحميل بعض الأصوات. تأكد من الإنترنت ثم أعد المحاولة."
    }
    LaunchedEffect(Unit) {
        while (true) {
            now = System.currentTimeMillis()
            kotlinx.coroutines.delay(1000)
        }
    }
    DisposableEffect(context) {
        val manager = context.getSystemService(Context.SENSOR_SERVICE) as SensorManager
        val sensor = manager.getDefaultSensor(Sensor.TYPE_ROTATION_VECTOR)
        sensorAvailable = sensor != null
        val listener = object : SensorEventListener {
            private val matrix = FloatArray(9)
            private val orientation = FloatArray(3)
            override fun onSensorChanged(event: SensorEvent) {
                if (event.sensor.type == Sensor.TYPE_ROTATION_VECTOR) {
                    SensorManager.getRotationMatrixFromVector(matrix, event.values)
                    val rotation = (context as? Activity)?.windowManager?.defaultDisplay?.rotation ?: Surface.ROTATION_0
                    val axisX: Int
                    val axisY: Int
                    when (rotation) {
                        Surface.ROTATION_90 -> { axisX = SensorManager.AXIS_Y; axisY = SensorManager.AXIS_MINUS_X }
                        Surface.ROTATION_180 -> { axisX = SensorManager.AXIS_MINUS_X; axisY = SensorManager.AXIS_MINUS_Y }
                        Surface.ROTATION_270 -> { axisX = SensorManager.AXIS_MINUS_Y; axisY = SensorManager.AXIS_X }
                        else -> { axisX = SensorManager.AXIS_X; axisY = SensorManager.AXIS_Y }
                    }
                    val remapped = FloatArray(9)
                    SensorManager.remapCoordinateSystem(matrix, axisX, axisY, remapped)
                    SensorManager.getOrientation(remapped, orientation)
                    azimuth = (Math.toDegrees(orientation[0].toDouble()).toFloat() + 360f) % 360f
                }
            }
            override fun onAccuracyChanged(sensor: Sensor?, accuracy: Int) = Unit
        }
        if (sensor != null) manager.registerListener(listener, sensor, SensorManager.SENSOR_DELAY_UI)
        onDispose { manager.unregisterListener(listener) }
    }

    val dateKey = remember(now) { SimpleDateFormat("yyyyMMdd", Locale.US).format(Date(now)) }
    val prayerRows = remember(city, dateKey) {
        val cal = java.util.Calendar.getInstance().apply { time = Date(now) }
        val times = PrayerTimes(Coordinates(city.lat, city.lon),
            DateComponents(cal.get(java.util.Calendar.YEAR), cal.get(java.util.Calendar.MONTH) + 1, cal.get(java.util.Calendar.DAY_OF_MONTH)),
            CalculationMethod.EGYPTIAN.parameters)
        listOf(PrayerRow("الفجر", times.fajr), PrayerRow("الشروق", times.sunrise), PrayerRow("الظهر", times.dhuhr),
            PrayerRow("العصر", times.asr), PrayerRow("المغرب", times.maghrib), PrayerRow("العشاء", times.isha))
    }
    val nextPrayer = prayerRows.firstOrNull { it.name != "الشروق" && it.time.time > now } ?: run {
        val tomorrow = java.util.Calendar.getInstance().apply { timeInMillis = now; add(java.util.Calendar.DAY_OF_YEAR, 1) }
        val t = PrayerTimes(Coordinates(city.lat, city.lon),
            DateComponents(tomorrow.get(java.util.Calendar.YEAR), tomorrow.get(java.util.Calendar.MONTH) + 1, tomorrow.get(java.util.Calendar.DAY_OF_MONTH)),
            CalculationMethod.EGYPTIAN.parameters)
        PrayerRow("الفجر", t.fajr)
    }
    val remaining = (nextPrayer.time.time - now).coerceAtLeast(0L)
    val countdown = String.format(Locale("ar"), "%02d:%02d:%02d", remaining / 3600000, (remaining / 60000) % 60, (remaining / 1000) % 60)
    val qibla = remember(city) { calculateQiblaBearing(city.lat, city.lon) }
    val relativeDirection = ((qibla.toFloat() - azimuth) % 360f + 360f) % 360f
    val sounds = remember { AdhanAudioStore.options.map { AdhanSound(it.title, it.id) } }
    val soundTitle = sounds.firstOrNull { it.uri == selectedSound }?.title ?: "أذان افتراضي"
    val mint = Color(0xFFB9E4CE)
    val gold = Color(0xFFE4C58A)
    val surface = Color(0xFF102A26)

    MaterialTheme(colorScheme = darkColorScheme(primary = mint, secondary = gold, background = Color(0xFF081B19), surface = surface, onSurface = Color(0xFFF2F5F0))) {
        Surface(Modifier.fillMaxSize(), color = Color(0xFF081B19)) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Column {
                        Text("السَّلَامُ عَلَيْكُمْ", color = mint, style = MaterialTheme.typography.labelLarge)
                        Text("أذان عمرو", fontSize = 30.sp, fontWeight = FontWeight.Bold)
                        Text(SimpleDateFormat("EEEE، d MMMM yyyy", Locale("ar", "EG")).format(Date(now)), color = Color.LightGray)
                    }
                    Box(Modifier.size(54.dp).clip(CircleShape).background(Color(0xFF1C3B34)), contentAlignment = Alignment.Center) {
                        Text("☪", color = gold, fontSize = 30.sp)
                    }
                }
                Card(colors = CardDefaults.cardColors(containerColor = Color(0xFF1B4036)), shape = RoundedCornerShape(26.dp)) {
                    Column(Modifier.fillMaxWidth().padding(20.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("الصلاة القادمة", color = mint)
                        Text(nextPrayer.name, fontSize = 34.sp, fontWeight = FontWeight.Bold)
                        Text(SimpleDateFormat("hh:mm a", Locale("ar", "EG")).format(nextPrayer.time), color = gold, fontSize = 20.sp)
                        Spacer(Modifier.height(8.dp))
                        Text("متبقي على الصلاة", color = Color.LightGray)
                        Text(countdown, fontSize = 32.sp, fontWeight = FontWeight.SemiBold, color = mint)
                    }
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    Text("مواقيت الصلاة", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        cities.forEach { item ->
                            FilterChip(selected = city == item, onClick = {
                                city = item
                                prefs.edit().putString("city", item.name).apply()
                                if (alarmsEnabled) {
                                    AlarmScheduler.cancelAll(context)
                                    AlarmScheduler.scheduleNextDays(context)
                                }
                            }, label = { Text(item.name) })
                        }
                    }
                }
                Card(colors = CardDefaults.cardColors(containerColor = surface), shape = RoundedCornerShape(22.dp)) {
                    Column(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 4.dp)) {
                        prayerRows.forEachIndexed { index, prayer ->
                            val isNext = prayer.name == nextPrayer.name
                            Row(Modifier.fillMaxWidth().padding(vertical = 13.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                                Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                                    Text(listOf("🌙", "🌅", "☀️", "🌤️", "🌇", "🌌")[index], fontSize = 21.sp)
                                    Text(prayer.name, fontWeight = if (isNext) FontWeight.Bold else FontWeight.Medium, color = if (isNext) mint else Color.White)
                                }
                                Text(SimpleDateFormat("hh:mm a", Locale("ar", "EG")).format(prayer.time), color = if (isNext) gold else Color.White, fontWeight = FontWeight.SemiBold)
                            }
                            if (index != prayerRows.lastIndex) HorizontalDivider(color = Color(0xFF29443D))
                        }
                    }
                }
                Text("بوصلة القبلة", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Card(colors = CardDefaults.cardColors(containerColor = surface), shape = RoundedCornerShape(24.dp)) {
                    Column(Modifier.fillMaxWidth().padding(18.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("وجّه أعلى الهاتف نحو السهم", color = Color.LightGray)
                        Spacer(Modifier.height(12.dp))
                        CompassDial(relativeDirection, mint, gold, Modifier.size(230.dp))
                        Spacer(Modifier.height(10.dp))
                        Text("اتجاه القبلة " + qibla.toInt() + "° من الشمال", color = gold, fontWeight = FontWeight.Bold)
                        Text(if (sensorAvailable) "البوصلة تتحرك مع اتجاه هاتفك" else "هذا الهاتف لا يدعم حساس اتجاه البوصلة", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                    }
                }
                Text("إعدادات الأذان", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Card(colors = CardDefaults.cardColors(containerColor = surface), shape = RoundedCornerShape(22.dp)) {
                    Column(Modifier.fillMaxWidth().padding(16.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                            Column(Modifier.weight(1f)) {
                                Text("تنبيهات الصلاة", fontWeight = FontWeight.Bold)
                                Text("تشغيل الأذان الكامل عند دخول وقت الصلاة", color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                            }
                            Switch(checked = alarmsEnabled, onCheckedChange = { enabled ->
                                if (!enabled) {
                                    alarmsEnabled = false
                                    prefs.edit().putBoolean("alarms_enabled", false).apply()
                                    AlarmScheduler.cancelAll(context)
                                    permissionMessage = null
                                } else if (Build.VERSION.SDK_INT >= 33 &&
                                    ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED) {
                                    notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
                                } else {
                                    alarmsEnabled = true
                                    prefs.edit().putBoolean("alarms_enabled", true).apply()
                                    AlarmScheduler.cancelAll(context)
                                    AlarmScheduler.scheduleNextDays(context)
                                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                                        val alarmManager = context.getSystemService(Context.ALARM_SERVICE) as android.app.AlarmManager
                                        if (!alarmManager.canScheduleExactAlarms()) {
                                            permissionMessage = "التنبيهات هتشتغل بشكل تقريبي. فعّل السماح بالمنبهات الدقيقة لتحسين الالتزام بالمواعيد."
                                            try {
                                                context.startActivity(Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM,
                                                    Uri.parse("package:" + context.packageName)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                                            } catch (_: Exception) { }
                                        } else permissionMessage = null
                                    }
                                }
                            })
                        }
                        permissionMessage?.let {
                            Text(it, color = gold, style = MaterialTheme.typography.bodySmall)
                        }
                        HorizontalDivider(color = Color(0xFF29443D))
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text("صوت الأذان", fontWeight = FontWeight.Bold)
                                Text(soundTitle, color = Color.LightGray, style = MaterialTheme.typography.bodySmall)
                            }
                            TextButton(onClick = { showSoundPicker = true }) { Text("اختيار الصوت") }
                        }
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Text(audioStatus, modifier = Modifier.weight(1f), color = if (audioReady) mint else gold, style = MaterialTheme.typography.bodySmall)
                            if (!audioReady) {
                                TextButton(onClick = { audioRetry++ }) { Text("إعادة المحاولة") }
                            }
                        }
                    }
                }
                Text("طريقة الحساب: الهيئة المصرية العامة للمساحة • اختر الجيزة أو القاهرة", color = Color.Gray, style = MaterialTheme.typography.bodySmall)
                Spacer(Modifier.height(8.dp))
            }
        }
    }
    if (showSoundPicker) {
        AlertDialog(onDismissRequest = { AdhanAudioStore.stopPreview(); showSoundPicker = false }, title = { Text("اختار صوت الأذان") },
            text = {
                Column(Modifier.heightIn(max = 420.dp).verticalScroll(rememberScrollState())) {
                    sounds.forEach { sound ->
                        Row(Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).clickable {
                            selectedSound = sound.uri
                            prefs.edit().putString("adhan_sound_uri", sound.uri).apply()
                        }.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Text(if (sound.uri == selectedSound) "🔘" else "◯")
                            Spacer(Modifier.width(10.dp))
                            Text(sound.title, modifier = Modifier.weight(1f))
                            TextButton(onClick = { previewSound(context, sound.uri) }) { Text("استماع") }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { AdhanAudioStore.stopPreview(); showSoundPicker = false }) { Text("إغلاق") } })
    }
}

@Composable
private fun CompassDial(relativeBearing: Float, mint: Color, gold: Color, modifier: Modifier = Modifier) {
    var shortestBearing by remember { mutableFloatStateOf(relativeBearing) }
    LaunchedEffect(relativeBearing) {
        val delta = ((relativeBearing - shortestBearing + 540f) % 360f) - 180f
        shortestBearing += delta
    }
    val animated by animateFloatAsState(targetValue = shortestBearing, label = "qibla-needle")
    Canvas(modifier) {
        val center = Offset(size.width / 2f, size.height / 2f)
        val radius = size.minDimension * 0.43f
        drawCircle(Color(0xFF173A32), radius = radius * 1.18f, center = center)
        drawCircle(mint.copy(alpha = 0.8f), radius = radius, center = center, style = androidx.compose.ui.graphics.drawscope.Stroke(width = 3.dp.toPx()))
        for (i in 0 until 60) {
            val angle = i * 6f * PI.toFloat() / 180f
            val outer = radius * 0.94f
            val inner = if (i % 5 == 0) radius * 0.80f else radius * 0.88f
            val tickStart = Offset(center.x + kotlin.math.sin(angle) * inner, center.y - kotlin.math.cos(angle) * inner)
            val tickEnd = Offset(center.x + kotlin.math.sin(angle) * outer, center.y - kotlin.math.cos(angle) * outer)
            drawLine(if (i % 5 == 0) gold else mint.copy(alpha = 0.5f), tickStart, tickEnd, strokeWidth = if (i % 5 == 0) 2.dp.toPx() else 1.dp.toPx())
        }

        // The direction needle rotates toward Qibla.
        rotate(animated, center) {
            val tip = Offset(center.x, center.y - radius * 0.78f)
            val left = Offset(center.x - radius * 0.15f, center.y + radius * 0.18f)
            val right = Offset(center.x + radius * 0.15f, center.y + radius * 0.18f)
            val arrow = androidx.compose.ui.graphics.Path().apply {
                moveTo(tip.x, tip.y); lineTo(left.x, left.y); lineTo(center.x, center.y); lineTo(right.x, right.y); close()
            }
            drawPath(arrow, gold)
        }

        // Keep the Kaaba upright while positioning it on the live Qibla bearing.
        // Its position follows the direction; the icon itself never rotates.
        val qiblaAngle = animated * PI.toFloat() / 180f
        val kaabaDistance = radius * 0.72f
        val kaabaCenter = Offset(
            center.x + sin(qiblaAngle) * kaabaDistance,
            center.y - cos(qiblaAngle) * kaabaDistance
        )
        val halfW = radius * 0.16f
        val halfH = radius * 0.13f
        val top = Offset(kaabaCenter.x, kaabaCenter.y - halfH)
        val kLeft = Offset(kaabaCenter.x - halfW, kaabaCenter.y - halfH * 0.45f)
        val kRight = Offset(kaabaCenter.x + halfW, kaabaCenter.y - halfH * 0.45f)
        val bottomLeft = Offset(kaabaCenter.x - halfW, kaabaCenter.y + halfH)
        val bottomRight = Offset(kaabaCenter.x + halfW, kaabaCenter.y + halfH)
        val front = androidx.compose.ui.graphics.Path().apply {
            moveTo(kLeft.x, kLeft.y); lineTo(kaabaCenter.x, kaabaCenter.y + halfH * 0.35f)
            lineTo(bottomRight.x, bottomRight.y); lineTo(bottomLeft.x, bottomLeft.y); close()
        }
        val side = androidx.compose.ui.graphics.Path().apply {
            moveTo(kaabaCenter.x, kaabaCenter.y + halfH * 0.35f)
            lineTo(kRight.x, kRight.y); lineTo(bottomRight.x, bottomRight.y)
            lineTo(kaabaCenter.x, bottomRight.y); close()
        }
        val topFace = androidx.compose.ui.graphics.Path().apply {
            moveTo(top.x, top.y); lineTo(kRight.x, kRight.y)
            lineTo(kaabaCenter.x, kaabaCenter.y + halfH * 0.35f); lineTo(kLeft.x, kLeft.y); close()
        }
        drawPath(front, Color(0xFF090D0C))
        drawPath(side, Color(0xFF242A27))
        drawPath(topFace, Color(0xFF343B36))
        drawLine(gold, Offset(kaabaCenter.x - halfW * 0.92f, kaabaCenter.y),
            Offset(kaabaCenter.x + halfW * 0.92f, kaabaCenter.y + halfH * 0.22f), strokeWidth = 2.dp.toPx())
        drawLine(gold.copy(alpha = 0.9f), Offset(kaabaCenter.x - halfW * 0.92f, kaabaCenter.y + halfH * 0.16f),
            Offset(kaabaCenter.x + halfW * 0.92f, kaabaCenter.y + halfH * 0.38f), strokeWidth = 1.dp.toPx())
        drawCircle(mint, radius = radius * 0.09f, center = center)
        drawCircle(Color.White, radius = radius * 0.035f, center = center)
    }
}

private fun previewSound(context: Context, id: String) { AdhanAudioStore.preview(context, id) }
private fun calculateQiblaBearing(latitude: Double, longitude: Double): Double {
    val kaabaLat = 21.4225 * PI / 180.0
    val kaabaLon = 39.8262 * PI / 180.0
    val lat = latitude * PI / 180.0
    val deltaLon = kaabaLon - longitude * PI / 180.0
    val y = sin(deltaLon)
    val x = cos(lat) * tan(kaabaLat) - sin(lat) * cos(deltaLon)
    return (atan2(y, x) * 180.0 / PI + 360.0) % 360.0
}
