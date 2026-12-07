package com.nexo.kotoba

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lightbulb
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilledIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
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
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.util.Random
import kotlin.math.min

enum class SmartQuestionKind {
    CONTEXT_CLOZE,
    SENTENCE_BUILDER,
    LISTENING_CHOICE,
    MEANING_TO_TARGET,
    TYPE_RECALL,
    AI_WRITE_SENTENCE
}

data class SmartQuestion(
    val kind: SmartQuestionKind,
    val word: Word,
    val promptTitle: String,
    val promptBody: String,
    val hint: String = "",
    val audioText: String? = null,
    val options: List<String> = emptyList(),
    val correctIndex: Int = -1,
    val expectedAnswer: String = "",
    val scrambledTokens: List<String> = emptyList(),
    val fullSentence: String = "",
    val isAiGenerated: Boolean = false
)

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SmartQuizSession(
    title: String,
    words: List<Word>,
    targetLang: String,
    store: Store,
    speaker: Speaker,
    lessonIdToComplete: String? = null,
    modifier: Modifier = Modifier,
    onClose: () -> Unit
) {
    BackHandler(onBack = onClose)
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val nativeLang = store.nativeLang
    val installedAi by ModelManager.installedIds.collectAsState()
    val hasAiModel = installedAi.isNotEmpty() && ModelManager.isSupportedAbi()

    var sessionSeed by remember { mutableIntStateOf(0) }
    var loadingQuiz by remember { mutableStateOf(true) }
    var loadError by remember { mutableStateOf<String?>(null) }
    var questions by remember { mutableStateOf<List<SmartQuestion>>(emptyList()) }
    var index by remember { mutableIntStateOf(0) }
    var score by remember { mutableIntStateOf(0) }
    var combo by remember { mutableIntStateOf(0) }
    var bestCombo by remember { mutableIntStateOf(0) }
    var finished by remember { mutableStateOf(false) }

    // Per-question interaction state
    var pickedOption by remember { mutableIntStateOf(-1) }
    var typedText by remember { mutableStateOf("") }
    val selectedTileIndices = remember { mutableStateListOf<Int>() }
    var checked by remember { mutableStateOf(false) }
    var wasCorrect by remember { mutableStateOf(false) }
    var showHint by remember { mutableStateOf(false) }

    // AI explanation & AI sentence grading state
    var aiExplanation by remember { mutableStateOf<String?>(null) }
    var loadingExplain by remember { mutableStateOf(false) }
    var sentenceCheck by remember { mutableStateOf<AiSentenceCheck?>(null) }
    var checkingSentence by remember { mutableStateOf(false) }

    LaunchedEffect(sessionSeed, words, targetLang, nativeLang) {
        loadingQuiz = true
        loadError = null
        questions = try {
            withContext(Dispatchers.Default) {
                buildSmartQuiz(ctx, words, targetLang, nativeLang, store.aiModelId, hasAiModel)
            }
        } catch (t: Throwable) {
            loadError = t.message ?: t.javaClass.simpleName
            emptyList()
        }
        index = 0
        score = 0
        combo = 0
        bestCombo = 0
        finished = false
        pickedOption = -1
        typedText = ""
        selectedTileIndices.clear()
        checked = false
        wasCorrect = false
        showHint = false
        aiExplanation = null
        sentenceCheck = null
        loadingQuiz = false
    }

    fun resetQuestionUi() {
        pickedOption = -1
        typedText = ""
        selectedTileIndices.clear()
        checked = false
        wasCorrect = false
        showHint = false
        aiExplanation = null
        sentenceCheck = null
    }

    fun submitAnswer(correct: Boolean, wordId: String) {
        checked = true
        wasCorrect = correct
        if (correct) {
            score += 1
            combo += 1
            if (combo > bestCombo) bestCombo = combo
            store.addXp(if (combo >= 3) 12 else 8)
            store.recordPractice()
        } else {
            combo = 0
            // Queue missed word into SRS if not yet present, or keep it active
            store.addNewCards(listOf(wordId))
        }
    }

    fun advance() {
        if (index >= questions.lastIndex) {
            if (lessonIdToComplete != null && score >= (questions.size * 0.6f).toInt().coerceAtLeast(1)) {
                store.completeLesson(lessonIdToComplete, words.map { it.id })
            } else {
                store.recordPractice()
            }
            finished = true
        } else {
            index += 1
            resetQuestionUi()
        }
    }

    Column(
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
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold, maxLines = 1)
                Text(
                    if (AiEngine.isReady()) "✨ On-Device AI Adaptive Mode" else "Dynamic Context Quiz",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.primary
                )
            }
            if (combo >= 2 && !finished) {
                Surface(
                    shape = RoundedCornerShape(12.dp),
                    color = MaterialTheme.colorScheme.tertiaryContainer
                ) {
                    Text(
                        "🔥 ${combo}x",
                        Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
                        style = MaterialTheme.typography.labelMedium,
                        fontWeight = FontWeight.ExtraBold,
                        color = MaterialTheme.colorScheme.onTertiaryContainer
                    )
                }
            }
        }

        if (loadingQuiz) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    CircularProgressIndicator()
                    Spacer(Modifier.height(14.dp))
                    Text(
                        if (hasAiModel) "✨ Crafting fresh AI questions…"
                        else "Preparing dynamic quiz…",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            return@Column
        }

        if (questions.isEmpty()) {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Text(
                        loadError ?: "Not enough words to build a quiz yet.",
                        style = MaterialTheme.typography.bodyLarge,
                        textAlign = TextAlign.Center
                    )
                    Spacer(Modifier.height(12.dp))
                    Button(onClick = onClose) { Text("Back") }
                }
            }
            return@Column
        }

        if (finished) {
            val pct = (score * 100) / questions.size.coerceAtLeast(1)
            Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .padding(vertical = 20.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(if (pct >= 80) "🏆" else if (pct >= 50) "🌟" else "💪", fontSize = 68.sp)
                Spacer(Modifier.height(12.dp))
                Text(
                    if (pct >= 80) "Outstanding!" else if (pct >= 50) "Solid progress!" else "Keep practicing!",
                    style = MaterialTheme.typography.headlineMedium,
                    fontWeight = FontWeight.ExtraBold
                )
                Spacer(Modifier.height(6.dp))
                Text(
                    "$score / ${questions.size} correct ($pct%) · Best streak ${bestCombo}x",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(20.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(20.dp),
                    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.primaryContainer)
                ) {
                    Row(
                        Modifier.fillMaxWidth().padding(18.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly
                    ) {
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("$pct%", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                            Text("Accuracy", style = MaterialTheme.typography.labelSmall)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("+${score * 8}", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                            Text("XP Earned", style = MaterialTheme.typography.labelSmall)
                        }
                        Column(horizontalAlignment = Alignment.CenterHorizontally) {
                            Text("${bestCombo}x", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.ExtraBold)
                            Text("Max Combo", style = MaterialTheme.typography.labelSmall)
                        }
                    }
                }
                Spacer(Modifier.height(20.dp))
                Button(
                    onClick = { sessionSeed += 1 },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Icon(Icons.Filled.Refresh, contentDescription = null)
                    Spacer(Modifier.width(8.dp))
                    Text("Generate brand-new quiz")
                }
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = onClose,
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp)
                ) {
                    Text("Done")
                }
            }
            return@Column
        }

        val q = questions[index]
        LaunchedEffect(sessionSeed, index) {
            if (q.kind == SmartQuestionKind.LISTENING_CHOICE && q.audioText != null) {
                speak(store, speaker, q.audioText, targetLang != "en")
            }
        }

        LinearProgressIndicator(
            progress = { (index + 1).toFloat() / questions.size.toFloat() },
            modifier = Modifier.fillMaxWidth().height(7.dp),
            strokeCap = StrokeCap.Round
        )
        Spacer(Modifier.height(8.dp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                "Question ${index + 1}/${questions.size}",
                style = MaterialTheme.typography.labelMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.weight(1f))
            Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (q.isAiGenerated) MaterialTheme.colorScheme.secondaryContainer
                else MaterialTheme.colorScheme.surfaceVariant
            ) {
                Text(
                    kindBadge(q.kind, q.isAiGenerated),
                    Modifier.padding(horizontal = 8.dp, vertical = 3.dp),
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = FontWeight.SemiBold
                )
            }
        }
        Spacer(Modifier.height(12.dp))

        Column(
            Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState())
        ) {
            Card(
                modifier = Modifier.fillMaxWidth(),
                shape = RoundedCornerShape(22.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
                border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant)
            ) {
                Column(Modifier.fillMaxWidth().padding(20.dp)) {
                    Text(
                        q.promptTitle,
                        style = MaterialTheme.typography.labelLarge,
                        color = MaterialTheme.colorScheme.primary,
                        fontWeight = FontWeight.Bold
                    )
                    Spacer(Modifier.height(8.dp))
                    if (q.kind == SmartQuestionKind.LISTENING_CHOICE) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            Button(
                                onClick = {
                                    q.audioText?.let { speak(store, speaker, it, targetLang != "en") }
                                },
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Icon(Icons.Filled.VolumeUp, contentDescription = null)
                                Spacer(Modifier.width(6.dp))
                                Text("Listen")
                            }
                            OutlinedButton(
                                onClick = {
                                    q.audioText?.let { speakSlow(store, speaker, it, targetLang != "en") }
                                },
                                shape = RoundedCornerShape(14.dp)
                            ) {
                                Text("🐢 Slow")
                            }
                        }
                    } else {
                        Text(
                            q.promptBody,
                            style = MaterialTheme.typography.titleLarge,
                            fontWeight = FontWeight.Bold
                        )
                    }
                    if (q.audioText != null && q.kind != SmartQuestionKind.LISTENING_CHOICE) {
                        Spacer(Modifier.height(8.dp))
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            FilledIconButton(
                                onClick = { speak(store, speaker, q.audioText, targetLang != "en") },
                                modifier = Modifier.size(34.dp)
                            ) {
                                Icon(Icons.Filled.VolumeUp, contentDescription = "Hear", modifier = Modifier.size(18.dp))
                            }
                            Spacer(Modifier.width(8.dp))
                            Text(
                                "Hear pronunciation",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    if (q.hint.isNotBlank()) {
                        Spacer(Modifier.height(8.dp))
                        if (showHint) {
                            Surface(
                                shape = RoundedCornerShape(10.dp),
                                color = MaterialTheme.colorScheme.tertiaryContainer.copy(alpha = 0.6f)
                            ) {
                                Text(
                                    "💡 Hint: ${q.hint}",
                                    Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                    style = MaterialTheme.typography.bodySmall
                                )
                            }
                        } else if (!checked) {
                            TextButton(onClick = { showHint = true }) {
                                Icon(Icons.Filled.Lightbulb, contentDescription = null, modifier = Modifier.size(16.dp))
                                Spacer(Modifier.width(4.dp))
                                Text("Show clue")
                            }
                        }
                    }
                }
            }
            Spacer(Modifier.height(14.dp))

            when (q.kind) {
                SmartQuestionKind.CONTEXT_CLOZE,
                SmartQuestionKind.LISTENING_CHOICE,
                SmartQuestionKind.MEANING_TO_TARGET -> {
                    q.options.forEachIndexed { idx, opt ->
                        val isCorrect = idx == q.correctIndex
                        val isPicked = idx == pickedOption
                        val bg = when {
                            !checked -> MaterialTheme.colorScheme.surface
                            isCorrect -> MaterialTheme.colorScheme.tertiaryContainer
                            isPicked -> MaterialTheme.colorScheme.errorContainer
                            else -> MaterialTheme.colorScheme.surface
                        }
                        val border = when {
                            !checked -> MaterialTheme.colorScheme.outlineVariant
                            isCorrect -> MaterialTheme.colorScheme.tertiary
                            isPicked -> MaterialTheme.colorScheme.error
                            else -> MaterialTheme.colorScheme.outlineVariant
                        }
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 4.dp)
                                .clickable(enabled = !checked) {
                                    pickedOption = idx
                                    submitAnswer(isCorrect, q.word.id)
                                },
                            shape = RoundedCornerShape(16.dp),
                            colors = CardDefaults.cardColors(containerColor = bg),
                            border = BorderStroke(if (checked && (isCorrect || isPicked)) 2.dp else 1.dp, border)
                        ) {
                            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                                Text(opt, modifier = Modifier.weight(1f), fontWeight = FontWeight.Medium, fontSize = 16.sp)
                                if (checked && isCorrect) {
                                    Icon(Icons.Filled.CheckCircle, contentDescription = null, tint = MaterialTheme.colorScheme.tertiary)
                                }
                            }
                        }
                    }
                }

                SmartQuestionKind.SENTENCE_BUILDER -> {
                    // Assembled answer tray
                    Card(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceVariant.copy(alpha = 0.5f))
                    ) {
                        Column(Modifier.padding(14.dp)) {
                            Text(
                                "Your sentence:",
                                style = MaterialTheme.typography.labelSmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            Spacer(Modifier.height(6.dp))
                            if (selectedTileIndices.isEmpty()) {
                                Text(
                                    "Tap tiles below in the right order…",
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            } else {
                                FlowRow(
                                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                                    verticalArrangement = Arrangement.spacedBy(6.dp)
                                ) {
                                    selectedTileIndices.forEach { tokIdx ->
                                        FilterChip(
                                            selected = true,
                                            onClick = { if (!checked) selectedTileIndices.remove(tokIdx) },
                                            label = { Text(q.scrambledTokens[tokIdx], fontWeight = FontWeight.SemiBold) }
                                        )
                                    }
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp)
                    ) {
                        q.scrambledTokens.forEachIndexed { tokIdx, token ->
                            val used = tokIdx in selectedTileIndices
                            FilterChip(
                                selected = false,
                                enabled = !used && !checked,
                                onClick = { if (!used && !checked) selectedTileIndices.add(tokIdx) },
                                label = { Text(if (used) "···" else token) }
                            )
                        }
                    }
                    if (!checked) {
                        Spacer(Modifier.height(14.dp))
                        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(
                                onClick = { selectedTileIndices.clear() },
                                enabled = selectedTileIndices.isNotEmpty()
                            ) { Text("Clear") }
                            Button(
                                onClick = {
                                    val built = joinTokens(selectedTileIndices.map { q.scrambledTokens[it] }, targetLang)
                                    val isOk = normQuiz(built) == normQuiz(q.expectedAnswer)
                                    submitAnswer(isOk, q.word.id)
                                },
                                enabled = selectedTileIndices.isNotEmpty(),
                                modifier = Modifier.weight(1f)
                            ) { Text("Check order") }
                        }
                    }
                }

                SmartQuestionKind.TYPE_RECALL -> {
                    OutlinedTextField(
                        value = typedText,
                        onValueChange = { if (!checked) typedText = it },
                        modifier = Modifier.fillMaxWidth(),
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        placeholder = { Text("Type in ${languageLabel(targetLang)}…") }
                    )
                    if (!checked) {
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = {
                                val ok = isRecallMatch(typedText, q, targetLang)
                                submitAnswer(ok, q.word.id)
                            },
                            enabled = typedText.isNotBlank(),
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp)
                        ) { Text("Check answer") }
                    }
                }

                SmartQuestionKind.AI_WRITE_SENTENCE -> {
                    OutlinedTextField(
                        value = typedText,
                        onValueChange = { if (!checked) typedText = it },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 2,
                        maxLines = 4,
                        shape = RoundedCornerShape(16.dp),
                        placeholder = { Text("Write a short sentence using \"${q.expectedAnswer}\"…") }
                    )
                    if (!checked) {
                        Spacer(Modifier.height(12.dp))
                        Button(
                            onClick = {
                                checkingSentence = true
                                scope.launch {
                                    val res = AiEngine.checkUserSentence(
                                        ctx, typedText, q.expectedAnswer, targetLang, nativeLang, store.aiModelId
                                    )
                                    sentenceCheck = res
                                    checkingSentence = false
                                    val ok = !res.verdict.contains("tweak", ignoreCase = true)
                                    submitAnswer(ok, q.word.id)
                                }
                            },
                            enabled = typedText.isNotBlank() && !checkingSentence,
                            modifier = Modifier.fillMaxWidth(),
                            shape = RoundedCornerShape(14.dp)
                        ) {
                            if (checkingSentence) {
                                CircularProgressIndicator(Modifier.size(18.dp), strokeWidth = 2.dp, color = MaterialTheme.colorScheme.onPrimary)
                                Spacer(Modifier.width(8.dp))
                                Text("AI grading…")
                            } else {
                                Icon(Icons.Filled.AutoAwesome, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Check with AI Coach")
                            }
                        }
                    }
                }
            }

            if (checked) {
                Spacer(Modifier.height(14.dp))
                Card(
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(18.dp),
                    colors = CardDefaults.cardColors(
                        containerColor = if (wasCorrect) MaterialTheme.colorScheme.tertiaryContainer
                        else MaterialTheme.colorScheme.errorContainer
                    )
                ) {
                    Column(Modifier.padding(16.dp)) {
                        Text(
                            if (wasCorrect) "✓ Correct!" else "✗ Not quite",
                            fontWeight = FontWeight.ExtraBold,
                            style = MaterialTheme.typography.titleMedium
                        )
                        if (q.fullSentence.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text(q.fullSentence, fontWeight = FontWeight.SemiBold)
                        } else if (!wasCorrect && q.expectedAnswer.isNotBlank()) {
                            Spacer(Modifier.height(4.dp))
                            Text("Answer: ${q.expectedAnswer}", fontWeight = FontWeight.SemiBold)
                        }
                        sentenceCheck?.let { sc ->
                            Spacer(Modifier.height(6.dp))
                            Text("${sc.verdict}: ${sc.correctedSentence}", fontWeight = FontWeight.Bold)
                            if (sc.explanation.isNotBlank()) Text(sc.explanation, style = MaterialTheme.typography.bodySmall)
                            if (sc.alternative.isNotBlank()) Text("Native style: ${sc.alternative}", style = MaterialTheme.typography.bodySmall)
                        }
                        Spacer(Modifier.height(8.dp))
                        if (aiExplanation != null) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = MaterialTheme.colorScheme.surface.copy(alpha = 0.7f)
                            ) {
                                Text(aiExplanation!!, Modifier.padding(10.dp), style = MaterialTheme.typography.bodySmall)
                            }
                        } else {
                            OutlinedButton(
                                onClick = {
                                    loadingExplain = true
                                    scope.launch {
                                        val userAns = when {
                                            pickedOption >= 0 -> q.options.getOrElse(pickedOption) { "" }
                                            typedText.isNotBlank() -> typedText
                                            else -> ""
                                        }
                                        aiExplanation = AiEngine.explainQuizAnswer(
                                            ctx, q.promptBody, q.expectedAnswer, userAns, targetLang, nativeLang, store.aiModelId
                                        )
                                        loadingExplain = false
                                    }
                                },
                                enabled = !loadingExplain
                            ) {
                                Text(if (loadingExplain) "Thinking…" else "🤖 Explain why")
                            }
                        }
                    }
                }
                Spacer(Modifier.height(12.dp))
                Button(
                    onClick = { advance() },
                    modifier = Modifier.fillMaxWidth(),
                    shape = RoundedCornerShape(16.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = if (wasCorrect) MaterialTheme.colorScheme.tertiary else MaterialTheme.colorScheme.primary
                    )
                ) {
                    Text(if (index >= questions.lastIndex) "Finish Quiz" else "Continue →")
                }
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

private fun kindBadge(kind: SmartQuestionKind, ai: Boolean): String {
    val prefix = if (ai) "✨ AI · " else ""
    return prefix + when (kind) {
        SmartQuestionKind.CONTEXT_CLOZE -> "Fill the Blank"
        SmartQuestionKind.SENTENCE_BUILDER -> "Sentence Builder"
        SmartQuestionKind.LISTENING_CHOICE -> "Listening"
        SmartQuestionKind.MEANING_TO_TARGET -> "Recall"
        SmartQuestionKind.TYPE_RECALL -> "Type Word"
        SmartQuestionKind.AI_WRITE_SENTENCE -> "Free Writing"
    }
}

private fun normQuiz(s: String): String =
    s.trim().lowercase()
        .replace(Regex("[。、．，.!?！？،؟।'\"]"), "")
        .replace(Regex("\\s+"), " ")
        .trim()

private fun isRecallMatch(typed: String, q: SmartQuestion, targetLang: String): Boolean {
    val n = normQuiz(typed)
    if (n.isEmpty()) return false
    if (n == normQuiz(q.expectedAnswer)) return true
    val candidates = buildList {
        if (targetLang == "ja") {
            if (q.word.kana.isNotBlank()) add(q.word.kana)
            if (q.word.kanji.isNotBlank()) add(q.word.kanji)
        }
        if (q.word.romaji.isNotBlank()) add(q.word.romaji)
    }
    return candidates.any { normQuiz(it) == n }
}

private fun tokenizeForBuilder(sentence: String, lang: String): List<String> {
    val clean = sentence.trim().trimEnd('.', '!', '?', '。', '！', '？', '।', '؟')
    if (clean.isBlank()) return emptyList()
    if (lang == "ja") {
        val spaces = clean.split(Regex("\\s+")).filter { it.isNotBlank() }
        if (spaces.size >= 3) return spaces
        // Split Japanese sentence on natural phrase/particle boundaries only — never chop mid-word
        val particles = setOf('は', 'が', 'を', 'に', 'で', 'へ', 'と', 'も', 'の', 'か', '、')
        val chunks = mutableListOf<String>()
        val cur = StringBuilder()
        for (idx in clean.indices) {
            val ch = clean[idx]
            cur.append(ch)
            val remaining = clean.length - 1 - idx
            if (ch in particles && cur.length >= 2 && remaining >= 2) {
                chunks.add(cur.toString().trim('、'))
                cur.setLength(0)
            }
        }
        if (cur.isNotEmpty()) chunks.add(cur.toString())
        val nonBlank = chunks.filter { it.isNotBlank() }
        return if (nonBlank.size >= 3) nonBlank else listOf(clean)
    }
    return clean.split(Regex("\\s+")).filter { it.isNotBlank() }
}

private fun joinTokens(tokens: List<String>, lang: String): String =
    if (lang == "ja") tokens.joinToString("") else tokens.joinToString(" ")

private suspend fun buildSmartQuiz(
    ctx: android.content.Context,
    words: List<Word>,
    targetLang: String,
    nativeLang: String,
    preferredModelId: String,
    aiAvailable: Boolean
): List<SmartQuestion> {
    if (words.isEmpty()) return emptyList()
    val rnd = Random(System.nanoTime())
    val allTargetPool = wordsForLanguage(targetLang)
    val pool = if (words.size >= 4) words else (words + allTargetPool).distinctBy { it.id }
    val picked = words.shuffled(rnd).take(min(8, words.size))

    val out = mutableListOf<SmartQuestion>()
    picked.forEachIndexed { idx, w ->
        val term = targetTermFor(w, targetLang)
        val kind = when (idx % 5) {
            0 -> SmartQuestionKind.CONTEXT_CLOZE
            1 -> SmartQuestionKind.SENTENCE_BUILDER
            2 -> SmartQuestionKind.LISTENING_CHOICE
            3 -> SmartQuestionKind.MEANING_TO_TARGET
            else -> if (aiAvailable && idx == picked.lastIndex) SmartQuestionKind.AI_WRITE_SENTENCE else SmartQuestionKind.TYPE_RECALL
        }

        when (kind) {
            SmartQuestionKind.CONTEXT_CLOZE -> {
                val cloze = if (aiAvailable && idx < 2) {
                    AiEngine.generateAiCloze(ctx, w, targetLang, nativeLang, preferredModelId)
                } else {
                    LinguisticEngine.buildClozeItem(w, targetLang, nativeLang)
                }
                val distractors = pool
                    .asSequence()
                    .filter { it.id != w.id }
                    .map { targetTermFor(it, targetLang) }
                    .filter { it.isNotBlank() && !it.equals(term, ignoreCase = true) }
                    .distinct()
                    .toList()
                    .shuffled(rnd)
                    .take(3)
                val opts = (distractors + term).distinct().shuffled(rnd)
                if (cloze != null && opts.size >= 2) {
                    out.add(
                        SmartQuestion(
                            kind = SmartQuestionKind.CONTEXT_CLOZE,
                            word = w,
                            promptTitle = "Complete the sentence",
                            promptBody = cloze.sentenceWithBlank,
                            hint = cloze.translation,
                            audioText = cloze.fullSentence,
                            options = opts,
                            correctIndex = opts.indexOf(term),
                            expectedAnswer = term,
                            fullSentence = cloze.fullSentence,
                            isAiGenerated = cloze.fromOnDeviceAi
                        )
                    )
                } else {
                    out.add(buildMeaningQuestion(w, pool, targetLang, nativeLang, rnd))
                }
            }

            SmartQuestionKind.SENTENCE_BUILDER -> {
                val ex = LinguisticEngine.realExamplesForWord(w, targetLang, nativeLang, randomize = true).firstOrNull()
                val sentence = ex?.text ?: ""
                val tokens = tokenizeForBuilder(sentence, targetLang)
                if (tokens.size in 3..9) {
                    val shuffled = tokens.shuffled(rnd).let { if (it == tokens) it.reversed() else it }
                    out.add(
                        SmartQuestion(
                            kind = SmartQuestionKind.SENTENCE_BUILDER,
                            word = w,
                            promptTitle = "Build the sentence",
                            promptBody = ex?.gloss?.ifBlank { w.glossFor(nativeLang) } ?: w.glossFor(nativeLang),
                            hint = "Includes \"$term\"",
                            audioText = sentence,
                            expectedAnswer = joinTokens(tokens, targetLang),
                            scrambledTokens = shuffled,
                            fullSentence = sentence
                        )
                    )
                } else {
                    out.add(buildMeaningQuestion(w, pool, targetLang, nativeLang, rnd))
                }
            }

            SmartQuestionKind.LISTENING_CHOICE -> {
                val ex = LinguisticEngine.realExamplesForWord(w, targetLang, nativeLang, randomize = true).firstOrNull()
                val audio = if (ex != null && ex.text.length < 75) ex.text else term
                val correctGloss = w.glossFor(nativeLang)
                val distractors = pool
                    .asSequence()
                    .filter { it.id != w.id }
                    .map { it.glossFor(nativeLang) }
                    .filter { it.isNotBlank() && !it.equals(correctGloss, ignoreCase = true) }
                    .distinct()
                    .toList()
                    .shuffled(rnd)
                    .take(3)
                val opts = (distractors + correctGloss).distinct().shuffled(rnd)
                if (opts.size >= 2) {
                    out.add(
                        SmartQuestion(
                            kind = SmartQuestionKind.LISTENING_CHOICE,
                            word = w,
                            promptTitle = "Listening comprehension — tap Listen & match the meaning",
                            promptBody = "",
                            hint = w.romaji.ifBlank { w.ipa }.ifBlank { "Starts with '${term.take(1)}…'" },
                            audioText = audio,
                            options = opts,
                            correctIndex = opts.indexOf(correctGloss),
                            expectedAnswer = correctGloss,
                            fullSentence = audio
                        )
                    )
                } else {
                    out.add(buildMeaningQuestion(w, pool, targetLang, nativeLang, rnd))
                }
            }

            SmartQuestionKind.MEANING_TO_TARGET -> {
                out.add(buildMeaningQuestion(w, pool, targetLang, nativeLang, rnd))
            }

            SmartQuestionKind.TYPE_RECALL -> {
                val clue = if (targetLang == "ja" && w.romaji.isNotBlank()) "Romaji: ${w.romaji}" else w.ipa
                out.add(
                    SmartQuestion(
                        kind = SmartQuestionKind.TYPE_RECALL,
                        word = w,
                        promptTitle = "Recall & type in ${languageLabel(targetLang)}",
                        promptBody = "${w.emoji}  ${w.glossFor(nativeLang)}",
                        hint = clue.ifBlank { "Starts with '${term.take(1)}…'" },
                        audioText = term,
                        expectedAnswer = term
                    )
                )
            }

            SmartQuestionKind.AI_WRITE_SENTENCE -> {
                out.add(
                    SmartQuestion(
                        kind = SmartQuestionKind.AI_WRITE_SENTENCE,
                        word = w,
                        promptTitle = "AI Writing Challenge",
                        promptBody = "Write a natural sentence using \"$term\" (${w.glossFor(nativeLang)})",
                        hint = "Keep it simple and real-life!",
                        audioText = term,
                        expectedAnswer = term,
                        isAiGenerated = true
                    )
                )
            }
        }
    }
    return out
}

private fun buildMeaningQuestion(
    w: Word,
    pool: List<Word>,
    targetLang: String,
    nativeLang: String,
    rnd: Random
): SmartQuestion {
    val term = targetTermFor(w, targetLang)
    val distractors = pool
        .asSequence()
        .filter { it.id != w.id }
        .map { targetTermFor(it, targetLang) }
        .filter { it.isNotBlank() && !it.equals(term, ignoreCase = true) }
        .distinct()
        .toList()
        .shuffled(rnd)
        .take(3)
    val opts = (distractors + term).distinct().shuffled(rnd)
    return SmartQuestion(
        kind = SmartQuestionKind.MEANING_TO_TARGET,
        word = w,
        promptTitle = "Choose the matching ${languageLabel(targetLang)} word",
        promptBody = "${w.emoji}  ${w.glossFor(nativeLang)}",
        audioText = term,
        options = opts,
        correctIndex = opts.indexOf(term),
        expectedAnswer = term
    )
}
