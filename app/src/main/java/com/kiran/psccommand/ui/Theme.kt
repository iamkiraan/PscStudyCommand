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
val Green = Color(0xFF34D399)
val Amber = Color(0xFFFBBF24)
val Muted = Color(0xFFA7B4CC)

private val colors = darkColorScheme(
    primary = Blue, onPrimary = Color(0xFF061022), secondary = Purple, tertiary = Green,
    background = Color(0xFF0B1120), onBackground = Color(0xFFEAF0FB),
    surface = Color(0xFF151F32), onSurface = Color(0xFFEAF0FB), onSurfaceVariant = Muted,
    surfaceContainer = Color(0xFF151F32), surfaceContainerHighest = Color(0xFF1D2A43),
    secondaryContainer = Color(0xFF233A66), onSecondaryContainer = Color(0xFFEAF0FB),
)

@Composable
fun PscTheme(content: @Composable () -> Unit) = MaterialTheme(colorScheme = colors, content = content)

@Composable
fun PscCard(modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) = Card(
    modifier = modifier.fillMaxWidth(),
    shape = RoundedCornerShape(20.dp),
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
) { Column(Modifier.padding(18.dp), verticalArrangement = Arrangement.spacedBy(8.dp), content = content) }
