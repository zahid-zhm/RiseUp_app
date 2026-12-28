package com.my2027.app

import android.Manifest
import android.app.*
import android.content.*
import android.content.pm.PackageManager
import android.location.Geocoder
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.*
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.google.android.gms.location.LocationServices
import com.batoulapps.adhan.*
import com.batoulapps.adhan.data.DateComponents
import kotlinx.coroutines.*
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.*

private val prayerNames = listOf("Fajr", "Dhuhr", "Asr", "Maghrib", "Isha")
private val prayerBn = listOf("ফজর", "যোহর", "আসর", "মাগরিব", "এশা")
private val habitPrefs = "my2027_store"

class MainActivity : ComponentActivity() {
    private val prefs by lazy { getSharedPreferences(habitPrefs, MODE_PRIVATE) }
    private var lat = 23.8103
    private var lon = 90.4125
    private var place = "Dhaka"
    private var prayerTimes by mutableStateOf<List<String>>(emptyList())
    private val permissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { refreshLocationAndPrayerTimes() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        createChannel()
        refreshLocationAndPrayerTimes()
        requestNeededPermissions()
        setContent {
            val dark = prefs.getBoolean("dark", true)
            var darkState by remember { mutableStateOf(dark) }
            var bangla by remember { mutableStateOf(prefs.getBoolean("bangla", false)) }
            MaterialTheme(colorScheme = if (darkState) darkColorScheme(
                primary = Color(0xFF9BD7A5), secondary = Color(0xFFC7E7CE),
                background = Color(0xFF101713), surface = Color(0xFF1B2620)
            ) else lightColorScheme(
                primary = Color(0xFF246B45), secondary = Color(0xFF4D8060),
                background = Color(0xFFF5F8F5), surface = Color.White
            )) {
                Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.background) {
                    TrackerApp(
                        bangla = bangla, dark = darkState,
                        prayerTimes = prayerTimes, place = place,
                        onLanguage = { bangla = it; prefs.edit().putBoolean("bangla", it).apply() },
                        onTheme = { darkState = it; prefs.edit().putBoolean("dark", it).apply() },
                        read = { prefs.getString(it, "") ?: "" },
                        write = { k, v -> prefs.edit().putString(k, v).apply() },
                        onRefreshPrayer = { refreshLocationAndPrayerTimes() }
                    )
                }
            }
        }
    }

    private fun requestNeededPermissions() {
        val needed = mutableListOf<String>()
        if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) != PackageManager.PERMISSION_GRANTED)
            needed.add(Manifest.permission.ACCESS_FINE_LOCATION)
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED)
            needed.add(Manifest.permission.POST_NOTIFICATIONS)
        if (needed.isNotEmpty()) permissionLauncher.launch(needed.toTypedArray())
    }

    private fun refreshLocationAndPrayerTimes() {
        val client = LocationServices.getFusedLocationProviderClient(this)
        try {
            if (ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(this, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED) {
                client.lastLocation.addOnSuccessListener { loc ->
                    if (loc != null) { lat = loc.latitude; lon = loc.longitude }
                    calculateAndSchedule()
                }.addOnFailureListener { calculateAndSchedule() }
            } else calculateAndSchedule()
        } catch (_: SecurityException) { calculateAndSchedule() }
    }

    private fun calculateAndSchedule() {
        try {
            val coords = Coordinates(lat, lon)
            val params = CalculationMethod.MUSLIM_WORLD_LEAGUE.parameters
            params.madhab = Madhab.HANAFI
            val now = Date()
            val times = PrayerTimes(coords, DateComponents.from(now), params)
            val dates = listOf(times.fajr, times.dhuhr, times.asr, times.maghrib, times.isha)
            val fmt = SimpleDateFormat("hh:mm a", Locale.getDefault())
            prayerTimes = dates.map { fmt.format(it) }
            dates.forEachIndexed { i, date ->
                if (date.after(Date())) schedulePrayer(i, date)
            }
            try {
                place = Geocoder(this, Locale.getDefault()).getFromLocation(lat, lon, 1)
                    ?.firstOrNull()?.locality ?: "Current location"
            } catch (_: Exception) { place = "Current location" }
        } catch (_: Exception) {
            prayerTimes = listOf("05:00 AM", "12:15 PM", "03:45 PM", "06:00 PM", "07:30 PM")
        }
    }

    private fun schedulePrayer(index: Int, date: Date) {
        val alarm = getSystemService(ALARM_SERVICE) as AlarmManager
        val intent = Intent(this, PrayerAlarmReceiver::class.java).putExtra("prayer", prayerNames[index])
        val pending = PendingIntent.getBroadcast(this, 700 + index, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
        try {
            if (Build.VERSION.SDK_INT < 31 || alarm.canScheduleExactAlarms())
                alarm.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, date.time, pending)
            else alarm.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, date.time, pending)
        } catch (_: Exception) { }
    }

    private fun createChannel() {
        if (Build.VERSION.SDK_INT >= 26) {
            val channel = NotificationChannel("prayers", "Prayer reminders", NotificationManager.IMPORTANCE_HIGH)
            channel.description = "Daily five prayer reminders"
            getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
        }
    }
}

class PrayerAlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val prayer = intent.getStringExtra("prayer") ?: "Prayer"
        val notification = NotificationCompat.Builder(context, "prayers")
            .setSmallIcon(android.R.drawable.ic_lock_idle_alarm)
            .setContentTitle("MY 2027 • $prayer")
            .setContentText("সময় হয়েছে $prayer-এর নামাজের। নামাজ পড়েছেন? / Time for $prayer. Have you prayed?")
            .setPriority(NotificationCompat.PRIORITY_HIGH).setAutoCancel(true).build()
        try { NotificationManagerCompatSafe.notify(context, 700 + prayer.hashCode(), notification) } catch (_: Exception) {}
    }
}
object NotificationManagerCompatSafe {
    fun notify(context: Context, id: Int, n: android.app.Notification) {
        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.notify(id, n)
    }
}
class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        // Re-open the app once after reboot to refresh prayer alarms; alarms are otherwise device-managed.
    }
}

@Composable
fun TrackerApp(
    bangla: Boolean, dark: Boolean, prayerTimes: List<String>, place: String,
    onLanguage: (Boolean) -> Unit, onTheme: (Boolean) -> Unit,
    read: (String) -> String, write: (String, String) -> Unit,
    onRefreshPrayer: () -> Unit
) {
    var tab by remember { mutableStateOf(0) }
    val today = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
    val prayerKey = "prayer_$today"
    val checkedPrayers = remember(prayerKey) {
        mutableStateListOf<Boolean>().apply {
            val arr = try { JSONArray(read(prayerKey)) } catch (_: Exception) { JSONArray() }
            repeat(5) { add(if (it < arr.length()) arr.optBoolean(it) else false) }
        }
    }
    var gym by remember(today) { mutableStateOf(read("gym_$today") == "true") }
    var saved by remember(today) { mutableStateOf(read("saved_$today").toDoubleOrNull() ?: 0.0) }
    var amount by remember { mutableStateOf("") }
    var taskText by remember { mutableStateOf("") }
    val tasks = remember(today) {
        mutableStateListOf<String>().apply {
            try { val a = JSONArray(read("tasks_$today")); repeat(a.length()) { add(a.getString(it)) } } catch (_: Exception) {}
        }
    }
    val taskDone = remember(today) {
        mutableStateListOf<Boolean>().apply {
            val a = try { JSONArray(read("tasks_done_$today")) } catch (_: Exception) { JSONArray() }
            repeat(tasks.size) { add(a.optBoolean(it)) }
        }
    }
    fun persistTasks() {
        write("tasks_$today", JSONArray(tasks).toString())
        write("tasks_done_$today", JSONArray().apply { taskDone.forEach { put(it) } }.toString())
    }
    fun removeTask(i: Int) { tasks.removeAt(i); taskDone.removeAt(i); persistTasks() }
    fun persistPrayers() { write(prayerKey, JSONArray().apply { checkedPrayers.forEach { put(it) } }.toString()) }
    val allDone = checkedPrayers.count { it } + (if (gym) 1 else 0) + taskDone.count { it }
    val total = 6 + tasks.size
    val percent = ((allDone.toFloat() / total.coerceAtLeast(1)) * 100).toInt()

    Scaffold(
        bottomBar = {
            NavigationBar {
                listOf(if (bangla) "হোম" else "Home", if (bangla) "নামাজ" else "Prayer",
                    if (bangla) "অভ্যাস" else "Habits", if (bangla) "কাজ" else "Tasks",
                    if (bangla) "সেটিংস" else "Settings").forEachIndexed { i, label ->
                    NavigationBarItem(selected = tab == i, onClick = { tab = i },
                        icon = { Icon(listOf(Icons.Default.Home, Icons.Default.Mosque, Icons.Default.FitnessCenter, Icons.Default.Checklist, Icons.Default.Settings)[i], null) },
                        label = { Text(label) })
                }
            }
        }
    ) { padding ->
        Column(Modifier.fillMaxSize().padding(padding).verticalScroll(rememberScrollState()).padding(18.dp), verticalArrangement = Arrangement.spacedBy(14.dp)) {
            when (tab) {
                0 -> {
                    Text("MY 2027", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)
                    Text(if (bangla) "প্রতিদিন একটু একটু করে এগিয়ে যাও।" else "Small steps. Better every day.", color = MaterialTheme.colorScheme.secondary)
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(Modifier.padding(18.dp)) {
                            Text(if (bangla) "আজকের অগ্রগতি" else "TODAY'S PROGRESS", style = MaterialTheme.typography.labelLarge)
                            Text("$percent%", style = MaterialTheme.typography.displayMedium, fontWeight = FontWeight.Bold)
                            LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.fillMaxWidth())
                            Text("$allDone / $total ${if (bangla) "সম্পন্ন" else "completed"}")
                        }
                    }
                    SectionTitle(if (bangla) "আজকের নামাজ" else "Today's prayers")
                    prayerNames.forEachIndexed { i, p ->
                        RowItem("${if (bangla) prayerBn[i] else p}  •  ${prayerTimes.getOrNull(i) ?: "--:--"}", checkedPrayers[i]) {
                            checkedPrayers[i] = it; persistPrayers()
                        }
                    }
                    RowItem(if (bangla) "জিম / ব্যায়াম" else "Gym / Workout", gym) {
                        gym = it; write("gym_$today", it.toString())
                    }
                    SectionTitle(if (bangla) "আজকের সঞ্চয়" else "Today's savings")
                    Text("${if (bangla) "আজ জমিয়েছ" else "Saved today"}: ৳${"%.2f".format(saved)}")
                    OutlinedTextField(amount, { amount = it }, label = { Text(if (bangla) "টাকার পরিমাণ" else "Amount (BDT)") }, singleLine = true)
                    Button(onClick = {
                        val v = amount.toDoubleOrNull()
                        if (v != null && v > 0) {
                            saved += v; write("saved_$today", saved.toString())
                            val totalSaved = (read("total_savings").toDoubleOrNull() ?: 0.0) + v
                            write("total_savings", totalSaved.toString()); amount = ""
                        }
                    }) { Text(if (bangla) "সঞ্চয় যোগ করো" else "Add savings") }
                    Text("${if (bangla) "মোট সঞ্চয়" else "Total savings"}: ৳${"%.2f".format(read("total_savings").toDoubleOrNull() ?: 0.0)}")
                    SectionTitle(if (bangla) "আজকের কাজ" else "Today's tasks")
                    tasks.forEachIndexed { i, task ->
                        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                            Checkbox(taskDone[i], { taskDone[i] = it; persistTasks() })
                            Text(task, Modifier.weight(1f))
                            IconButton(onClick = { removeTask(i) }) { Icon(Icons.Default.Delete, null) }
                        }
                    }
                }
                1 -> {
                    Text(if (bangla) "নামাজ ট্র্যাকার" else "Prayer tracker", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Text("$place • ${if (bangla) "স্বয়ংক্রিয় সময়" else "Automatic prayer times"}")
                    OutlinedButton(onClick = onRefreshPrayer) { Icon(Icons.Default.Refresh, null); Text(if (bangla) "সময় আপডেট" else "Refresh prayer times") }
                    prayerNames.forEachIndexed { i, p ->
                        Card {
                            Row(Modifier.fillMaxWidth().padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                                Column(Modifier.weight(1f)) {
                                    Text(if (bangla) prayerBn[i] else p, fontWeight = FontWeight.Bold)
                                    Text(prayerTimes.getOrNull(i) ?: "--:--")
                                }
                                Checkbox(checkedPrayers[i], {
                                    checkedPrayers[i] = it; persistPrayers()
                                })
                                Text(if (checkedPrayers[i]) if (bangla) "পড়েছি" else "Prayed" else if (bangla) "বাকি" else "Pending")
                            }
                        }
                    }
                    Text(if (bangla) "নামাজের সময়ের নোটিফিকেশন চালু রাখতে Notification ও Location permission অনুমতি দাও।" else "Allow notification and location permissions to receive prayer reminders.")
                }
                2 -> {
                    Text(if (bangla) "অভ্যাস ও ফিটনেস" else "Habits & Fitness", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    RowItem(if (bangla) "আজ জিম করেছি" else "Worked out today", gym) {
                        gym = it; write("gym_$today", it.toString())
                    }
                    Text(if (bangla) "আজকের ব্যায়াম সম্পন্ন হলে চিহ্নিত করো।" else "Mark your workout when completed.")
                    Text(if (bangla) "আজকের সঞ্চয়" else "Today's savings", style = MaterialTheme.typography.titleLarge)
                    Text("৳${"%.2f".format(saved)}")
                    Text(if (bangla) "প্রতিদিন অন্তত ৳১ সঞ্চয়ের লক্ষ্য রাখো।" else "Aim to save at least ৳1 every day.")
                }
                3 -> {
                    Text(if (bangla) "টু-ডু লিস্ট" else "To-do list", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    OutlinedTextField(taskText, { taskText = it }, modifier = Modifier.fillMaxWidth(), label = { Text(if (bangla) "নতুন কাজ লিখো" else "Add a task") })
                    Button(onClick = { if (taskText.isNotBlank()) { tasks.add(taskText.trim()); taskDone.add(false); taskText = ""; persistTasks() } }) {
                        Icon(Icons.Default.Add, null); Text(if (bangla) "কাজ যোগ করো" else "Add task")
                    }
                    tasks.forEachIndexed { i, task ->
                        RowItem(task, taskDone[i]) { taskDone[i] = it; persistTasks() }
                        TextButton(onClick = { removeTask(i) }) { Text(if (bangla) "মুছে ফেলো" else "Delete") }
                    }
                }
                else -> {
                    Text(if (bangla) "সেটিংস" else "Settings", style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.Bold)
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (bangla) "বাংলা ভাষা" else "বাংলা language", Modifier.weight(1f))
                        Switch(bangla, onLanguage)
                    }
                    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                        Text(if (bangla) "ডার্ক মোড" else "Dark mode", Modifier.weight(1f))
                        Switch(dark, onTheme)
                    }
                    Text(if (bangla) "প্রার্থনার সময় গণনা: Muslim World League • Hanafi" else "Prayer calculation: Muslim World League • Hanafi")
                    Text(if (bangla) "লোকেশন: $place" else "Location: $place")
                    Text(if (bangla) "তথ্য এই ডিভাইসেই সংরক্ষিত থাকে।" else "Your tracker data is stored locally on this device.")
                }
            }
        }
    }
}

@Composable
fun SectionTitle(s: String) {
    Text(s, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
}
@Composable
fun RowItem(label: String, checked: Boolean, onChecked: (Boolean) -> Unit) {
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 12.dp, vertical = 7.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(label, Modifier.weight(1f))
            Checkbox(checked, onChecked)
        }
    }
}
