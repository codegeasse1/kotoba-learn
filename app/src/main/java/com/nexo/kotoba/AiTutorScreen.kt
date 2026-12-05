package com.nexo.kotoba

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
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
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.AddCircle
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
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
import kotlinx.coroutines.launch

@Composable
fun AiTutorScreen(
    store: Store,
    speaker: Speaker,
    onOpenModelManager: () -> Unit,
    modifier: Modifier = Modifier,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)
    val ctx = LocalContext.current
    val installed by ModelManager.installedIds.collectAsState()
    var tab by remember { mutableIntStateOf(0) } // 0 = Chat, 1 = Custom Lesson, 2 = Sentence Coach
    var quizWords by remember { mutableStateOf<List<Word>?>(null) }
    var quizTitle by remember { mutableStateOf("") }

    if (quizWords != null) {
        SmartQuizSession(
            title = quizTitle,
            words = quizWords!!,
            targetLang = store.target,
            store = store,
            speaker = speaker,
            modifier = modifier,
            onClose = { quizWords = null }
        )
        return
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .padding(horizontal = 16.dp)
    ) {
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onClose) {
                Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back")
            }
            Column(Modifier.weight(1f)) {
                Text("AI Language Studio", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                Text(
                    "${languageLabel(store.target)} Tutor · ${if (installed.isNotEmpty()) "On-Device AI Active" else "Linguistic Mode"}",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            Surface(
                modifier = Modifier.clickable(onClick = onOpenModelManager),
                shape = RoundedCornerShape(14.dp),
                color = if (installed.isNotEmpty()) MaterialTheme.colorScheme.tertiaryContainer
                else MaterialTheme.colorScheme.primaryContainer
            ) {
                Text(
                    if (installed.isNotEmpty()) "✨ AI Ready" else "⬇ Get AI",
                    Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                    style = MaterialTheme.typography.labelMedium,
                    fontWeight = FontWeight.Bold
                )
            }
        }
        Spacer(Modifier.height(8.dp))

        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterChip(
                selected = tab == 0,
                onClick = { tab = 0 },
                label = { Text("💬 Chat") },
                modifier = Modifier.weight(1f)
            )
            FilterChip(
                selected = tab == 1,
                onClick = { tab = 1 },
                label = { Text("🧪 AI Lesson") },
                modifier = Modifier.weight(1f)
            )
            FilterChip(
                selected = tab == 2,
                onClick = { tab = 2 },
                label = { Text("✍️ Coach") },
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(8.dp))

        when (tab) {
            0 -> AiChatTab(store, speaker, Modifier.weight(1f))
            1 -> AiCustomLessonTab(
                store = store,
                speaker = speaker,
                modifier = Modifier.weight(1f),
                onStartQuiz = { t, w -> quizTitle = t; quizWords = w }
            )
            else -> AiSentenceCoachTab(store, speaker, Modifier.weight(1f))
        }
    }
}

@Composable
private fun AiChatTab(store: Store, speaker: Speaker, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val scenarios = remember {
        listOf(
            "☕ Ordering at a Cafe",
            "🚆 Buying a Train Ticket",
            "🏨 Hotel Check-in",
            "👋 Making a New Friend",
            "🩺 Visiting a Doctor",
            "💼 Job Interview",
            "🌍 Free Conversation"
        )
    }
    val levels = remember { listOf("Beginner", "Intermediate", "Natural") }
    var selectedScenario by remember { mutableStateOf(scenarios.first()) }
    var selectedLevel by remember { mutableStateOf("Beginner") }
    var input by remember { mutableStateOf("") }
    var thinking by remember { mutableStateOf(false) }
    var suggestions by remember { mutableStateOf(initialSuggestions(store.target)) }

    val messages = remember(store.target, selectedScenario) {
        mutableStateListOf(initialGreeting(store.target, store.nativeLang, selectedScenario))
    }
    val listState = rememberLazyListState()

    LaunchedEffect(messages.size) {
        if (messages.isNotEmpty()) listState.animateScrollToItem(messages.lastIndex)
    }

    fun send(text: String) {
        val clean = text.trim()
        if (clean.isEmpty() || thinking) return
        messages.add(AiChatMessage("user", clean))
        input = ""
        thinking = true
        scope.launch {
            val reply = AiEngine.chatTutorTurn(
                ctx = ctx,
                scenario = selectedScenario,
                level = selectedLevel,
                history = messages.toList(),
                userMessage = clean,
                targetLang = store.target,
                nativeLang = store.nativeLang,
                preferredModelId = store.aiModelId
            )
            messages.add(
                AiChatMessage(
                    role = "assistant",
                    targetText = reply.replyTarget,
                    translation = reply.replyNative,
                    coachingNote = reply.coachingTip
                )
            )
            if (reply.suggestions.isNotEmpty()) suggestions = reply.suggestions
            store.addXp(5)
            store.recordPractice()
            speak(store, speaker, reply.replyTarget, store.target != "en")
            thinking = false
        }
    }

    Column(modifier.fillMaxSize()) {
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            scenarios.forEach { sc ->
                FilterChip(
                    selected = selectedScenario == sc,
                    onClick = { selectedScenario = sc },
                    label = { Text(sc, fontSize = 12.sp) }
                )
            }
        }
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            levels.forEach { lv ->
                FilterChip(
                    selected = selectedLevel == lv,
                    onClick = { selectedLevel = lv },
                    label = { Text(lv, fontSize = 11.sp) }
                )
            }
        }
        Spacer(Modifier.height(6.dp))

        LazyColumn(
            state = listState,
            modifier = Modifier.weight(1f).fillMaxWidth(),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            items(messages) { msg ->
                val isUser = msg.role == "user"
                Row(
                    Modifier.fillMaxWidth(),
                    horizontalArrangement = if (isUser) Arrangement.End else Arrangement.Start
                ) {
                    Card(
                        modifier = Modifier.widthIn(max = 310.dp),
                        shape = RoundedCornerShape(18.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = if (isUser) MaterialTheme.colorScheme.primary
                            else MaterialTheme.colorScheme.surface
                        ),
                        border = if (isUser) null else BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                    ) {
                        Column(Modifier.padding(12.dp)) {
                            Row(verticalAlignment = Alignment.CenterVertically) {
                                Text(
                                    msg.targetText,
                                    modifier = Modifier.weight(1f),
                                    color = if (isUser) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurface,
                                    fontWeight = FontWeight.Medium
                                )
                                if (!isUser) {
                                    IconButton(
                                        onClick = { speak(store, speaker, msg.targetText, store.target != "en") },
                                        modifier = Modifier.size(30.dp)
                                    ) {
                                        Icon(Icons.Filled.VolumeUp, contentDescription = "Hear", modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                            if (msg.translation.isNotBlank()) {
                                Spacer(Modifier.height(4.dp))
                                Text(
                                    msg.translation,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (msg.coachingNote.isNotBlank()) {
                                Spacer(Modifier.height(6.dp))
                                Surface(
                                    shape = RoundedCornerShape(10.dp),
                                    color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.65f)
                                ) {
                                    Text(
                                        "💡 ${msg.coachingNote}",
                                        Modifier.padding(horizontal = 8.dp, vertical = 4.dp),
                                        style = MaterialTheme.typography.labelSmall
                                    )
                                }
                            }
                        }
                    }
                }
            }
            if (thinking) {
                item {
                    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(8.dp)) {
                        CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                        Spacer(Modifier.width(8.dp))
                        Text("Tutor is typing…", style = MaterialTheme.typography.labelMedium)
                    }
                }
            }
        }

        if (suggestions.isNotEmpty() && !thinking) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState())
                    .padding(vertical = 4.dp),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                suggestions.forEach { s ->
                    Surface(
                        modifier = Modifier.clickable { send(s) },
                        shape = RoundedCornerShape(14.dp),
                        color = MaterialTheme.colorScheme.secondaryContainer
                    ) {
                        Text(
                            s,
                            Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                            style = MaterialTheme.typography.labelSmall,
                            fontWeight = FontWeight.Medium
                        )
                    }
                }
            }
        }

        Row(
            Modifier
                .fillMaxWidth()
                .padding(vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            OutlinedTextField(
                value = input,
                onValueChange = { input = it },
                modifier = Modifier.weight(1f),
                singleLine = true,
                shape = RoundedCornerShape(20.dp),
                placeholder = { Text("Reply in ${languageLabel(store.target)}…") }
            )
            Spacer(Modifier.width(8.dp))
            FilledIconButton(
                onClick = { send(input) },
                enabled = input.isNotBlank() && !thinking
            ) {
                Icon(Icons.AutoMirrored.Filled.Send, contentDescription = "Send")
            }
        }
    }
}

@Composable
private fun AiCustomLessonTab(
    store: Store,
    speaker: Speaker,
    modifier: Modifier = Modifier,
    onStartQuiz: (String, List<Word>) -> Unit
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var topic by remember { mutableStateOf("") }
    var generating by remember { mutableStateOf(false) }
    var lesson by remember { mutableStateOf<AiCustomLesson?>(null) }

    val quickTopics = listOf(
        "Ordering street food",
        "Airport & luggage",
        "Tech job interview",
        "Renting an apartment",
        "Doctor appointment",
        "Weekend with friends"
    )

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text(
            "Build a custom mini-lesson on ANY topic",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Text(
            "Your on-device AI generates fresh words, pronunciations, dialogues & a quiz tailored to your situation.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(10.dp))

        OutlinedTextField(
            value = topic,
            onValueChange = { topic = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(16.dp),
            placeholder = { Text("e.g. Ordering ramen in Kyoto, Business call…") }
        )
        Spacer(Modifier.height(8.dp))
        Row(
            Modifier.horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            quickTopics.forEach { qt ->
                FilterChip(selected = topic == qt, onClick = { topic = qt }, label = { Text(qt, fontSize = 11.sp) })
            }
        }
        Spacer(Modifier.height(10.dp))

        Button(
            onClick = {
                generating = true
                scope.launch {
                    lesson = AiEngine.generateCustomLesson(ctx, topic, store.target, store.nativeLang, store.aiModelId)
                    generating = false
                }
            },
            enabled = !generating,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp)
        ) {
            if (generating) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                Spacer(Modifier.width(8.dp))
                Text("Generating lesson…")
            } else {
                Icon(Icons.Filled.AutoAwesome, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Generate Fresh Lesson")
            }
        }

        lesson?.let { l ->
            Spacer(Modifier.height(16.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(l.title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                    Text(
                        if (l.fromOnDeviceAi) "✨ Generated by On-Device AI" else "✨ Smart Topic Pack",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                }
                TextButton(onClick = {
                    store.addNewCards(l.words.map { it.id })
                }) {
                    Icon(Icons.Filled.AddCircle, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(4.dp))
                    Text("Save to SRS")
                }
            }
            Spacer(Modifier.height(8.dp))

            l.words.forEach { w ->
                val main = if (store.target == "en") w.en else w.kana.ifEmpty { w.en }
                Card(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                    shape = RoundedCornerShape(14.dp),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
                ) {
                    Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Column(Modifier.weight(1f)) {
                            Text(main, fontWeight = FontWeight.Bold, fontSize = 16.sp)
                            val pron = if (store.target == "en") w.ipa else w.romaji
                            if (pron.isNotBlank()) {
                                Text(pron, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                            }
                            Text(w.glossFor(store.nativeLang), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        }
                        FilledIconButton(
                            onClick = { speak(store, speaker, main, store.target != "en") },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(Icons.Filled.VolumeUp, contentDescription = "Hear", modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }

            if (l.dialogues.isNotEmpty()) {
                Spacer(Modifier.height(12.dp))
                Text("Real Sentences", style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                Spacer(Modifier.height(6.dp))
                l.dialogues.forEach { d ->
                    Card(
                        modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp),
                        shape = RoundedCornerShape(14.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant)
                    ) {
                        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                            Column(Modifier.weight(1f)) {
                                Text(d.text, fontWeight = FontWeight.SemiBold)
                                if (d.gloss.isNotBlank()) {
                                    Text(d.gloss, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                                }
                            }
                            IconButton(onClick = { speak(store, speaker, d.text, store.target != "en") }) {
                                Icon(Icons.Filled.VolumeUp, contentDescription = "Hear")
                            }
                        }
                    }
                }
            }

            Spacer(Modifier.height(12.dp))
            Button(
                onClick = { onStartQuiz(l.title, l.words) },
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(16.dp)
            ) {
                Icon(Icons.Filled.PlayArrow, contentDescription = null)
                Spacer(Modifier.width(6.dp))
                Text("Quiz Me on This Topic")
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun AiSentenceCoachTab(store: Store, speaker: Speaker, modifier: Modifier = Modifier) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var sentence by remember { mutableStateOf("") }
    var focusWord by remember { mutableStateOf("") }
    var checking by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<AiSentenceCheck?>(null) }

    Column(modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
        Text(
            "Write a sentence & get AI feedback",
            style = MaterialTheme.typography.titleMedium,
            fontWeight = FontWeight.Bold
        )
        Text(
            "Practice writing in ${languageLabel(store.target)}. Your AI coach fixes grammar, explains why, and suggests natural phrasing.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(12.dp))

        OutlinedTextField(
            value = focusWord,
            onValueChange = { focusWord = it },
            modifier = Modifier.fillMaxWidth(),
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            label = { Text("Optional focus word") },
            placeholder = { Text("e.g. although, 食べる, mañana") }
        )
        Spacer(Modifier.height(8.dp))
        OutlinedTextField(
            value = sentence,
            onValueChange = { sentence = it },
            modifier = Modifier.fillMaxWidth(),
            minLines = 3,
            maxLines = 5,
            shape = RoundedCornerShape(14.dp),
            label = { Text("Your ${languageLabel(store.target)} sentence") },
            placeholder = { Text("Type any sentence you want checked…") }
        )
        Spacer(Modifier.height(12.dp))

        Button(
            onClick = {
                checking = true
                scope.launch {
                    result = AiEngine.checkUserSentence(ctx, sentence, focusWord, store.target, store.nativeLang, store.aiModelId)
                    store.addXp(5)
                    store.recordPractice()
                    checking = false
                }
            },
            enabled = sentence.isNotBlank() && !checking,
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(16.dp)
        ) {
            if (checking) {
                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                Spacer(Modifier.width(8.dp))
                Text("Analyzing…")
            } else {
                Text("✨ Check & Improve Sentence")
            }
        }

        result?.let { r ->
            Spacer(Modifier.height(16.dp))
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f))
            ) {
                Column(Modifier.padding(16.dp)) {
                    Surface(
                        shape = RoundedCornerShape(8.dp),
                        color = MaterialTheme.colorScheme.tertiaryContainer
                    ) {
                        Text(
                            r.verdict,
                            Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                            style = MaterialTheme.typography.labelMedium,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    Spacer(Modifier.height(10.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            r.correctedSentence,
                            modifier = Modifier.weight(1f),
                            style = MaterialTheme.typography.titleMedium,
                            fontWeight = FontWeight.Bold
                        )
                        FilledIconButton(
                            onClick = { speak(store, speaker, r.correctedSentence, store.target != "en") },
                            modifier = Modifier.size(34.dp)
                        ) {
                            Icon(Icons.Filled.VolumeUp, contentDescription = "Hear", modifier = Modifier.size(16.dp))
                        }
                    }
                    if (r.explanation.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(r.explanation, style = MaterialTheme.typography.bodyMedium)
                    }
                    if (r.alternative.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        Text(
                            "Natural alternative: ${r.alternative}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.primary,
                            fontWeight = FontWeight.SemiBold
                        )
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}

private fun initialGreeting(target: String, native: String, scenario: String): AiChatMessage {
    val (msg, trans) = when (target) {
        "ja" -> "こんにちは！きょうは「$scenario」をれんしゅうしましょう。なんでも話してみてください！" to
            "Hello! Let's practice \"$scenario\" today. Try saying anything!"
        "es" -> "¡Hola! Practiquemos \"$scenario\" hoy. ¿Cómo estás?" to
            "Hello! Let's practice \"$scenario\" today. How are you?"
        "fr" -> "Bonjour ! Pratiquons \"$scenario\" ensemble. Comment ça va ?" to
            "Hello! Let's practice \"$scenario\" together. How are you?"
        "de" -> "Hallo! Lass uns heute \"$scenario\" üben. Wie geht es dir?" to
            "Hello! Let's practice \"$scenario\" today. How are you?"
        else -> "Hi there! Let's practice \"$scenario\". Go ahead and say your first line!" to ""
    }
    return AiChatMessage("assistant", msg, if (native == target) "" else trans)
}

private fun initialSuggestions(target: String): List<String> = when (target) {
    "ja" -> listOf("こんにちは！元気です。", "コーヒーを一つください。", "駅はどこですか？")
    "es" -> listOf("¡Hola! Estoy muy bien.", "Un café, por favor.", "¿Dónde está la estación?")
    "fr" -> listOf("Bonjour ! Ça va bien.", "Un café, s'il vous plaît.", "Où est la gare ?")
    "de" -> listOf("Hallo! Mir geht es gut.", "Einen Kaffee, bitte.", "Wo ist der Bahnhof?")
    else -> listOf("Hi! I'd like to order a coffee.", "Could you help me find the station?", "Nice to meet you!")
}
