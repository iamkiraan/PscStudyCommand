package com.kiran.psccommand.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.launch

@Composable
fun Splash(onDone: () -> Unit) {
    val progress = remember { Animatable(0f) }
    LaunchedEffect(Unit) { progress.animateTo(1f, tween(2000)); onDone() }
    Column(Modifier.fillMaxSize().padding(40.dp), Arrangement.Center, Alignment.CenterHorizontally) {
        Text("PSC Command", style = MaterialTheme.typography.displaySmall, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(24.dp))
        LinearProgressIndicator(progress = { progress.value }, modifier = Modifier.fillMaxWidth())
        Spacer(Modifier.height(24.dp))
        Text("Discipline today. Selection tomorrow.", color = Muted, textAlign = TextAlign.Center)
    }
}

private val slides = listOf(
    "Own your time" to "Your week is laid out block by block, so you always know what to study.",
    "Never miss a session" to "A loud alarm rings for every study block, topic change and break.",
    "Learn smarter" to "Explain what you learned and revise it before you forget.",
)

@Composable
fun Onboarding(onDone: () -> Unit) {
    val pager = rememberPagerState { slides.size }
    val scope = rememberCoroutineScope()
    Column(Modifier.fillMaxSize().safeDrawingPadding().padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        TextButton(onDone, Modifier.align(Alignment.End)) { Text("Skip") }
        HorizontalPager(pager, Modifier.weight(1f)) { page ->
            Column(Modifier.fillMaxSize(), Arrangement.Center, Alignment.CenterHorizontally) {
                Text("${page + 1} / ${slides.size}", color = Blue)
                Spacer(Modifier.height(16.dp))
                Text(slides[page].first, style = MaterialTheme.typography.headlineLarge, textAlign = TextAlign.Center)
                Spacer(Modifier.height(16.dp))
                Text(slides[page].second, color = Muted, textAlign = TextAlign.Center)
            }
        }
        val last = pager.currentPage == slides.lastIndex
        Button(
            onClick = { if (last) onDone() else scope.launch { pager.animateScrollToPage(pager.currentPage + 1) } },
            modifier = Modifier.fillMaxWidth().height(56.dp),
        ) { Text(if (last) "Get Started" else "Next") }
    }
}
