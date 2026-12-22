package com.kiran.psccommand.alarm

import android.content.*
import android.os.Bundle
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.kiran.psccommand.MainActivity
import com.kiran.psccommand.core.zone
import com.kiran.psccommand.data.Prefs
import com.kiran.psccommand.data.Repo
import com.kiran.psccommand.ui.*
import java.time.ZonedDateTime

class AlarmActivity : ComponentActivity() {
    private val done = object : BroadcastReceiver() {
        override fun onReceive(c: Context?, i: Intent?) = finish()
    }
    private var shown by mutableStateOf<Intent?>(null)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        shown = intent
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        window.addFlags(
            WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED or WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON or
                WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON,
        )
        ContextCompat.registerReceiver(this, done, IntentFilter(AlarmService.DONE), ContextCompat.RECEIVER_NOT_EXPORTED)
        shown = intent
        setContent {
            val prefs by Repo.get(this).prefs.flow.collectAsState(Prefs())
            val i = shown ?: intent
            val type = i.getStringExtra(EXTRA_TYPE).orEmpty()
            val subject = i.getStringExtra(EXTRA_SUBJECT)
            val study = type in listOf("STUDY", "TOPIC", "RESUME", "WAKE") && subject != null
            PscTheme(prefs.dark) {
                Surface(Modifier.fillMaxSize()) {
                    Column(
                        Modifier.fillMaxSize().safeDrawingPadding().padding(28.dp),
                        Arrangement.spacedBy(18.dp, Alignment.CenterVertically), Alignment.CenterHorizontally,
                    ) {
                        Text("STUDY ALARM", color = Amber, fontWeight = FontWeight.Bold)
                        Text(ZonedDateTime.now(zone).format(timeFormat), fontSize = 52.sp, fontWeight = FontWeight.Bold)
                        Text(alarmTitle(type, subject), style = MaterialTheme.typography.headlineMedium, textAlign = TextAlign.Center)
                        if (subject != null) PscCard { Text(subject, style = MaterialTheme.typography.titleLarge) }
                        Spacer(Modifier.height(12.dp))
                        if (study) Button({ send(AlarmService.START); open() }, Modifier.fillMaxWidth().height(72.dp)) {
                            Text("START STUDY", fontSize = 20.sp)
                        }
                        val left = prefs.snoozeLimit - i.getIntExtra(EXTRA_SNOOZES, 0)
                        if (left > 0) OutlinedButton({ send(AlarmService.SNOOZE) }, Modifier.fillMaxWidth().height(56.dp)) {
                            Text("Snooze ${prefs.snoozeMinutes} min ($left left)")
                        }
                        FilledTonalButton({ send(AlarmService.STOP) }, Modifier.fillMaxWidth().height(56.dp)) { Text("Stop") }
                    }
                }
            }
        }
    }

    private fun send(action: String) { startService(Intent(this, AlarmService::class.java).setAction(action)) }
    private fun open() = startActivity(Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

    override fun onDestroy() {
        unregisterReceiver(done)
        super.onDestroy()
    }
}
