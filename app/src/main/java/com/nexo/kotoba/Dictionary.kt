package com.nexo.kotoba

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun DictionaryScreen(store: Store, speaker: Speaker, modifier: Modifier = Modifier) {
    var q by remember { mutableStateOf("") }
    var filterTab by remember { mutableIntStateOf(0) } // 0 = All, 1 = Target, 2 = English, 3 = Japanese
    val query = q.trim()
    var results by remember { mutableStateOf<List<DictEntry>>(emptyList()) }
    var inspected by remember { mutableStateOf<DictEntry?>(null) }

    LaunchedEffect(query, store.target) {
        if (query.isEmpty()) {
            results = emptyList()
            return@LaunchedEffect
        }
        kotlinx.coroutines.delay(150)
        if (!DictionaryData.loaded) return@LaunchedEffect
        var base = DictionaryData.searchRanked(query)
        if (store.target != "ja" && store.target != "en") {
            val t = store.target
            val extra = TargetContent.words(t)
                .filter { key ->
                    key.kana.contains(query, ignoreCase = true) ||
                        key.en.contains(query, ignoreCase = true) ||
                        key.hi.contains(query)
                }
                .take(60)
                .map { DictEntry.App(it) }
            base = extra + base
        }
        results = base
    }

    val filtered = remember(results, filterTab) {
        when (filterTab) {
            1 -> results.filterIsInstance<DictEntry.App>()
            2 -> results.filterIsInstance<DictEntry.En>()
            3 -> results.filterIsInstance<DictEntry.Ja>()
            else -> results
        }
    }

    Column(modifier.fillMaxSize().padding(horizontal = 20.dp)) {
        Spacer(Modifier.height(8.dp))
        Text("Dictionary", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold)
        Text(
            if (DictionaryData.loaded)
                "${DictionaryData.enAll.size} English · ${DictionaryData.jaAll.size} 日本語 · tap any word for AI insights"
            else "Loading 240k+ words…",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))

        OutlinedTextField(
            value = q,
            onValueChange = { q = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            placeholder = { Text("Search any word: water, स्कूल, 寿司, sushi…") },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
            trailingIcon = if (q.isNotEmpty()) {
                {
                    IconButton(onClick = { q = "" }) {
                        Icon(Icons.Filled.Close, contentDescription = "Clear")
                    }
                }
            } else null,
            shape = RoundedCornerShape(16.dp)
        )
        Spacer(Modifier.height(8.dp))

        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            FilterChip(selected = filterTab == 0, onClick = { filterTab = 0 }, label = { Text("All") })
            FilterChip(selected = filterTab == 1, onClick = { filterTab = 1 }, label = { Text("Course") })
            FilterChip(selected = filterTab == 2, onClick = { filterTab = 2 }, label = { Text("English") })
            FilterChip(selected = filterTab == 3, onClick = { filterTab = 3 }, label = { Text("Japanese") })
        }
        Spacer(Modifier.height(8.dp))

        if (!DictionaryData.loaded) {
            Box(Modifier.fillMaxWidth().height(220.dp), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "Loading the full dictionary…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            return@Column
        }

        if (query.isEmpty()) {
            Text(
                "Tap any entry to see verb forms, kanji breakdown, real examples & on-device AI explanations. Try:",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(10.dp))
            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DictChip("hello") { q = "hello" }
                DictChip("water") { q = "water" }
                DictChip("accomplish") { q = "accomplish" }
                DictChip("स्कूल") { q = "स्कूल" }
                DictChip("寿司") { q = "寿司" }
                DictChip("食べる") { q = "食べる" }
            }
        } else if (filtered.isEmpty()) {
            Text(
                "No matches for \"$q\" in this filter.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        } else {
            Text(
                "${filtered.size} results for \"$q\" — tap for examples & AI breakdown",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.Bold,
                color = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(6.dp))
            LazyColumn(modifier = Modifier.weight(1f)) {
                items(filtered, key = { keyOf(it) }) { r ->
                    when (r) {
                        is DictEntry.En -> EnResultCard(r.entry, store, speaker, onInspect = { inspected = r })
                        is DictEntry.Ja -> JaResultCard(r.entry, store, speaker, onInspect = { inspected = r })
                        is DictEntry.App -> AppResultCard(r.word, store, speaker, onInspect = { inspected = r })
                    }
                }
            }
        }
        Spacer(Modifier.height(12.dp))
    }

    inspected?.let { entry ->
        DictInspectorSheet(
            entry = entry,
            store = store,
            speaker = speaker,
            onDismiss = { inspected = null }
        )
    }
}

private fun keyOf(r: DictEntry): String = when (r) {
    is DictEntry.En -> "e:" + r.entry.head + r.entry.hi
    is DictEntry.Ja -> "j:" + r.entry.kanji + "|" + r.entry.kana + r.entry.gloss
    is DictEntry.App -> "w:" + r.word.id
}

@Composable
private fun EnResultCard(e: EnEntry, store: Store, speaker: Speaker, onInspect: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .clickable(onClick = onInspect),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(e.head, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                    if (e.pos.isNotEmpty()) {
                        Spacer(Modifier.width(8.dp))
                        Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                            Text(e.pos, Modifier.padding(horizontal = 6.dp, vertical = 1.dp), fontSize = 10.sp, color = MaterialTheme.colorScheme.onSecondaryContainer)
                        }
                    }
                }
                Spacer(Modifier.height(3.dp))
                Text(
                    when (store.nativeLang) {
                        "hi" -> e.hi
                        "en" -> e.head
                        else -> Gloss.lookup(e.head) ?: e.hi
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.primary,
                    fontWeight = FontWeight.SemiBold
                )
            }
            FilledIconButton(
                onClick = { speakIn(store, speaker, e.head, "en") },
                modifier = Modifier.size(34.dp)
            ) {
                Icon(Icons.Filled.VolumeUp, contentDescription = "Hear", modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun JaResultCard(j: JaEntry, store: Store, speaker: Speaker, onInspect: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .clickable(onClick = onInspect),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(j.kanji.ifEmpty { j.kana }, fontWeight = FontWeight.ExtraBold, fontSize = 20.sp)
                    if (j.common) {
                        Spacer(Modifier.width(8.dp))
                        Surface(shape = RoundedCornerShape(6.dp), color = MaterialTheme.colorScheme.tertiaryContainer) {
                            Text("common", Modifier.padding(horizontal = 6.dp, vertical = 1.dp), fontSize = 10.sp, color = MaterialTheme.colorScheme.onTertiaryContainer)
                        }
                    }
                }
                Text(
                    listOfNotNull(j.kana.ifEmpty { null }, j.romaji.ifEmpty { null }).joinToString(" · "),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    if (store.nativeLang == "en") j.gloss else Gloss.lookup(j.gloss) ?: j.gloss,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 2
                )
                if (j.pos.isNotEmpty()) {
                    Spacer(Modifier.height(2.dp))
                    Text(j.pos, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                }
            }
            FilledIconButton(
                onClick = { speakIn(store, speaker, j.kana.ifEmpty { j.kanji }, "ja") },
                modifier = Modifier.size(34.dp)
            ) {
                Icon(Icons.Filled.VolumeUp, contentDescription = "Hear", modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun AppResultCard(w: Word, store: Store, speaker: Speaker, onInspect: () -> Unit) {
    val targetJa = w.kana.isNotEmpty()
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp)
            .clickable(onClick = onInspect),
        shape = RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.35f)),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(w.emoji, fontSize = 22.sp)
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    if (targetJa) w.kana else w.en,
                    fontWeight = FontWeight.Bold,
                    fontSize = 16.sp
                )
                Text(
                    if (targetJa) {
                        listOfNotNull(w.romaji.ifEmpty { null }, w.kanji.ifEmpty { null }, w.en.ifEmpty { null }).joinToString(" · ")
                    } else {
                        w.ipa
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Text(
                    w.glossFor(store.nativeLang),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            FilledIconButton(
                onClick = {
                    speakIn(
                        store,
                        speaker,
                        if (targetJa) w.kana else w.en,
                        if (w.lang != "ja" && w.lang != "en") w.lang else if (targetJa) "ja" else "en"
                    )
                },
                modifier = Modifier.size(34.dp)
            ) {
                Icon(Icons.Filled.VolumeUp, contentDescription = "Hear", modifier = Modifier.size(16.dp))
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DictInspectorSheet(
    entry: DictEntry,
    store: Store,
    speaker: Speaker,
    onDismiss: () -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()

    val headword: String
    val subLine: String
    val glossText: String
    val audioText: String
    val entryLang: String
    val posLabel: String
    val matchedAppWord: Word?

    when (entry) {
        is DictEntry.En -> {
            headword = entry.entry.head
            subLine = ""
            glossText = when (store.nativeLang) {
                "hi" -> entry.entry.hi
                "en" -> entry.entry.head
                else -> Gloss.lookup(entry.entry.head) ?: entry.entry.hi
            }
            audioText = entry.entry.head
            entryLang = "en"
            posLabel = entry.entry.pos
            matchedAppWord = Data.allWords.firstOrNull { it.lang == "en" && it.en.equals(entry.entry.head, true) }
        }
        is DictEntry.Ja -> {
            headword = entry.entry.kanji.ifEmpty { entry.entry.kana }
            subLine = listOfNotNull(entry.entry.kana.ifEmpty { null }, entry.entry.romaji.ifEmpty { null }).joinToString(" · ")
            glossText = if (store.nativeLang == "en") entry.entry.gloss else (Gloss.lookup(entry.entry.gloss) ?: entry.entry.gloss)
            audioText = entry.entry.kana.ifEmpty { entry.entry.kanji }
            entryLang = "ja"
            posLabel = entry.entry.pos
            matchedAppWord = Data.allWords.firstOrNull {
                it.lang == "ja" && (it.kana == entry.entry.kana || (entry.entry.kanji.isNotEmpty() && it.kanji == entry.entry.kanji))
            }
        }
        is DictEntry.App -> {
            val w = entry.word
            val isJa = w.kana.isNotEmpty()
            headword = if (isJa) w.kana else w.en
            subLine = if (isJa) listOfNotNull(w.romaji.ifEmpty { null }, w.kanji.ifEmpty { null }).joinToString(" · ") else w.ipa
            glossText = w.glossFor(store.nativeLang)
            audioText = headword
            entryLang = if (w.lang != "ja" && w.lang != "en") w.lang else if (isJa) "ja" else "en"
            posLabel = ""
            matchedAppWord = w
        }
    }

    val installedAi by ModelManager.installedIds.collectAsState()
    val hasModel = installedAi.isNotEmpty() && ModelManager.isSupportedAbi()
    val verbInfo = remember(headword) { if (entryLang == "en") LinguisticEngine.findVerb(headword) else null }
    val kanjiInfo = remember(headword) { if (entryLang == "ja") LinguisticEngine.kanjiBreakdown(headword) else emptyList() }
    var insight by remember(headword, entryLang, store.nativeLang) {
        mutableStateOf(AiWordInsight("", "", emptyList(), emptyList(), fromOnDeviceAi = false))
    }
    var loadingAi by remember { mutableStateOf(true) }

    LaunchedEffect(headword, entryLang, store.nativeLang, hasModel) {
        loadingAi = true
        insight = withContext(Dispatchers.Default) {
            runCatching {
                LinguisticEngine.buildOfflineInsight(headword, glossText, entryLang, store.nativeLang)
            }.getOrElse {
                AiWordInsight(glossText, "", emptyList(), emptyList(), fromOnDeviceAi = false)
            }
        }
        if (hasModel) {
            runCatching {
                AiEngine.explainWordOrSentence(
                    ctx, headword, glossText, entryLang, store.nativeLang, store.aiModelId
                )
            }.getOrNull()?.let { insight = it }
        }
        loadingAi = false
    }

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
                    Text(headword, style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.ExtraBold)
                    if (subLine.isNotBlank()) {
                        Text(subLine, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                if (posLabel.isNotBlank()) {
                    Surface(shape = RoundedCornerShape(8.dp), color = MaterialTheme.colorScheme.secondaryContainer) {
                        Text(posLabel, Modifier.padding(horizontal = 8.dp, vertical = 4.dp), style = MaterialTheme.typography.labelSmall)
                    }
                }
            }
            Spacer(Modifier.height(6.dp))
            Text(glossText, style = MaterialTheme.typography.titleMedium, color = MaterialTheme.colorScheme.primary, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))

            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = { speakIn(store, speaker, audioText, entryLang) },
                    modifier = Modifier.weight(1f),
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Icon(Icons.Filled.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Hear")
                }
                OutlinedButton(
                    onClick = { speakSlowIn(speaker, audioText, entryLang) },
                    shape = RoundedCornerShape(12.dp)
                ) {
                    Text("🐢 Slow")
                }
                if (matchedAppWord != null) {
                    val learned = matchedAppWord.id in store.srs
                    OutlinedButton(
                        onClick = { store.toggleCard(matchedAppWord.id) },
                        shape = RoundedCornerShape(12.dp)
                    ) {
                        if (learned) {
                            Icon(Icons.Filled.CheckCircle, contentDescription = null, modifier = Modifier.size(16.dp), tint = MaterialTheme.colorScheme.tertiary)
                            Spacer(Modifier.width(4.dp))
                        }
                        Text(if (learned) "In SRS" else "+ SRS")
                    }
                }
            }

            verbInfo?.let { v ->
                Spacer(Modifier.height(12.dp))
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(14.dp),
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f)
                ) {
                    Column(Modifier.padding(12.dp)) {
                        Text("Verb Conjugations", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "1st ${v.base}  ·  2nd ${v.v2}  ·  3rd ${v.v3}  ·  4th ${v.v4}" + if (v.irregular) " (irregular)" else "",
                            style = MaterialTheme.typography.bodyMedium
                        )
                    }
                }
            }

            if (kanjiInfo.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text("Kanji Breakdown", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    kanjiInfo.take(4).forEach { k ->
                        Surface(
                            modifier = Modifier.weight(1f),
                            shape = RoundedCornerShape(12.dp),
                            color = MaterialTheme.colorScheme.surfaceVariant
                        ) {
                            Column(Modifier.padding(8.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                                Text(k.kanji, fontSize = 24.sp, fontWeight = FontWeight.Bold)
                                Text(k.meaning, style = MaterialTheme.typography.labelSmall, maxLines = 1)
                                Text("${k.strokes} strokes", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    if (insight.fromOnDeviceAi) "✨ AI Deep Dive" else "Usage & Context",
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    modifier = Modifier.weight(1f)
                )
                OutlinedButton(
                    onClick = {
                        loadingAi = true
                        scope.launch {
                            insight = AiEngine.explainWordOrSentence(
                                ctx, headword, glossText, entryLang, store.nativeLang, store.aiModelId, bypassCache = true
                            )
                            loadingAi = false
                        }
                    },
                    enabled = !loadingAi,
                    shape = RoundedCornerShape(12.dp)
                ) {
                    if (loadingAi) {
                        CircularProgressIndicator(Modifier.size(14.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(6.dp))
                        Text("Thinking…")
                    } else {
                        Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(15.dp))
                        Spacer(Modifier.width(4.dp))
                        Text(if (hasModel) "Fresh AI Insight" else "Refresh")
                    }
                }
            }
            Spacer(Modifier.height(8.dp))

            if (insight.summary.isNotBlank()) {
                Text(insight.summary, style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.height(6.dp))
            }
            if (insight.nuance.isNotBlank()) {
                Surface(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.secondaryContainer.copy(alpha = 0.55f)
                ) {
                    Text("💡 ${insight.nuance}", Modifier.padding(10.dp), style = MaterialTheme.typography.bodySmall)
                }
                Spacer(Modifier.height(8.dp))
            }

            if (insight.collocations.isNotEmpty()) {
                Text("Related & Collocations", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(4.dp))
                insight.collocations.forEach { c ->
                    Text("• $c", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                }
                Spacer(Modifier.height(8.dp))
            }

            if (insight.examples.isNotEmpty()) {
                Text("Example Sentences", style = MaterialTheme.typography.labelLarge, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                insight.examples.forEach { ex ->
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 3.dp),
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(ex.text, fontWeight = FontWeight.Medium)
                                if (ex.gloss.isNotBlank()) {
                                    Text(ex.gloss, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            IconButton(onClick = { speakIn(store, speaker, ex.text, entryLang) }) {
                                Icon(Icons.Filled.VolumeUp, contentDescription = "Hear")
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun DictChip(label: String, onClick: () -> Unit) {
    Card(
        modifier = Modifier.clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            style = MaterialTheme.typography.labelMedium
        )
    }
}
