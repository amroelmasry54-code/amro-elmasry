package com.amroelmasry.adhan

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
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
import com.batoulapps.adhan.DateComponents
import com.batoulapps.adhan.PrayerTimes
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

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
    var city by remember { mutableStateOf(cities[0]) }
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
                Spacer(Modifier.height(22.dp))
                Text("اختر المدينة", style = MaterialTheme.typography.titleMedium)
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    cities.forEach { item ->
                        FilterChip(
                            selected = city == item,
                            onClick = { city = item },
                            label = { Text(item.name) }
                        )
                    }
                }
                Spacer(Modifier.height(18.dp))
                Text(
                    SimpleDateFormat("EEEE، d MMMM yyyy", Locale("ar", "EG")).format(Date()),
                    style = MaterialTheme.typography.bodyLarge
                )
                Spacer(Modifier.height(18.dp))
                LazyColumn(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    items(prayerRows) { (name, time) ->
                        Card(Modifier.fillMaxWidth()) {
                            Row(
                                Modifier.fillMaxWidth().padding(18.dp),
                                horizontalArrangement = Arrangement.SpaceBetween
                            ) {
                                Text(name, style = MaterialTheme.typography.titleLarge)
                                Text(time, style = MaterialTheme.typography.titleLarge)
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Text(
                    "الحساب بالطريقة المصرية. راجع المواقيت مع مسجدك المحلي.",
                    style = MaterialTheme.typography.bodySmall
                )
            }
        }
    }
}
