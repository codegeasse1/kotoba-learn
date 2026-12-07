package com.nexo.kotoba

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.filled.KeyboardArrowRight
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.min

@Composable
fun LessonExplore(
    store: Store,
    speaker: Speaker,
    lesson: Lesson,
    modifier: Modifier = Modifier,
    onClose: () -> Unit
) {
    var mode by remember { mutableStateOf(0) }
    var openIndex by remember { mutableStateOf<Int?>(null) }
    var openQuiz by remember { mutableStateOf(false) }

    BackHandler {
        when {
            openIndex != null -> openIndex = null
            openQuiz -> openQuiz = false
            else -> onClose()
        }
    }

    when {
        openIndex != null -> WordDetail(
            store, speaker, lesson.words, lesson.lang, openIndex!!,
            onNavigate = { openIndex = it },
            onClose = { openIndex = null }
        )
        openQuiz -> SmartQuizSession(
            title = lesson.title,
            words = lesson.words,
            targetLang = lesson.lang,
            store = store,
            speaker = speaker,
            lessonIdToComplete = lesson.id,
            modifier = modifier,
            onClose = { openQuiz = false }
        )
        else -> Column(
            modifier = modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .padding(horizontal = 20.dp)
        ) {
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onClose) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
                }
                Column(Modifier.weight(1f)) {
                    Text(lesson.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                    Text(
                        "${lesson.words.size} words",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
            }
            Spacer(Modifier.height(6.dp))

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                ModeChip("🃏", "Flashcards", mode == 0, Modifier.weight(1f)) { mode = 0 }
                ModeChip("📋", "List", mode == 1, Modifier.weight(1f)) { mode = 1 }
                ModeChip("🧩", "Tiles", mode == 2, Modifier.weight(1f)) { mode = 2 }
            }
            Spacer(Modifier.height(12.dp))

            Box(Modifier.weight(1f).fillMaxWidth()) {
                when (mode) {
                    0 -> FlashcardBrowse(store, speaker, lesson, onStartQuiz = { openQuiz = true })
                    1 -> WordListBrowser(store, speaker, lesson, onOpen = { openIndex = it })
                    else -> WordGridBrowser(store, speaker, lesson, onOpen = { openIndex = it })
                }
            }

            Spacer(Modifier.height(10.dp))
            Button(
                onClick = { openQuiz = true },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Start Smart Quiz")
            }
            Spacer(Modifier.height(16.dp))
        }
    }
}

@Composable
private fun ModeChip(emoji: String, label: String, selected: Boolean, modifier: Modifier = Modifier, onClick: () -> Unit) {
    Card(
        modifier = modifier
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(14.dp),
        colors = CardDefaults.cardColors(
            containerColor = if (selected) MaterialTheme.colorScheme.primaryContainer
            else MaterialTheme.colorScheme.surfaceVariant
        )
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Text(emoji, fontSize = 20.sp)
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal
            )
        }
    }
}

@Composable
private fun FlashcardBrowse(store: Store, speaker: Speaker, lesson: Lesson, onStartQuiz: () -> Unit) {
    val words = lesson.words
    var i by remember { mutableStateOf(0) }
    var flipped by remember { mutableStateOf(false) }
    var exampleWord by remember { mutableStateOf<Word?>(null) }
    val w = words[min(i, words.lastIndex)]
    val targetJa = lesson.lang != "en"

    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            TextButton(onClick = { if (i > 0) { i--; flipped = false } }, enabled = i > 0) {
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous")
                Text("Prev")
            }
            Spacer(Modifier.weight(1f))
            Text(
                "${i + 1}/${words.size}",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.weight(1f))
            TextButton(onClick = { if (i < words.lastIndex) { i++; flipped = false } }, enabled = i < words.lastIndex) {
                Text("Next")
                Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next")
            }
        }

        Card(
            modifier = Modifier
                .fillMaxWidth()
                .height(360.dp)
                .clickable { flipped = !flipped },
            shape = RoundedCornerShape(26.dp),
            colors = CardDefaults.cardColors(
                containerColor = if (flipped) MaterialTheme.colorScheme.secondaryContainer
                else MaterialTheme.colorScheme.primaryContainer
            )
        ) {
            Column(
                Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center
            ) {
                Text(w.emoji, fontSize = 84.sp)
                Spacer(Modifier.height(14.dp))
                if (!flipped) {
                    if (targetJa) {
                        Text(w.kana, fontSize = 40.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                        if (store.showRomaji) {
                            Spacer(Modifier.height(4.dp))
                            Text(w.romaji, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    } else {
                        Text(w.en, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                        Spacer(Modifier.height(4.dp))
                        Text(w.ipa, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    Text(
                        w.glossFor(store.nativeLang),
                        fontSize = 22.sp,
                        fontWeight = FontWeight.Bold,
                        textAlign = TextAlign.Center
                    )
                    if (targetJa && w.kanji.isNotEmpty()) {
                        Spacer(Modifier.height(8.dp))
                        Text(w.kanji, fontSize = 20.sp, color = MaterialTheme.colorScheme.onSecondaryContainer)
                    }
                }
                Spacer(Modifier.height(10.dp))
                Text(
                    if (flipped) "Tap to flip back" else "Tap to reveal translation",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(12.dp, Alignment.CenterHorizontally)
        ) {
            FilledIconButton(onClick = { speak(store, speaker, if (targetJa) w.kana else w.en, targetJa) }) {
                Icon(Icons.Filled.VolumeUp, contentDescription = "Hear")
            }
            OutlinedButton(
                onClick = { exampleWord = w },
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
            ) {
                Text("📖 Example sentences", fontSize = 14.sp)
            }
        }

        if (exampleWord != null) {
            ExampleSheet(
                word = exampleWord!!,
                store = store,
                speaker = speaker,
                lang = lesson.lang,
                onDismiss = { exampleWord = null }
            )
        }
    }
}

@Composable
private fun WordListBrowser(
    store: Store,
    speaker: Speaker,
    lesson: Lesson,
    onOpen: (Int) -> Unit
) {
    val words = lesson.words
    var q by remember { mutableStateOf("") }
    var exampleWord by remember { mutableStateOf<Word?>(null) }
    val listState = rememberLazyListState()
    val query = q.trim().lowercase()
    val filtered = remember(query, words) {
        if (query.isEmpty()) words else words.filter { w ->
            w.kana.lowercase().contains(query) || w.romaji.lowercase().contains(query) ||
                w.kanji.lowercase().contains(query) || w.en.lowercase().contains(query) ||
                w.hi.lowercase().contains(query) || w.ipa.lowercase().contains(query)
        }
    }
    val targetJa = lesson.lang != "en"

    Column(Modifier.fillMaxWidth()) {
        OutlinedTextField(
            value = q,
            onValueChange = { q = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text("Search ${words.size} words…") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            shape = RoundedCornerShape(16.dp)
        )
        Spacer(Modifier.height(8.dp))
        Text(
            if (query.isEmpty()) "Showing all ${words.size} words — tap one to jump to it"
            else "${filtered.size} results",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(6.dp))

        LazyColumn(state = listState, modifier = Modifier.fillMaxWidth()) {
            items(filtered, key = { it.id }) { w ->
                val idx = words.indexOf(w)
                val isLearned = w.id in store.srs
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 3.dp)
                        .clickable { onOpen(idx) },
                    shape = RoundedCornerShape(14.dp)
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(w.emoji, fontSize = 24.sp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (targetJa) w.kana else w.en,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            )
                            Text(
                                if (targetJa) {
                                    if (store.showRomaji) w.romaji + (if (w.kanji.isNotEmpty()) " · " + w.kanji else "") else w.kanji
                                } else {
                                    w.ipa
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (isLearned) {
                            Icon(
                                Icons.Filled.CheckCircle,
                                contentDescription = "Learned",
                                tint = MaterialTheme.colorScheme.tertiary,
                                modifier = Modifier.size(18.dp)
                            )
                            Spacer(Modifier.width(6.dp))
                        }
                        FilledIconButton(
                            onClick = { speak(store, speaker, if (targetJa) w.kana else w.en, targetJa) },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(Icons.Filled.VolumeUp, contentDescription = "Hear", modifier = Modifier.size(16.dp))
                        }
                        OutlinedButton(
                            onClick = { exampleWord = w },
                            modifier = Modifier.padding(start = 6.dp),
                            contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                        ) {
                            Text("Examples", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        if (exampleWord != null) {
            ExampleSheet(
                word = exampleWord!!,
                store = store,
                speaker = speaker,
                lang = lesson.lang,
                onDismiss = { exampleWord = null }
            )
        }
    }
}

@Composable
private fun WordGridBrowser(
    store: Store,
    speaker: Speaker,
    lesson: Lesson,
    onOpen: (Int) -> Unit
) {
    val words = lesson.words
    val targetJa = lesson.lang != "en"
    var exampleWord by remember { mutableStateOf<Word?>(null) }
    LazyVerticalGrid(
        columns = GridCells.Fixed(2),
        contentPadding = PaddingValues(bottom = 8.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        items(words, key = { it.id }) { w ->
            val idx = words.indexOf(w)
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable { onOpen(idx) },
                shape = RoundedCornerShape(16.dp)
            ) {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .padding(start = 12.dp, end = 12.dp, top = 12.dp)
                        .clickable { speak(store, speaker, if (targetJa) w.kana else w.en, targetJa) },
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(w.emoji, fontSize = 34.sp)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        if (targetJa) w.kana else w.en,
                        fontWeight = FontWeight.Bold,
                        fontSize = 15.sp,
                        textAlign = TextAlign.Center
                    )
                    Text(
                        if (targetJa) {
                            if (store.showRomaji) w.romaji else w.kanji
                        } else w.ipa,
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(2.dp))
                    OutlinedButton(
                        onClick = { exampleWord = w },
                        contentPadding = PaddingValues(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text("Examples", fontSize = 12.sp)
                    }
                }
            }
        }
    }

    if (exampleWord != null) {
        ExampleSheet(
            word = exampleWord!!,
            store = store,
            speaker = speaker,
            lang = lesson.lang,
            onDismiss = { exampleWord = null }
        )
    }
}

@Composable
private fun WordDetail(
    store: Store,
    speaker: Speaker,
    words: List<Word>,
    lang: String,
    index: Int,
    onNavigate: (Int) -> Unit,
    onClose: () -> Unit
) {
    val w = words[index]
    val targetJa = w.kana.isNotEmpty()
    val isLearned = w.id in store.srs
    var showExamples by remember { mutableStateOf(false) }

    Column(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background).padding(20.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Text(
                "${index + 1}/${words.size}",
                style = MaterialTheme.typography.labelLarge,
                fontWeight = FontWeight.Bold
            )
        }
        Spacer(Modifier.height(6.dp))

        Card(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(26.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .padding(vertical = 36.dp, horizontal = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(w.emoji, fontSize = 76.sp)
                Spacer(Modifier.height(12.dp))
                if (targetJa) {
                    if (w.kanji.isNotEmpty()) {
                        Text(w.kanji, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(2.dp))
                    }
                    Text(w.kana, fontSize = 38.sp, fontWeight = FontWeight.ExtraBold)
                    if (store.showRomaji) {
                        Spacer(Modifier.height(4.dp))
                        Text(w.romaji, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                } else {
                    Text(w.en, fontSize = 34.sp, fontWeight = FontWeight.ExtraBold, textAlign = TextAlign.Center)
                    Spacer(Modifier.height(4.dp))
                    Text(w.ipa, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(18.dp))
                Text(
                    w.glossFor(store.nativeLang),
                    style = MaterialTheme.typography.bodyLarge,
                    fontWeight = FontWeight.Medium,
                    textAlign = TextAlign.Center
                )
                Spacer(Modifier.height(16.dp))
                FilledIconButton(onClick = { speak(store, speaker, if (targetJa) w.kana else w.en, targetJa) }) {
                    Icon(Icons.Filled.VolumeUp, contentDescription = "Hear")
                }
            }
        }
        Spacer(Modifier.height(14.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Card(
                modifier = Modifier
                    .weight(1f)
                    .clickable { if (index > 0) onNavigate(index - 1) },
                shape = RoundedCornerShape(16.dp)
            ) {
                Row(Modifier.padding(vertical = 14.dp), horizontalArrangement = Arrangement.Center) {
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowLeft, contentDescription = "Previous")
                    Text("Previous", fontWeight = FontWeight.Bold)
                }
            }
            Card(
                modifier = Modifier
                    .weight(1f)
                    .clickable { if (index < words.lastIndex) onNavigate(index + 1) },
                shape = RoundedCornerShape(16.dp)
            ) {
                Row(Modifier.padding(vertical = 14.dp), horizontalArrangement = Arrangement.Center) {
                    Text("Next", fontWeight = FontWeight.Bold)
                    Icon(Icons.AutoMirrored.Filled.KeyboardArrowRight, contentDescription = "Next")
                }
            }
        }
        Spacer(Modifier.height(12.dp))

        OutlinedButton(
            onClick = { showExamples = true },
            modifier = Modifier.fillMaxWidth()
        ) {
            Text("💬 See example sentences")
        }
        Spacer(Modifier.height(8.dp))

        Button(
            onClick = { store.toggleCard(w.id) },
            modifier = Modifier.fillMaxWidth()
        ) {
            Icon(Icons.Filled.CheckCircle, contentDescription = null)
            Spacer(Modifier.width(8.dp))
            Text(if (isLearned) "Learned — remove from reviews" else "Learn this word")
        }
        Spacer(Modifier.height(8.dp))
        Text(
            if (isLearned) "In your review queue ✓" else "Adds it to your spaced-repetition reviews.",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth()
        )

        if (showExamples) {
            ExampleSheet(
                word = w,
                store = store,
                speaker = speaker,
                lang = lang,
                onDismiss = { showExamples = false }
            )
        }
    }
}

@Composable
private fun ExampleSheet(
    word: Word,
    store: Store,
    speaker: Speaker,
    lang: String = "en",
    onDismiss: () -> Unit
) {
    WordExampleAiSheet(word = word, store = store, speaker = speaker, lang = lang, onDismiss = onDismiss)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun WordExampleAiSheet(
    word: Word,
    store: Store,
    speaker: Speaker,
    lang: String = "en",
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val native = store.nativeLang
    val installedAi by ModelManager.installedIds.collectAsState()
    val hasModel = installedAi.isNotEmpty() && ModelManager.isSupportedAbi()

    var lines by remember(word.id, lang, native) {
        mutableStateOf<List<Examples.ExLine>>(emptyList())
    }
    var tip by remember(word.id, lang, native) { mutableStateOf("") }
    var fromAi by remember(word.id, lang, native) { mutableStateOf(false) }
    var loadingAi by remember { mutableStateOf(true) }

    LaunchedEffect(word.id, lang, native, hasModel) {
        loadingAi = true
        val offlineRes = withContext(Dispatchers.Default) {
            runCatching {
                LinguisticEngine.realExamplesForWord(word, lang, native) to
                    LinguisticEngine.usageTipFor(word, lang)
            }.getOrElse { emptyList<Examples.ExLine>() to "" }
        }
        lines = offlineRes.first
        tip = offlineRes.second
        if (hasModel) {
            val res = runCatching {
                AiEngine.generateWordExamples(ctx, word, lang, native, store.aiModelId, bypassCache = false)
            }.getOrNull()
            if (res != null && res.lines.isNotEmpty()) {
                lines = res.lines
                if (res.usageTip.isNotBlank()) tip = res.usageTip
                fromAi = res.fromOnDeviceAi
            }
        }
        loadingAi = false
    }

    val verbInfo = remember(word.en) { LinguisticEngine.findVerb(word.en) }
    val kanjiInfo = remember(word.kanji, lang) {
        if (lang == "ja") LinguisticEngine.kanjiBreakdown(word.kanji) else emptyList()
    }
    val heading = targetTermFor(word, lang)
    val targetName = nativeName(lang).substringAfter(' ')

    ModalBottomSheet(onDismissRequest = onDismiss) {
        Column(
            Modifier
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 20.dp)
                .padding(bottom = 28.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(heading, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                    Text(
                        "${word.glossFor(native)} · $targetName examples (${lines.size})",
                        style = MaterialTheme.typography.labelMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                if (fromAi) {
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer
                    ) {
                        Text(
                            "✨ AI Fresh",
                            Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Bold
                        )
                    }
                }
            }
            Spacer(Modifier.height(10.dp))

            // Verb Forms or Kanji Breakdown
            verbInfo?.let { v ->
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                ) {
                    Text(
                        "Verb forms: ${v.base} · ${v.v2} · ${v.v3} · ${v.v4}" + if (v.irregular) " (irregular)" else "",
                        Modifier.padding(10.dp),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.SemiBold
                    )
                }
            }
            if (kanjiInfo.isNotEmpty()) {
                Row(
                    Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    kanjiInfo.take(4).forEach { k ->
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(k.kanji, fontSize = 22.sp, fontWeight = FontWeight.Bold)
                                Text(k.meaning, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                            }
                        }
                    }
                }
            }

            if (tip.isNotBlank()) {
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 10.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.6f)
                ) {
                    Text("💡 $tip", Modifier.padding(10.dp), style = MaterialTheme.typography.bodySmall)
                }
            }

            Button(
                onClick = {
                    loadingAi = true
                    scope.launch {
                        val res = AiEngine.generateWordExamples(ctx, word, lang, native, store.aiModelId, bypassCache = true)
                        if (res.lines.isNotEmpty()) {
                            lines = res.lines
                            if (res.usageTip.isNotBlank()) tip = res.usageTip
                            fromAi = res.fromOnDeviceAi
                        }
                        loadingAi = false
                    }
                },
                enabled = !loadingAi,
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(14.dp)
            ) {
                if (loadingAi) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                    Spacer(Modifier.width(8.dp))
                    Text("Generating fresh examples…")
                } else {
                    Icon(if (hasModel) Icons.Filled.AutoAwesome else Icons.Filled.Refresh, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(if (hasModel) "Generate New AI Examples" else "Shuffle Fresh Examples")
                }
            }
            Spacer(Modifier.height(10.dp))

            if (!loadingAi && lines.isEmpty()) {
                Surface(
                    modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.surfaceVariant
                ) {
                    Text(
                        if (hasModel) "Tap 'Generate New AI Examples' above to create fresh $targetName sentences with on-device AI."
                        else "No built-in corpus sentence matched this word yet. Download the offline AI model (Home → Get AI) to generate unlimited real sentences on your phone.",
                        Modifier.padding(12.dp),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            lines.forEach { ex ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Column(
                        Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp, vertical = 10.dp)
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Text("💬", fontSize = 14.sp)
                            Spacer(Modifier.width(10.dp))
                            Text(
                                ex.text,
                                modifier = Modifier.weight(1f),
                                style = MaterialTheme.typography.bodyLarge,
                                fontWeight = FontWeight.Medium
                            )
                            IconButton(onClick = { speakIn(store, speaker, ex.text, lang) }) {
                                Icon(Icons.Filled.VolumeUp, contentDescription = "Hear sentence")
                            }
                        }
                        if (ex.sub.isNotBlank()) {
                            Spacer(Modifier.height(2.dp))
                            Text(
                                ex.sub,
                                modifier = Modifier.padding(start = 24.dp),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        if (ex.gloss.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                ex.gloss,
                                modifier = Modifier.padding(start = 24.dp),
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                }
            }
        }
    }
}
