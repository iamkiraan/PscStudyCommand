package com.kiran.psccommand.ui

import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.kiran.psccommand.core.NPT
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import java.time.ZonedDateTime

/** Ticks once a second, only while a screen is visible. */
class ClockViewModel : ViewModel() {
    val now = flow {
        while (true) {
            emit(ZonedDateTime.now(NPT))
            delay(1000 - System.currentTimeMillis() % 1000)
        }
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(), ZonedDateTime.now(NPT))
}
