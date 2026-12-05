package com.nexo.kotoba

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Download
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.Quiz
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import java.util.Calendar

@Composable
fun HomeScreen(
    store: Store,
    speaker: Speaker,
    modifier: Modifier = Modifier,
    onNav: (Screen) -> Unit,
    onOpenAiTutor: () -> Unit,
    onOpenModelManager: () -> Unit,
    onOpenProfile: () -> Unit,
    onStartQuickQuiz: (List<Word>) -> Unit
) {
    val ctx = LocalContext.current
    val installedAi by ModelManager.installedIds.collectAsState()
    val aiReady = installedAi.isNotEmpty()

    LaunchedEffect(Unit) {
        ModelManager.refreshInstalled(ctx)
    }

    val wordPool = remember(store.target) {
        when (store.target) {
            "ja", "en" -> Data.allWords.filter { it.lang == store.target }
            else -> TargetContent.words(store.target)
        }
    }
    val wotd = remember(wordPool) {
        if (wordPool.isEmpty()) null
        else wordPool[Calendar.getInstance().get(Calendar.DAY_OF_YEAR) % wordPool.size]
    }
    var showWotdExamples by remember { mutableStateOf(false) }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 14.dp)
    ) {
        // Top Utility Header
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Column(Modifier.weight(1f)) {
                Text(
                    if (store.target == "ja") "こんにちは 👋" else "Hello 👋",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.secondary,
                    fontWeight = FontWeight.Bold
                )
                Text(
                    "Kotoba Studio",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.ExtraBold
                )
            }
            Surface(
                modifier = Modifier.clickable(onClick = onOpenModelManager),
                shape = RoundedCornerShape(14.dp),
                color = if (aiReady) MaterialTheme.colorScheme.tertiaryContainer
                else MaterialTheme.colorScheme.primaryContainer
            ) {
                Row(
                    Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        if (aiReady) Icons.Filled.AutoAwesome else Icons.Filled.Download,
                        contentDescription = null,
                        modifier = Modifier.size(15.dp),
                        tint = if (aiReady) MaterialTheme.colorScheme.onTertiaryContainer
                        else MaterialTheme.colorScheme.onPrimaryContainer
                    )
                    Spacer(Modifier.width(5.dp))
                    Text(
                        if (aiReady) "AI Ready" else "Get AI",
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.Bold,
                        color = if (aiReady) MaterialTheme.colorScheme.onTertiaryContainer
                        else MaterialTheme.colorScheme.onPrimaryContainer
                    )
                }
            }
            Spacer(Modifier.width(8.dp))
            Surface(
                modifier = Modifier
                    .size(40.dp)
                    .clickable(onClick = onOpenProfile),
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surface,
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(Icons.Filled.Person, contentDescription = "Profile & Languages", modifier = Modifier.size(22.dp))
                }
            }
        }

        // Language pair chip
        Spacer(Modifier.height(6.dp))
        Surface(
            modifier = Modifier.clickable(onClick = onOpenProfile),
            shape = RoundedCornerShape(12.dp),
            color = MaterialTheme.colorScheme.surface,
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Text(
                "${nativeName(store.nativeLang)}  →  Learning ${nativeName(store.target)}  (Tap to switch)",
                Modifier.padding(horizontal = 12.dp, vertical = 6.dp),
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        Spacer(Modifier.height(16.dp))

        // Hero Gradient Streak & Daily Goal Card
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(24.dp))
                .background(
                    Brush.linearGradient(
                        listOf(KotobaPalette.HeroGradientStart, KotobaPalette.HeroGradientEnd)
                    )
                )
                .padding(20.dp)
        ) {
            Column {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Box(contentAlignment = Alignment.Center, modifier = Modifier.size(84.dp)) {
                        CircularProgressIndicator(
                            progress = { store.levelProgress() },
                            modifier = Modifier.size(84.dp),
                            strokeWidth = 8.dp,
                            strokeCap = StrokeCap.Round,
                            color = Color.White,
                            trackColor = Color.White.copy(alpha = 0.25f)
                        )
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("LV ${store.level()}", color = Color.White, fontWeight = FontWeight.ExtraBold, fontSize = 16.sp)
                            Text("${store.xp} XP", color = Color.White.copy(alpha = 0.85f), fontSize = 11.sp)
                        }
                    }
                    Spacer(Modifier.width(18.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "🔥 ${store.streak} day streak",
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                        Text(
                            "Best: ${store.bestStreak} days · ${store.wordsLearnedCount()} words in SRS",
                            style = MaterialTheme.typography.bodySmall,
                            color = Color.White.copy(alpha = 0.85f)
                        )
                        Spacer(Modifier.height(10.dp))
                        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                            Text(
                                "Today's goal",
                                style = MaterialTheme.typography.labelSmall,
                                color = Color.White.copy(alpha = 0.9f)
                            )
                            Text(
                                "${store.todayXp()} / ${store.dailyGoalXp} XP",
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.Bold,
                                color = Color.White
                            )
                        }
                        Spacer(Modifier.height(4.dp))
                        LinearProgressIndicator(
                            progress = { store.dailyGoalProgress() },
                            modifier = Modifier.fillMaxWidth().height(7.dp),
                            color = Color(0xFF34D399),
                            trackColor = Color.White.copy(alpha = 0.25f),
                            strokeCap = StrokeCap.Round
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(14.dp))

        // Offline AI Download Banner if not downloaded yet
        if (!aiReady) {
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenModelManager),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.7f)),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.secondary.copy(alpha = 0.35f))
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(
                        Icons.Filled.AutoAwesome,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.secondary,
                        modifier = Modifier.size(30.dp)
                    )
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Unlock Offline AI (138–230 MB, 1-time)",
                            fontWeight = FontWeight.ExtraBold,
                            style = MaterialTheme.typography.titleSmall
                        )
                        Text(
                            "Download a tiny model inside the app — zero API keys. Generates fresh examples, smart quizzes & live tutor chat!",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSecondaryContainer
                        )
                    }
                }
            }
            Spacer(Modifier.height(14.dp))
        }

        // 2x2 Quick Studio Grid
        val due = store.dueCount()
        Text("Practice Studio", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
        Spacer(Modifier.height(8.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StudioActionCard(
                icon = Icons.Filled.Quiz,
                title = "AI Quiz Arena",
                subtitle = "Fresh 6-mode test",
                tint = MaterialTheme.colorScheme.primary,
                onClick = {
                    val dueWords = store.dueCards(15).mapNotNull { (id, _) ->
                        wordPool.firstOrNull { it.id == id } ?: Data.allWords.firstOrNull { it.id == id }
                    }
                    val quizPool = if (dueWords.size >= 4) dueWords else wordPool.shuffled().take(10)
                    onStartQuickQuiz(quizPool)
                }
            )
            StudioActionCard(
                icon = Icons.Filled.AutoAwesome,
                title = "AI Tutor Chat",
                subtitle = "Roleplay & Coach",
                tint = MaterialTheme.colorScheme.secondary,
                onClick = onOpenAiTutor
            )
        }
        Spacer(Modifier.height(10.dp))
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            StudioActionCard(
                icon = Icons.Filled.Psychology,
                title = "SRS Review",
                subtitle = if (due > 0) "$due words due" else "All caught up ✓",
                tint = MaterialTheme.colorScheme.tertiary,
                onClick = { onNav(Screen.REVIEW) }
            )
            StudioActionCard(
                icon = Icons.Filled.Search,
                title = "Dictionary",
                subtitle = "240k+ words & verbs",
                tint = MaterialTheme.colorScheme.primary,
                onClick = { onNav(Screen.DICTIONARY) }
            )
        }
        Spacer(Modifier.height(16.dp))

        // Word of the Day
        wotd?.let { w ->
            val targetMain = if (store.target == "en") w.en else w.kana.ifEmpty { w.en }
            val inSrs = w.id in store.srs
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(Modifier.padding(18.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Surface(
                            shape = RoundedCornerShape(10.dp),
                            color = MaterialTheme.colorScheme.primaryContainer
                        ) {
                            Text(
                                "WORD OF THE DAY",
                                Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                                style = MaterialTheme.typography.labelSmall,
                                fontWeight = FontWeight.ExtraBold,
                                color = MaterialTheme.colorScheme.onPrimaryContainer
                            )
                        }
                        Spacer(Modifier.weight(1f))
                        FilledIconButton(
                            onClick = { speak(store, speaker, targetMain, store.target != "en") },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(Icons.Filled.VolumeUp, contentDescription = "Hear", modifier = Modifier.size(18.dp))
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(w.emoji, fontSize = 36.sp)
                        Spacer(Modifier.width(12.dp))
                        Column(Modifier.weight(1f)) {
                            Text(targetMain, style = MaterialTheme.typography.headlineSmall, fontWeight = FontWeight.ExtraBold)
                            val pron = if (store.target == "en") w.ipa else w.romaji
                            if (pron.isNotBlank()) {
                                Text(pron, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(
                                w.glossFor(store.nativeLang),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.primary,
                                fontWeight = FontWeight.SemiBold
                            )
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { showWotdExamples = true },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            Text("✨ AI Examples")
                        }
                        Button(
                            onClick = { store.toggleCard(w.id) },
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp)
                        ) {
                            if (inSrs) {
                                Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("In SRS")
                            } else {
                                Text("+ Learn Word")
                            }
                        }
                    }
                }
            }
            if (showWotdExamples) {
                WordExampleAiSheet(
                    word = w,
                    store = store,
                    speaker = speaker,
                    lang = store.target,
                    onDismiss = { showWotdExamples = false }
                )
            }
            Spacer(Modifier.height(14.dp))
        }

        // Daily Study Tip
        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.65f))
        ) {
            Column(Modifier.padding(16.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(8.dp))
                    Text("Study tip", fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.height(6.dp))
                Text(Tips.tipOfTheDay(), style = MaterialTheme.typography.bodyMedium)
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

@Composable
private fun RowScope.StudioActionCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    tint: Color,
    onClick: () -> Unit
) {
    Card(
        modifier = Modifier
            .weight(1f)
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Column(Modifier.padding(16.dp)) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = tint.copy(alpha = 0.14f),
                modifier = Modifier.size(40.dp)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
                }
            }
            Spacer(Modifier.height(10.dp))
            Text(title, fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleSmall)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

object Tips {
    private val tips = listOf(
        "Spaced repetition beats cramming: short daily reviews make memories stick.",
        "Say words ALOUD — hearing yourself speak doubles the memory.",
        "Link new words to a picture, not a translation. That's how kids learn.",
        "Learn words in chunks ('I like ~') — you'll speak in sentences faster.",
        "A 5-minute review today saves an hour of re-learning next week.",
        "The first 100 words of any language cover ~50% of daily speech.",
        "Don't memorize kanji alone — meet them inside words you already know.",
        "Mistakes are data, not failure. Every wrong answer schedules a helpful review.",
        "Shadow the audio: repeat right after the speaker, matching their rhythm.",
        "Consistency beats intensity. 10 minutes every day wins.",
        "Learn sounds first. In Japanese that's kana — 46 characters unlock everything.",
        "Interleave skills: read, then listen, then speak. Variety strengthens recall."
    )

    fun tipOfTheDay(): String {
        val day = Calendar.getInstance().get(Calendar.DAY_OF_YEAR)
        return tips[day % tips.size]
    }
}
