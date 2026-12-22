package com.kiran.psccommand.ui

import android.Manifest
import android.app.Activity
import android.app.NotificationManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.media.RingtoneManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.platform.LocalContext
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import com.kiran.psccommand.alarm.Scheduler
import com.kiran.psccommand.alarm.alarmTitle
import com.kiran.psccommand.core.zone
import com.kiran.psccommand.data.Prefs
import java.time.DayOfWeek
import java.time.Instant
import java.time.format.TextStyle

private class Check(val label: String, val ok: Boolean, val fix: Intent?)

private fun checks(c: Context): List<Check> {
    val pkg = Uri.parse("package:${c.packageName}")
    val notifications = c.getSystemService(NotificationManager::class.java)
    return listOf(
        Check("Notifications", notifications.areNotificationsEnabled(),
            Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, c.packageName)),
        Check("Exact alarms", Scheduler.canExact(c),
            if (Build.VERSION.SDK_INT >= 31) Intent(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM, pkg) else null),
        Check("Full-screen alarms", Build.VERSION.SDK_INT < 34 || notifications.canUseFullScreenIntent(),
            if (Build.VERSION.SDK_INT >= 34) Intent(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT, pkg) else null),
        Check("No battery restriction", c.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(c.packageName),
            Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, pkg)),
    )
}

/** Re-reads the permissions each time the screen is returned to. */
@Composable
private fun rememberChecks(): List<Check> {
    val c = LocalContext.current
    var list by remember { mutableStateOf(checks(c)) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { list = checks(c) }
    return list
}

@Composable
fun PermissionWarning(open: () -> Unit) {
    val bad = rememberChecks().filterNot { it.ok }
    if (bad.isNotEmpty()) PscCard {
        Text("Alarms may not ring", color = Red)
        Note("Not allowed yet: ${bad.joinToString { it.label.lowercase() }}")
        TextButton(open) { Text("Fix now") }
    }
}

private fun Context.tryStart(i: Intent) = runCatching { startActivity(i) }.isSuccess

@Composable
fun PermissionList(prefs: Prefs, vm: AppViewModel) {
    val c = LocalContext.current
    val list = rememberChecks()
    var asked by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { asked = true }
    list.forEachIndexed { i, check ->
        PscCard {
            Text("${i + 1}. ${check.label}: ${if (check.ok) "allowed" else "not allowed"}", color = if (check.ok) Green else Amber)
            if (!check.ok && check.fix != null) TextButton({
                if (i == 0 && Build.VERSION.SDK_INT >= 33 && !asked) ask.launch(Manifest.permission.POST_NOTIFICATIONS)
                else if (!c.tryStart(check.fix)) c.tryStart(appSettings(c))
                vm.refresh()
            }) { Text("Allow") }
        }
    }
    PscCard {
        Text("${list.size + 1}. Xiaomi / Redmi Autostart")
        Note("Android cannot tell apps whether this is on. Turn on Autostart, set Battery saver to No restrictions, and allow showing on the lock screen under Other permissions.")
        TextButton({
            val miui = Intent().setComponent(ComponentName("com.miui.securitycenter", "com.miui.permcenter.autostart.AutoStartManagementActivity"))
            if (!c.tryStart(miui)) c.tryStart(appSettings(c))
        }) { Text("Open settings") }
        Toggle("I have turned it on", prefs.autostartConfirmed) { on -> vm.prefs { it.copy(autostartConfirmed = on) } }
    }
}

private fun appSettings(c: Context) = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${c.packageName}"))

@Composable
private fun SoundRow(label: String, current: String, pick: (String) -> Unit) {
    val c = LocalContext.current
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            @Suppress("DEPRECATION")
            val uri: Uri? = result.data?.getParcelableExtra(RingtoneManager.EXTRA_RINGTONE_PICKED_URI)
            pick(uri?.toString().orEmpty())
        }
    }
    val name = remember(current) {
        if (current.isEmpty()) "Built-in"
        else runCatching { RingtoneManager.getRingtone(c, Uri.parse(current)).getTitle(c) }.getOrDefault("Custom")
    }
    Link("$label: $name") {
        launcher.launch(
            Intent(RingtoneManager.ACTION_RINGTONE_PICKER)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_TYPE, RingtoneManager.TYPE_ALL)
                .putExtra(RingtoneManager.EXTRA_RINGTONE_SHOW_SILENT, false),
        )
    }
    if (current.isNotEmpty()) TextButton({ pick("") }) { Text("Use built-in sound") }
}

@Composable
fun SoundSettings(p: Prefs, vm: AppViewModel) {
    SoundRow("Study start", p.soundStudy) { v -> vm.prefs { it.copy(soundStudy = v) } }
    SoundRow("Break start", p.soundBreak) { v -> vm.prefs { it.copy(soundBreak = v) } }
    SoundRow("Break end", p.soundResume) { v -> vm.prefs { it.copy(soundResume = v) } }
    SoundRow("Wake up", p.soundWake) { v -> vm.prefs { it.copy(soundWake = v) } }
    Stepper("Volume", p.volume, 10..100, 10, { "$it%" }) { v -> vm.prefs { it.copy(volume = v) } }
    Note("This is a share of your phone's alarm volume, so keep that turned up.")
    Toggle("Vibrate", p.vibrate) { on -> vm.prefs { it.copy(vibrate = on) } }
}

@Composable
fun AlarmScreen(s: AppState, vm: AppViewModel, back: () -> Unit) {
    val c = LocalContext.current
    val p = s.prefs
    var upcoming by remember { mutableStateOf<List<Pair<Long, String>>?>(null) }
    LaunchedEffect(p, s.blocks, s.extras, s.revisions) { upcoming = Scheduler.upcoming(c, 8) }
    var tested by remember { mutableStateOf("") }
    fun at(ms: Long) = Instant.ofEpochMilli(ms).atZone(zone).let { "${it.format(dateFormat)}, ${it.format(timeFormat)}" }

    Page("Alarm center", back) {
        Toggle("Timetable alarms", p.alarmsOn) { on -> vm.prefs { it.copy(alarmsOn = on) } }
        Heading("Permissions")
        PermissionList(p, vm)
        Heading("Test")
        Wide("Ring a test alarm in 10 seconds") {
            tested = if (Scheduler.test(c)) "Now lock the phone and wait." else "Exact alarms are not allowed."
        }
        if (tested.isNotEmpty()) Note(tested)
        Note("Alarms cannot be guaranteed after Force stop, with notifications or exact alarms turned off, or if the phone's battery manager closes the app. Test on your phone before relying on them.")
        Heading("Next alarms")
        val list = upcoming
        if (list == null) CircularProgressIndicator()
        else if (list.isEmpty()) Note("Nothing scheduled.")
        else list.forEach { (ms, info) -> Note("${at(ms)} · ${alarmTitle(info.substringBefore('|'), info.substringAfter('|').ifEmpty { null })}") }
        Heading("Sounds")
        SoundSettings(p, vm)
        Heading("Snooze")
        Stepper("Minutes", p.snoozeMinutes, 1..15) { v -> vm.prefs { it.copy(snoozeMinutes = v) } }
        Stepper("Snoozes allowed", p.snoozeLimit, 0..5) { v -> vm.prefs { it.copy(snoozeLimit = v) } }
        Heading("Wake-up alarms")
        week.forEach { d: DayOfWeek ->
            val i = d.value - 1
            val value = p.wake[i]
            fun save(m: Int) = vm.prefs { it.copy(wake = it.wake.toMutableList().also { w -> w[i] = m }) }
            Toggle(d.label(TextStyle.FULL), value >= 0) { save(if (it) 420 else -1) }
            if (value >= 0) TimeButton("Wake at", value) { save(it) }
        }
        Heading("Other reminders")
        TimeButton("Revision alarm, on days with revisions due", p.revisionMinute) { v -> vm.prefs { it.copy(revisionMinute = v) } }
        TimeButton("Saturday mock exam", p.mockMinute) { v -> vm.prefs { it.copy(mockMinute = v) } }
        Heading("Alarm history")
        if (s.log.isEmpty()) Note("No alarms yet.")
        s.log.take(20).forEach { Note("${at(it.at)} · ${it.title} · ${it.outcome}") }
    }
}
