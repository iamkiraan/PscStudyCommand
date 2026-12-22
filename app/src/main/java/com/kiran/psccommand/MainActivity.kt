package com.kiran.psccommand

import android.content.Context
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.foundation.layout.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.DateRange
import androidx.compose.material.icons.filled.Home
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Modifier
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.preferencesDataStore
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.kiran.psccommand.core.defaultPlan
import com.kiran.psccommand.ui.*
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch

private val Context.settings by preferencesDataStore("settings")
private val ONBOARDED = booleanPreferencesKey("onboarded")

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val onboarded = applicationContext.settings.data.map { it[ONBOARDED] ?: false }
        setContent {
            PscTheme {
                Surface(Modifier.fillMaxSize()) {
                    var splashDone by rememberSaveable { mutableStateOf(false) }
                    val done by onboarded.collectAsStateWithLifecycle(initialValue = null)
                    val scope = rememberCoroutineScope()
                    when {
                        !splashDone || done == null -> Splash { splashDone = true }
                        done == false -> Onboarding {
                            scope.launch { applicationContext.settings.edit { it[ONBOARDED] = true } }
                        }
                        else -> Home()
                    }
                }
            }
        }
    }
}

@Composable
private fun Home(clock: ClockViewModel = viewModel()) {
    val now by clock.now.collectAsStateWithLifecycle()
    val plan = remember { defaultPlan() }
    var tab by rememberSaveable { mutableIntStateOf(0) }
    Scaffold(
        bottomBar = {
            NavigationBar {
                NavigationBarItem(tab == 0, { tab = 0 }, { Icon(Icons.Filled.Home, null) }, label = { Text("Dashboard") })
                NavigationBarItem(tab == 1, { tab = 1 }, { Icon(Icons.Filled.DateRange, null) }, label = { Text("Timetable") })
            }
        },
    ) { padding ->
        Box(Modifier.padding(padding)) {
            if (tab == 0) Dashboard(plan, now) else TimetableScreen(plan, now.dayOfWeek)
        }
    }
}
