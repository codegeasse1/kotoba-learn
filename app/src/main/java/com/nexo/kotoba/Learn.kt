package com.nexo.kotoba

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
fun LearnScreen(
    store: Store,
    speaker: Speaker,
    modifier: Modifier = Modifier,
    onOpenAiTutor: () -> Unit = {}
) {
    var showKana by remember { mutableStateOf(false) }
    var showKanji by remember { mutableStateOf(false) }
    var showAlphabet by remember { mutableStateOf(false) }
    var openLesson by remember { mutableStateOf<Lesson?>(null) }
    var openCat by remember { mutableStateOf<SentenceCategory?>(null) }
    var openRoleplay by remember { mutableStateOf<Roleplay?>(null) }
    var query by remember { mutableStateOf("") }
    var activeFilter by remember { mutableIntStateOf(0) } // 0=All, 1=Core, 2=Books, 3=Vocab, 4=Roleplay, 5=Sentences
    val scroll = rememberScrollState()

    val targetLang = store.target
    val learningJa = targetLang == "ja"
    val learningEn = targetLang == "en"
    val learningOther = !learningJa && !learningEn
    val q = query.trim().lowercase()

    fun matchesLesson(l: Lesson): Boolean =
        q.isEmpty() || l.title.lowercase().contains(q) || l.desc.lowercase().contains(q)

    when {
        showKana -> KanaScreen(store, speaker, modifier, onClose = { showKana = false })
        showKanji -> KanjiScreen(store, speaker, modifier, onClose = { showKanji = false })
        showAlphabet -> AlphabetScreen(store, speaker, modifier, onClose = { showAlphabet = false })
        openCat != null -> SentenceCategoryScreen(openCat!!, store, speaker, modifier, onClose = { openCat = null })
        openRoleplay != null -> RoleplayScreen(openRoleplay!!, store, speaker, modifier, onClose = { openRoleplay = null })
        openLesson != null -> LessonExplore(store, speaker, openLesson!!, modifier, onClose = { openLesson = null })
        else -> Column(
            modifier = modifier
                .fillMaxSize()
                .verticalScroll(scroll)
                .padding(20.dp)
        ) {
            Text("Learn", style = MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.ExtraBold)
            Text(
                "Build vocabulary by topic, scripts, real dialogues, or custom AI lessons.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(14.dp))

            // Custom AI Lesson Banner
            Card(
                modifier = Modifier
                    .fillMaxWidth()
                    .clickable(onClick = onOpenAiTutor),
                shape = RoundedCornerShape(20.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f))
            ) {
                Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Filled.AutoAwesome, contentDescription = null, tint = MaterialTheme.colorScheme.primary, modifier = Modifier.size(28.dp))
                    Spacer(Modifier.width(12.dp))
                    Column(Modifier.weight(1f)) {
                        Text("Create Custom AI Topic Lesson", fontWeight = FontWeight.ExtraBold)
                        Text(
                            "Type any situation (cafe, airport, interview) and AI generates fresh words & quiz!",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onPrimaryContainer
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))

            OutlinedTextField(
                value = query,
                onValueChange = { query = it },
                modifier = Modifier.fillMaxWidth(),
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                placeholder = { Text("Search lessons, topics, roleplays…") },
                leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                trailingIcon = if (query.isNotEmpty()) {
                    {
                        IconButton(onClick = { query = "" }) {
                            Icon(Icons.Filled.Close, contentDescription = "Clear")
                        }
                    }
                } else null
            )
            Spacer(Modifier.height(10.dp))

            Row(
                Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                listOf("All", "Core", "Books", "Vocab", "Roleplay", "Sentences").forEachIndexed { idx, label ->
                    FilterChip(
                        selected = activeFilter == idx,
                        onClick = { activeFilter = idx },
                        label = { Text(label) }
                    )
                }
            }
            Spacer(Modifier.height(16.dp))

            if (activeFilter == 0 && q.isEmpty()) {
                if (learningJa) {
                    KanaModuleCard(store, onClick = { showKana = true })
                    Spacer(Modifier.height(12.dp))
                    KanjiModuleCard(store, onClick = { showKanji = true })
                    Spacer(Modifier.height(18.dp))
                }
                if (learningEn) {
                    AlphabetModuleCard(store, onClick = { showAlphabet = true })
                    Spacer(Modifier.height(18.dp))
                }
            }

            val jaLessons = Data.allLessons.filter { it.lang == "ja" && it.source.isEmpty() && matchesLesson(it) }
            val enLessons = Data.allLessons.filter { it.lang == "en" && it.source.isEmpty() && matchesLesson(it) }
            val jaExtra = if (learningJa) Genki.lessons + Jfz.lessons + KanjiWords.categories else emptyList()
            val enExtra = if (learningEn) Oxford.lessons else emptyList()
            val targetLessons = if (learningOther) remember(targetLang) { TargetContent.lessons(targetLang) }.filter(::matchesLesson) else emptyList()
            val visible = if (learningOther) targetLessons
            else (if (learningJa) jaLessons else emptyList()) + (if (learningEn) enLessons else emptyList()) + jaExtra + enExtra

            fun levelGroups(lang: String): List<Pair<String, List<Lesson>>> {
                val byLevel = (if (lang == "ja") jaLessons else enLessons).groupBy { Levels.ofLesson(it) }
                return Levels.ORDER.mapNotNull { lv -> byLevel[lv]?.let { lv to it } }
            }

            if (activeFilter == 0 || activeFilter == 1) {
                Text("Lessons", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                Text(
                    "${store.completedLessons.size}/${visible.size} completed",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                if (learningOther) {
                    val byLevel = targetLessons.groupBy { Levels.ofLesson(it) }
                    (Levels.ORDER + "").forEach { lv ->
                        val lessons = byLevel[lv]
                        if (!lessons.isNullOrEmpty()) {
                            LevelHeader(lv.ifEmpty { "Other" }, "${lessons.size} lessons")
                            lessons.forEach { lesson ->
                                LessonRow(
                                    lesson = lesson,
                                    done = lesson.id in store.completedLessons,
                                    onClick = { openLesson = lesson }
                                )
                                Spacer(Modifier.height(8.dp))
                            }
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                }
                if (!learningOther && learningJa) {
                    levelGroups("ja").forEach { (lv, lessons) ->
                        LevelHeader(lv, "${lessons.size} lessons")
                        lessons.forEach { lesson ->
                            LessonRow(
                                lesson = lesson,
                                done = lesson.id in store.completedLessons,
                                onClick = { openLesson = lesson }
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
                if (!learningOther && learningEn && enLessons.isNotEmpty()) {
                    Spacer(Modifier.height(10.dp))
                    levelGroups("en").forEach { (lv, lessons) ->
                        LevelHeader(lv, "${lessons.size} lessons")
                        lessons.forEach { lesson ->
                            LessonRow(
                                lesson = lesson,
                                done = lesson.id in store.completedLessons,
                                onClick = { openLesson = lesson }
                            )
                            Spacer(Modifier.height(8.dp))
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }

            if (activeFilter == 0 || activeFilter == 2) {
                if (!learningOther && learningJa) {
                    val genkiFiltered = Genki.lessons.filter(::matchesLesson)
                    if (genkiFiltered.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        SectionHeader("📗 Genki Textbook 1", "Official Genki 1 vocabulary — 12 lessons with grammar notes")
                        genkiFiltered.forEach { lesson ->
                            LessonRow(lesson = lesson, done = lesson.id in store.completedLessons, onClick = { openLesson = lesson })
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                    val jfzFiltered = Jfz.lessons.filter(::matchesLesson)
                    if (jfzFiltered.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        SectionHeader("📖 Japanese From Zero", "Book 1 vocabulary — pre-lessons plus 13 lessons")
                        jfzFiltered.forEach { lesson ->
                            LessonRow(lesson = lesson, done = lesson.id in store.completedLessons, onClick = { openLesson = lesson })
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                    val kwFiltered = KanjiWords.categories.filter(::matchesLesson)
                    if (kwFiltered.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        SectionHeader("🗾 5000 Kanji Words", "Kanji vocabulary by theme — 20 categories, daily life to advanced")
                        kwFiltered.forEach { lesson ->
                            LessonRow(lesson = lesson, done = lesson.id in store.completedLessons, onClick = { openLesson = lesson })
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                }
                if (!learningOther && learningEn && enExtra.isNotEmpty()) {
                    val oxFiltered = Oxford.lessons.filter(::matchesLesson)
                    if (oxFiltered.isNotEmpty()) {
                        Spacer(Modifier.height(12.dp))
                        SectionHeader("🇬🇧 Oxford 5000", "The official Oxford 5000 word list — A1 to C1")
                        oxFiltered.forEach { lesson ->
                            LessonRow(lesson = lesson, done = lesson.id in store.completedLessons, onClick = { openLesson = lesson })
                            Spacer(Modifier.height(8.dp))
                        }
                    }
                }
            }

            if (activeFilter == 0 || activeFilter == 3) {
                val wbLessons = WordBank.lessons.filter {
                    ((it.lang == "ja" && learningJa) || (it.lang == "en" && learningEn)) && matchesLesson(it)
                }
                if (wbLessons.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    SectionHeader("🔥 Vocabulary Bank", "1,100+ everyday words in 14 topics plus numbers 1-100 — most frequent words first")
                    wbLessons.forEach { lesson ->
                        LessonRow(lesson = lesson, done = lesson.id in store.completedLessons, onClick = { openLesson = lesson })
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }

            if (activeFilter == 0 || activeFilter == 4) {
                val rpList = (if (learningOther) TargetContent.roleplays(targetLang)
                else Roleplays.all.filter { (it.lang == "ja" && learningJa) || (it.lang == "en" && learningEn) })
                    .filter { q.isEmpty() || it.title.lowercase().contains(q) || it.desc.lowercase().contains(q) }
                if (rpList.isNotEmpty()) {
                    Spacer(Modifier.height(12.dp))
                    SectionHeader("🎭 Roleplay Conversations", "Practice real two-person dialogues with translations and native audio")
                    rpList.forEach { rp ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { openRoleplay = rp },
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(rp.emoji, fontSize = 30.sp)
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(rp.title, fontWeight = FontWeight.Bold)
                                    Text(
                                        rp.desc,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                    Text(
                                        "${rp.turns.size} stages · ${rp.lang.uppercase()}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Icon(Icons.Filled.PlayArrow, contentDescription = "Open")
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }

            if (activeFilter == 0 || activeFilter == 5) {
                if (!learningOther && q.isEmpty()) {
                    Spacer(Modifier.height(18.dp))
                    Text("Chunks — say whole sentences", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        "Learn in phrases, not single words — that's how fluent speakers actually talk.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    PhraseList(store, speaker)
                }

                val catList = (if (learningOther) TargetContent.sentenceCategories(targetLang)
                else Sentences.categories.filter { (it.lang == "ja" && learningJa) || (it.lang == "en" && learningEn) })
                    .filter { q.isEmpty() || it.title.lowercase().contains(q) || it.desc.lowercase().contains(q) }
                if (catList.isNotEmpty()) {
                    Spacer(Modifier.height(18.dp))
                    Text("💬 Conversations & Sentences", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    Text(
                        "Thousands of real sentences by category, with native audio and translations.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(10.dp))
                    catList.forEach { cat ->
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clickable { openCat = cat },
                            shape = RoundedCornerShape(18.dp),
                            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                        ) {
                            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(cat.emoji, fontSize = 30.sp)
                                Spacer(Modifier.width(14.dp))
                                Column(Modifier.weight(1f)) {
                                    Text(cat.title, fontWeight = FontWeight.Bold)
                                    Text(
                                        cat.desc,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                    Text(
                                        "${cat.sentences.size} sentences · ${languageLabel(cat.lang)}",
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.primary
                                    )
                                }
                                Text(cat.sentences.size.toString(), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                            }
                        }
                        Spacer(Modifier.height(8.dp))
                    }
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun KanaModuleCard(store: Store, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
    ) {
        Row(
            Modifier.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(72.dp)) {
                CircularProgressIndicator(
                    progress = { store.kanaProgress() / 100f },
                    modifier = Modifier.size(72.dp),
                    strokeWidth = 8.dp,
                    color = MaterialTheme.colorScheme.primary,
                    trackColor = MaterialTheme.colorScheme.surface
                )
                Text("${store.kanaProgress()}%", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text("Hiragana & Katakana", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "46 characters each, with picture mnemonics and sound practice.",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Start kana →",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }
    }
}

@Composable
private fun KanjiModuleCard(store: Store, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)
    ) {
        Row(
            Modifier.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(72.dp)) {
                CircularProgressIndicator(
                    progress = { store.kanjiProgress() / 100f },
                    modifier = Modifier.size(72.dp),
                    strokeWidth = 8.dp,
                    color = MaterialTheme.colorScheme.secondary,
                    trackColor = MaterialTheme.colorScheme.surface
                )
                Text("${store.kanjiProgress()}%", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text("Kanji (N5)", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "47 essential kanji with readings and picture stories.",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Start kanji →",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
        }
    }
}

@Composable
private fun AlphabetModuleCard(store: Store, onClick: () -> Unit) {
    val learned = AlphabetData.alphabet.count { it.letter in store.learnedKana }
    val pct = if (AlphabetData.alphabet.isEmpty()) 0 else learned * 100 / AlphabetData.alphabet.size
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(20.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.tertiaryContainer)
    ) {
        Row(
            Modifier.padding(20.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Box(contentAlignment = Alignment.Center, modifier = Modifier.size(72.dp)) {
                CircularProgressIndicator(
                    progress = { pct / 100f },
                    modifier = Modifier.size(72.dp),
                    strokeWidth = 8.dp,
                    color = MaterialTheme.colorScheme.tertiary,
                    trackColor = MaterialTheme.colorScheme.surface
                )
                Text("$pct%", fontSize = 12.sp, fontWeight = FontWeight.Bold)
            }
            Spacer(Modifier.width(16.dp))
            Column(Modifier.weight(1f)) {
                Text("English Alphabet", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Text(
                    "A to Z with sounds and example words — perfect for beginners.",
                    style = MaterialTheme.typography.bodySmall
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "Start ABC →",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.tertiary
                )
            }
        }
    }
}

@Composable
private fun LevelHeader(level: String, subtitle: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(Levels.EMOJI[level] ?: "📘", fontSize = 20.sp)
        Spacer(Modifier.width(8.dp))
        Column {
            Text(Levels.label(level), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
            Text(
                subtitle,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun SectionHeader(title: String, subtitle: String) {
    Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
    Text(
        subtitle,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(Modifier.height(6.dp))
}

@Composable
private fun LessonRow(lesson: Lesson, done: Boolean, onClick: () -> Unit) {
    Card(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
    ) {
        Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(lesson.emoji, fontSize = 30.sp)
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(lesson.title, fontWeight = FontWeight.Bold)
                Text(
                    lesson.desc,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
                Text(
                    "${lesson.words.size} words",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (done) {
                Icon(Icons.Filled.CheckCircle, contentDescription = "Done", tint = MaterialTheme.colorScheme.tertiary)
            } else {
                Icon(Icons.Filled.PlayArrow, contentDescription = "Start")
            }
        }
    }
}

@Composable
private fun PhraseList(store: Store, speaker: Speaker) {
    var expanded by remember { mutableStateOf<String?>(null) }
    Data.allPhrases.forEach { p ->
        Card(
            modifier = Modifier
                .fillMaxWidth()
                .clickable { expanded = if (expanded == p.id) null else p.id },
            shape = RoundedCornerShape(16.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
        ) {
            Column(Modifier.padding(14.dp)) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(p.emoji, fontSize = 22.sp)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(p.ja, fontWeight = FontWeight.Bold)
                        if (store.showRomaji) {
                            Text(p.romaji, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                        }
                    }
                    FilledIconButton(
                        onClick = { speak(store, speaker, p.ja, true) },
                        modifier = Modifier.size(36.dp)
                    ) {
                        Icon(Icons.Filled.VolumeUp, contentDescription = "Play", modifier = Modifier.size(18.dp))
                    }
                }
                if (expanded == p.id) {
                    Spacer(Modifier.height(10.dp))
                    Text(p.glossFor(store.nativeLang), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium)
                    Spacer(Modifier.height(6.dp))
                    Text(
                        p.chunks,
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
fun SentenceCategoryScreen(cat: SentenceCategory, store: Store, speaker: Speaker, modifier: Modifier = Modifier, onClose: () -> Unit) {
    val isJa = cat.lang != "en"
    BackHandler(onBack = onClose)
    Column(
        modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 6.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Column(Modifier.weight(1f)) {
                Text(cat.title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.ExtraBold)
                Text(
                    "${cat.sentences.size} sentences · ${cat.desc}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1
                )
            }
            Text(cat.emoji, fontSize = 26.sp)
        }
        LazyColumn(
            Modifier
                .fillMaxSize()
                .padding(horizontal = 16.dp),
            contentPadding = PaddingValues(bottom = 24.dp)
        ) {
            items(cat.sentences, key = { it.id }) { s ->
                Card(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 4.dp),
                    shape = RoundedCornerShape(16.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(Modifier.padding(14.dp), verticalAlignment = Alignment.CenterVertically) {
                        Text(s.emoji, fontSize = 24.sp)
                        Spacer(Modifier.width(10.dp))
                        Column(Modifier.weight(1f)) {
                            Text(
                                if (isJa) s.ja else s.en,
                                fontWeight = FontWeight.Bold,
                                fontSize = 16.sp
                            )
                            if (isJa && store.showRomaji) {
                                Text(
                                    s.romaji,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            Spacer(Modifier.height(2.dp))
                            Text(s.glossFor(store.nativeLang), style = MaterialTheme.typography.bodyMedium)
                        }
                        FilledIconButton(
                            onClick = { speak(store, speaker, if (isJa) s.ja else s.en, isJa) },
                            modifier = Modifier.size(36.dp)
                        ) {
                            Icon(Icons.Filled.VolumeUp, contentDescription = "Hear", modifier = Modifier.size(18.dp))
                        }
                    }
                }
            }
        }
    }
}
