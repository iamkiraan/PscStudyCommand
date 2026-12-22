package com.kiran.psccommand.ui

import java.time.format.DateTimeFormatter
import java.util.Locale

val timeFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("h:mm a", Locale.US)
val dateFormat: DateTimeFormatter = DateTimeFormatter.ofPattern("EEEE, d MMMM", Locale.US)

fun countdown(seconds: Long): String =
    if (seconds >= 3600) "%d:%02d:%02d".format(Locale.US, seconds / 3600, seconds / 60 % 60, seconds % 60)
    else "%02d:%02d".format(Locale.US, seconds / 60, seconds % 60)

fun hours(minutes: Long): String =
    if (minutes % 60 == 0L) "${minutes / 60}h" else "${minutes / 60}h ${minutes % 60}m"
