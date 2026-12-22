package com.kiran.psccommand.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp

val Blue = Color(0xFF4F91FF)
val Purple = Color(0xFF8B5CF6)
val Green = Color(0xFF22B07D)
val Amber = Color(0xFFD99A0B)
val Red = Color(0xFFE5606B)
val Muted: Color @Composable get() = MaterialTheme.colorScheme.onSurfaceVariant

private val dark = darkColorScheme(
    primary = Blue, onPrimary = Color(0xFF061022), secondary = Purple, tertiary = Green, error = Red,
    background = Color(0xFF0B1120), onBackground = Color(0xFFEAF0FB),
    surface = Color(0xFF151F32), onSurface = Color(0xFFEAF0FB), onSurfaceVariant = Color(0xFFA7B4CC),
    surfaceContainer = Color(0xFF151F32), surfaceContainerHigh = Color(0xFF1A2640), surfaceContainerHighest = Color(0xFF1D2A43),
    secondaryContainer = Color(0xFF233A66), onSecondaryContainer = Color(0xFFEAF0FB),
)
private val light = lightColorScheme(
    primary = Color(0xFF1F63D6), secondary = Color(0xFF6D3FD9), tertiary = Green,
    background = Color(0xFFF2F5FB), surface = Color.White, onSurfaceVariant = Color(0xFF4A5670),
    surfaceContainer = Color.White, surfaceContainerHighest = Color(0xFFE6ECF8),
)

@Composable
fun PscTheme(isDark: Boolean = true, content: @Composable () -> Unit) =
    MaterialTheme(colorScheme = if (isDark) dark else light, content = content)

@Composable
fun PscCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Card(
    modifier = modifier.fillMaxWidth(),
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
) { Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content) }
