package com.nexo.kotoba

import android.content.Context
import com.nexo.kotoba.Examples.ExLine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.codeshipping.llamakotlin.LlamaConfig
import org.codeshipping.llamakotlin.LlamaModel
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

sealed class AiEngineState {
    data object Unloaded : AiEngineState()
    data class Loading(val modelName: String) : AiEngineState()
    data class Ready(val modelId: String, val modelName: String) : AiEngineState()
    data class Unavailable(val reason: String) : AiEngineState()
}

data class AiExampleResult(
    val lines: List<ExLine>,
    val usageTip: String,
    val fromOnDeviceAi: Boolean
)

data class AiWordInsight(
    val summary: String,
    val nuance: String,
    val collocations: List<String>,
    val examples: List<ExLine>,
    val fromOnDeviceAi: Boolean
)

data class AiClozeItem(
    val word: Word,
    val sentenceWithBlank: String,
    val fullSentence: String,
    val translation: String,
    val hint: String,
    val fromOnDeviceAi: Boolean
)

data class AiChatMessage(
    val role: String, // "user" or "assistant"
    val targetText: String,
    val translation: String = "",
    val coachingNote: String = ""
)

data class AiChatReply(
    val replyTarget: String,
    val replyNative: String,
    val coachingTip: String,
    val suggestions: List<String>,
    val fromOnDeviceAi: Boolean
)

data class AiSentenceCheck(
    val verdict: String,
    val correctedSentence: String,
    val explanation: String,
    val alternative: String,
    val fromOnDeviceAi: Boolean
)

data class AiCustomLesson(
    val title: String,
    val words: List<Word>,
    val dialogues: List<ExLine>,
    val fromOnDeviceAi: Boolean
)

object AiEngine {

    private const val CACHE_VERSION = 2
    private val STOP_SEQUENCES = listOf(
        "<|im_end|>",
        "<|im_start|>",
        "<|endoftext|>",
        "<end_of_turn>",
        "<start_of_turn>",
        "\nUser:",
        "\nLearner:",
        "\nHuman:"
    )

    private val mutex = Mutex()
    private var model: LlamaModel? = null
    private var loadedSpec: AiModelSpec? = null

    @Volatile
    var loadedModelId: String? = null
        private set

    private val _state = MutableStateFlow<AiEngineState>(AiEngineState.Unloaded)
    val state: StateFlow<AiEngineState> = _state.asStateFlow()

    @Volatile
    private var lastError: String? = null

    private var cacheFile: File? = null
    private val exampleCache = LinkedHashMap<String, AiExampleResult>(120, 0.75f, true)
    private val insightCache = LinkedHashMap<String, AiWordInsight>(80, 0.75f, true)

    private val TOPICS = listOf(
        "at a cafe or restaurant",
        "while traveling or commuting",
        "talking with a friend",
        "at work or school",
        "shopping or daily errands",
        "weekend plans or weather"
    )

    fun init(ctx: Context) {
        val appCtx = ctx.applicationContext
        cacheFile = File(appCtx.filesDir, "ai_cache_v2.json")
        loadCacheFromDisk()
        ModelManager.refreshInstalled(appCtx)
    }

    fun isReady(): Boolean = _state.value is AiEngineState.Ready && model?.isLoaded == true

    fun hasAnyDownloadedModel(ctx: Context): Boolean {
        ModelManager.refreshInstalled(ctx)
        return ModelManager.installedIds.value.isNotEmpty()
    }

    suspend fun ensureLoaded(ctx: Context, preferredModelId: String): Boolean {
        val appCtx = ctx.applicationContext
        val spec = ModelManager.firstInstalledSpec(appCtx, preferredModelId) ?: return false
        if (model?.isLoaded == true && loadedModelId == spec.id) return true

        return mutex.withLock {
            if (model?.isLoaded == true && loadedModelId == spec.id) return@withLock true
            if (!ModelManager.isSupportedAbi()) {
                val msg = "Device ABI is not arm64-v8a or x86_64; using curated offline mode."
                lastError = msg
                _state.value = AiEngineState.Unavailable(msg)
                return@withLock false
            }

            try {
                val availMb = ModelManager.availRamMb(appCtx)
                if (availMb < spec.sizeMb + 140L) {
                    val msg = "Low free RAM (${availMb} MB free). Close background apps or switch to a smaller model."
                    lastError = msg
                    _state.value = AiEngineState.Unavailable(msg)
                    return@withLock false
                }

                runCatching { model?.close() }
                model = null
                loadedSpec = null
                loadedModelId = null

                _state.value = AiEngineState.Loading(spec.name)
                val cores = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
                val cfg = LlamaConfig(
                    contextSize = 1024,
                    batchSize = 256,
                    threads = cores,
                    temperature = 0.6f,
                    topP = 0.9f,
                    topK = 40,
                    repeatPenalty = 1.18f,
                    frequencyPenalty = 0.1f,
                    maxTokens = 200,
                    stopSequences = STOP_SEQUENCES,
                    useMmap = true
                )
                val file = ModelManager.fileFor(appCtx, spec)
                val loaded = LlamaModel.load(file.absolutePath, cfg)
                model = loaded
                loadedSpec = spec
                loadedModelId = spec.id
                lastError = null
                _state.value = AiEngineState.Ready(spec.id, spec.name)
                true
            } catch (t: Throwable) {
                val msg = t.message ?: "Could not load ${spec.name}"
                lastError = msg
                model = null
                loadedSpec = null
                loadedModelId = null
                _state.value = AiEngineState.Unavailable(msg)
                false
            }
        }
    }

    suspend fun unload() {
        mutex.withLock {
            runCatching { model?.close() }
            model = null
            loadedSpec = null
            loadedModelId = null
            _state.value = AiEngineState.Unloaded
        }
    }

    private fun buildFormattedPrompt(
        spec: AiModelSpec,
        systemPrompt: String,
        turns: List<Pair<String, String>> // ("user"|"assistant", content)
    ): String {
        return when (spec.chatFormat) {
            ChatFormat.CHATML -> buildString {
                if (systemPrompt.isNotBlank()) {
                    append("<|im_start|>system\n")
                    append(systemPrompt.trim())
                    append("<|im_end|>\n")
                }
                for ((role, content) in turns) {
                    append("<|im_start|>")
                    append(role)
                    append("\n")
                    append(content.trim())
                    append("<|im_end|>\n")
                }
                append("<|im_start|>assistant\n")
            }

            ChatFormat.GEMMA -> buildString {
                append("<bos>")
                turns.forEachIndexed { idx, (role, content) ->
                    val gemmaRole = if (role == "assistant") "model" else "user"
                    append("<start_of_turn>")
                    append(gemmaRole)
                    append("\n")
                    if (idx == 0 && gemmaRole == "user" && systemPrompt.isNotBlank()) {
                        append(systemPrompt.trim())
                        append("\n\n")
                    }
                    append(content.trim())
                    append("<end_of_turn>\n")
                }
                append("<start_of_turn>model\n")
            }
        }
    }

    private suspend fun generateChat(
        ctx: Context,
        preferredModelId: String,
        systemPrompt: String,
        turns: List<Pair<String, String>>,
        maxTokens: Int = 180,
        temperature: Float = 0.6f
    ): String? = withContext(Dispatchers.Default) {
        if (!ensureLoaded(ctx, preferredModelId)) return@withContext null
        mutex.withLock {
            val m = model ?: return@withLock null
            val spec = loadedSpec ?: return@withLock null
            try {
                val prompt = buildFormattedPrompt(spec, systemPrompt, turns)
                val override = m.config.copy(
                    maxTokens = maxTokens,
                    temperature = temperature,
                    repeatPenalty = 1.18f,
                    frequencyPenalty = 0.1f,
                    stopSequences = STOP_SEQUENCES
                )
                val out = m.generate(prompt, override)
                cleanModelText(out)
            } catch (t: Throwable) {
                lastError = t.message
                null
            }
        }
    }

    fun chatTutorStream(
        ctx: Context,
        scenario: String,
        level: String,
        history: List<AiChatMessage>,
        userMessage: String,
        targetLang: String,
        preferredModelId: String
    ): Flow<String> = flow {
        if (!ensureLoaded(ctx, preferredModelId)) {
            emit("")
            return@flow
        }
        val targetName = languageLabel(targetLang)
        val systemPrompt = "You are a warm, natural $targetName conversation partner in a '$scenario' roleplay (learner level: $level). " +
            "Respond directly to the learner in $targetName using 1 or 2 natural sentences. " +
            "Never repeat or echo the learner's sentence. Ask one friendly follow-up question when natural."

        val turns = mutableListOf<Pair<String, String>>()
        history.takeLast(6).forEach { msg ->
            if (msg.role == "user" || msg.role == "assistant") {
                turns.add(msg.role to msg.targetText)
            }
        }
        if (turns.lastOrNull()?.second != userMessage || turns.lastOrNull()?.first != "user") {
            turns.add("user" to userMessage)
        }

        mutex.withLock {
            val m = model ?: return@withLock
            val spec = loadedSpec ?: return@withLock
            val prompt = buildFormattedPrompt(spec, systemPrompt, turns)
            val override = m.config.copy(
                maxTokens = 110,
                temperature = 0.65f,
                repeatPenalty = 1.22f,
                frequencyPenalty = 0.15f,
                stopSequences = STOP_SEQUENCES
            )
            m.generateStream(prompt, override).collect { token ->
                val cleaned = token
                    .replace("<|im_end|>", "")
                    .replace("<|im_start|>", "")
                    .replace("<end_of_turn>", "")
                    .replace("<start_of_turn>", "")
                if (cleaned.isNotEmpty()) emit(cleaned)
            }
        }
    }.flowOn(Dispatchers.Default)

    suspend fun translateText(
        ctx: Context,
        text: String,
        fromLang: String,
        toLang: String,
        preferredModelId: String
    ): String {
        if (text.isBlank() || fromLang == toLang) return ""
        val clean = text.trim()
        if (fromLang == "en" && toLang != "en") {
            Gloss.lookupTarget(clean)?.let { if (it.isNotBlank()) return it }
        }
        if (toLang != "en" && fromLang != "en") {
            // Try direct gloss if text is English-keyed
            Gloss.lookup(clean)?.let { if (it.isNotBlank()) return it }
        }
        val fromName = languageLabel(fromLang)
        val toName = languageLabel(toLang)
        val raw = generateChat(
            ctx = ctx,
            preferredModelId = preferredModelId,
            systemPrompt = "You are a precise $fromName to $toName translator. Output ONLY the translated sentence, nothing else.",
            turns = listOf("user" to "Translate to $toName:\n$clean"),
            maxTokens = 96,
            temperature = 0.25f
        )
        return raw?.lines()?.firstOrNull { it.isNotBlank() }?.trim()?.trim('"') ?: ""
    }

    suspend fun runSanityCheck(ctx: Context, preferredModelId: String): String {
        val t0 = System.currentTimeMillis()
        val reply = generateChat(
            ctx = ctx,
            preferredModelId = preferredModelId,
            systemPrompt = "You are a concise, helpful language tutor.",
            turns = listOf("user" to "Say hello and give one short example sentence in Spanish with its English meaning."),
            maxTokens = 70,
            temperature = 0.5f
        )
        val dt = System.currentTimeMillis() - t0
        return if (!reply.isNullOrBlank()) {
            "Model responded in ${dt}ms:\n$reply"
        } else {
            lastError ?: "No model downloaded yet or device unsupported."
        }
    }

    suspend fun generateWordExamples(
        ctx: Context,
        word: Word,
        targetLang: String,
        nativeLang: String,
        preferredModelId: String,
        bypassCache: Boolean = false
    ): AiExampleResult = withContext(Dispatchers.Default) {
        try {
            val term = targetTermFor(word, targetLang)
            val meaning = word.glossFor(nativeLang).ifBlank { word.en }
            val key = "$targetLang|$nativeLang|${word.id}|$term"
            if (!bypassCache) {
                synchronized(exampleCache) {
                    exampleCache[key]?.let { return@withContext it }
                }
            }

            val targetName = languageLabel(targetLang)
            val nativeName = languageLabel(nativeLang)
            val topic = TOPICS.random()

            // Focused single-language sentence generation (much cleaner on 0.2B-0.5B models)
            val rawSentences = generateChat(
                ctx = ctx,
                preferredModelId = preferredModelId,
                systemPrompt = "You write natural, idiomatic $targetName example sentences for language learners. Always write ONLY in $targetName, numbered 1 to 3.",
                turns = listOf(
                    "user" to buildString {
                        append("Write 3 different, natural everyday sentences in $targetName that actually use the word \"$term\"")
                        if (meaning.isNotBlank() && targetLang != nativeLang) {
                            append(" (which means \"$meaning\")")
                        }
                        append(", set $topic.\n")
                        append("Keep each sentence short (5-12 words) and natural.\n")
                        append("Output ONLY 3 numbered lines in $targetName:")
                    }
                ),
                maxTokens = 160,
                temperature = 0.65f
            )

            if (!rawSentences.isNullOrBlank()) {
                val targetLines = rawSentences.lines()
                    .map { it.trim().replace(Regex("^\\d+[.)]\\s*"), "").replace(Regex("^[-•*]\\s*"), "").trim().trim('"') }
                    .filter { line ->
                        line.length >= 4 &&
                            !line.equals(term, ignoreCase = true) &&
                            !line.startsWith("Here are", ignoreCase = true) &&
                            !line.startsWith("Sure", ignoreCase = true) &&
                            !line.contains("numbered", ignoreCase = true)
                    }
                    .distinct()
                    .take(3)

                if (targetLines.isNotEmpty()) {
                    val out = ArrayList<ExLine>(targetLines.size)
                    for (sent in targetLines) {
                        val gloss = if (targetLang == nativeLang) {
                            ""
                        } else {
                            translateText(ctx, sent, targetLang, nativeLang, preferredModelId)
                        }
                        out.add(ExLine(sent, "", gloss))
                    }
                    val res = AiExampleResult(out, "", fromOnDeviceAi = true)
                    synchronized(exampleCache) { exampleCache[key] = res }
                    saveCacheToDisk()
                    return@withContext res
                }
            }
        } catch (t: Throwable) {
            lastError = t.message
        }

        val fallback = LinguisticEngine.realExamplesForWord(word, targetLang, nativeLang, randomize = bypassCache)
        val tip = LinguisticEngine.usageTipFor(word, targetLang)
        AiExampleResult(fallback, tip, fromOnDeviceAi = false)
    }

    suspend fun explainWordOrSentence(
        ctx: Context,
        query: String,
        glossHint: String,
        targetLang: String,
        nativeLang: String,
        preferredModelId: String,
        bypassCache: Boolean = false
    ): AiWordInsight = withContext(Dispatchers.Default) {
        val cleanQ = query.trim()
        try {
            val key = "ins|$targetLang|$nativeLang|$cleanQ"
            if (!bypassCache) {
                synchronized(insightCache) { insightCache[key]?.let { return@withContext it } }
            }

            val targetName = languageLabel(targetLang)
            val nativeName = languageLabel(nativeLang)

            val raw = generateChat(
                ctx = ctx,
                preferredModelId = preferredModelId,
                systemPrompt = "You are a clear bilingual $targetName-$nativeName language dictionary.",
                turns = listOf(
                    "user" to buildString {
                        append("Explain the $targetName word/phrase \"$cleanQ\"")
                        if (glossHint.isNotBlank()) append(" ($glossHint)")
                        append(" in $nativeName.\n")
                        append("Reply in 2 lines:\n")
                        append("MEANING: <1 clear sentence in $nativeName>\n")
                        append("TIP: <when/how native speakers use it in $nativeName>")
                    }
                ),
                maxTokens = 140,
                temperature = 0.45f
            )

            val exRaw = generateChat(
                ctx = ctx,
                preferredModelId = preferredModelId,
                systemPrompt = "You write natural $targetName sentences.",
                turns = listOf(
                    "user" to "Write 2 short natural $targetName sentences using \"$cleanQ\". Output ONLY 2 numbered lines."
                ),
                maxTokens = 110,
                temperature = 0.6f
            )

            val examples = mutableListOf<ExLine>()
            exRaw?.lines()?.forEach { l ->
                val s = l.trim().replace(Regex("^\\d+[.)]\\s*"), "").trim().trim('"')
                if (s.length >= 4 && !s.startsWith("Here", true) && !s.equals(cleanQ, true)) {
                    val tr = if (targetLang == nativeLang) "" else translateText(ctx, s, targetLang, nativeLang, preferredModelId)
                    examples.add(ExLine(s, "", tr))
                }
            }

            if (!raw.isNullOrBlank() || examples.isNotEmpty()) {
                val summary = raw?.let { extractLabel(it, "MEANING") }.orEmpty().ifBlank { glossHint }
                val nuance = raw?.let { extractLabel(it, "TIP") }.orEmpty()
                val insight = AiWordInsight(
                    summary = summary,
                    nuance = nuance,
                    collocations = LinguisticEngine.relatedDictionaryTerms(cleanQ, targetLang, limit = 4),
                    examples = examples.take(3),
                    fromOnDeviceAi = true
                )
                synchronized(insightCache) { insightCache[key] = insight }
                return@withContext insight
            }
        } catch (t: Throwable) {
            lastError = t.message
        }

        LinguisticEngine.buildOfflineInsight(cleanQ, glossHint, targetLang, nativeLang)
    }

    suspend fun generateAiCloze(
        ctx: Context,
        word: Word,
        targetLang: String,
        nativeLang: String,
        preferredModelId: String
    ): AiClozeItem? = withContext(Dispatchers.Default) {
        try {
            val term = targetTermFor(word, targetLang)
            val targetName = languageLabel(targetLang)

            val raw = generateChat(
                ctx = ctx,
                preferredModelId = preferredModelId,
                systemPrompt = "You write one short natural $targetName sentence.",
                turns = listOf(
                    "user" to "Write 1 short natural $targetName sentence that contains the exact word \"$term\". Output ONLY that 1 sentence."
                ),
                maxTokens = 70,
                temperature = 0.6f
            )

            val sentence = raw?.lines()?.firstOrNull { it.isNotBlank() }?.trim()?.trim('"') ?: ""
            if (sentence.length > term.length + 3 && sentence.contains(term, ignoreCase = true)) {
                val blanked = LinguisticEngine.blankTerm(sentence, term, targetLang)
                if (blanked != null && blanked.contains("_____")) {
                    val trans = if (targetLang == nativeLang) "" else translateText(ctx, sentence, targetLang, nativeLang, preferredModelId)
                    return@withContext AiClozeItem(
                        word = word,
                        sentenceWithBlank = blanked,
                        fullSentence = sentence,
                        translation = trans.ifBlank { word.glossFor(nativeLang) },
                        hint = word.glossFor(nativeLang),
                        fromOnDeviceAi = true
                    )
                }
            }
        } catch (t: Throwable) {
            lastError = t.message
        }

        LinguisticEngine.buildClozeItem(word, targetLang, nativeLang)
    }

    suspend fun generateCustomLesson(
        ctx: Context,
        topic: String,
        targetLang: String,
        nativeLang: String,
        preferredModelId: String
    ): AiCustomLesson = withContext(Dispatchers.Default) {
        val cleanTopic = topic.trim().ifBlank { "Daily Cafe Conversation" }
        try {
            val targetName = languageLabel(targetLang)
            val nativeName = languageLabel(nativeLang)

            val raw = generateChat(
                ctx = ctx,
                preferredModelId = preferredModelId,
                systemPrompt = "You create practical $targetName vocabulary lists for $nativeName speakers.",
                turns = listOf(
                    "user" to buildString {
                        append("Give 6 useful $targetName words or short phrases for the topic \"$cleanTopic\", with their $nativeName meaning.\n")
                        append("Format each line strictly as:\n")
                        append("1. <$targetName phrase> | <$nativeName meaning>")
                    }
                ),
                maxTokens = 220,
                temperature = 0.55f
            )

            if (!raw.isNullOrBlank()) {
                val words = mutableListOf<Word>()
                raw.lines().forEachIndexed { idx, line ->
                    val cleaned = line.trim().replace(Regex("^\\d+[.)]\\s*"), "").replace(Regex("^[-•*]\\s*"), "")
                    val parts = cleaned.split("|").map { it.trim().trim('"') }
                    if (parts.size >= 2 && parts[0].isNotBlank() && parts[1].isNotBlank() && !parts[0].contains("<")) {
                        val targetTxt = parts[0]
                        val meaning = parts[1]
                        words.add(
                            Word(
                                id = "ai-${cleanTopic.hashCode()}-$idx",
                                emoji = "✨",
                                kana = if (targetLang == "en") "" else targetTxt,
                                romaji = "",
                                kanji = "",
                                en = if (targetLang == "en") targetTxt else meaning,
                                ipa = "",
                                hi = if (nativeLang == "hi") meaning else "",
                                lang = targetLang
                            )
                        )
                    }
                }
                if (words.size >= 3) {
                    val sentRaw = generateChat(
                        ctx = ctx,
                        preferredModelId = preferredModelId,
                        systemPrompt = "You write natural $targetName dialogues.",
                        turns = listOf("user" to "Write 3 short everyday $targetName sentences for \"$cleanTopic\". Output ONLY 3 numbered lines."),
                        maxTokens = 140,
                        temperature = 0.6f
                    )
                    val dialogues = mutableListOf<ExLine>()
                    sentRaw?.lines()?.forEach { line ->
                        val s = line.trim().replace(Regex("^\\d+[.)]\\s*"), "").trim().trim('"')
                        if (s.length >= 4 && !s.startsWith("Here", true)) {
                            val tr = if (targetLang == nativeLang) "" else translateText(ctx, s, targetLang, nativeLang, preferredModelId)
                            dialogues.add(ExLine(s, "", tr))
                        }
                    }
                    return@withContext AiCustomLesson(
                        title = cleanTopic.replaceFirstChar { it.uppercase() },
                        words = words.take(6),
                        dialogues = dialogues.take(3),
                        fromOnDeviceAi = true
                    )
                }
            }
        } catch (t: Throwable) {
            lastError = t.message
        }

        LinguisticEngine.buildOfflineCustomLesson(cleanTopic, targetLang, nativeLang)
    }

    suspend fun chatTutorTurn(
        ctx: Context,
        scenario: String,
        level: String,
        history: List<AiChatMessage>,
        userMessage: String,
        targetLang: String,
        nativeLang: String,
        preferredModelId: String
    ): AiChatReply = withContext(Dispatchers.Default) {
        try {
            val targetName = languageLabel(targetLang)
            val systemPrompt = "You are a friendly $targetName conversation partner in a '$scenario' roleplay (level: $level). " +
                "Reply naturally in $targetName in 1-2 short sentences that respond directly to the user. Never repeat the user's words back."

            val turns = mutableListOf<Pair<String, String>>()
            history.takeLast(6).forEach { msg ->
                if (msg.role == "user" || msg.role == "assistant") {
                    turns.add(msg.role to msg.targetText)
                }
            }
            if (turns.lastOrNull()?.second != userMessage || turns.lastOrNull()?.first != "user") {
                turns.add("user" to userMessage)
            }

            val raw = generateChat(
                ctx = ctx,
                preferredModelId = preferredModelId,
                systemPrompt = systemPrompt,
                turns = turns,
                maxTokens = 110,
                temperature = 0.65f
            )

            if (!raw.isNullOrBlank() && !isEcho(raw, userMessage)) {
                val trans = if (targetLang == nativeLang) "" else translateText(ctx, raw, targetLang, nativeLang, preferredModelId)
                return@withContext AiChatReply(
                    replyTarget = raw,
                    replyNative = trans,
                    coachingTip = "",
                    suggestions = emptyList(),
                    fromOnDeviceAi = true
                )
            }
        } catch (t: Throwable) {
            lastError = t.message
        }

        LinguisticEngine.buildOfflineChatReply(scenario, userMessage, targetLang, nativeLang)
    }

    suspend fun checkUserSentence(
        ctx: Context,
        sentence: String,
        focusWord: String,
        targetLang: String,
        nativeLang: String,
        preferredModelId: String
    ): AiSentenceCheck = withContext(Dispatchers.Default) {
        try {
            val targetName = languageLabel(targetLang)
            val nativeName = languageLabel(nativeLang)

            val raw = generateChat(
                ctx = ctx,
                preferredModelId = preferredModelId,
                systemPrompt = "You are a supportive $targetName grammar tutor explaining mistakes in $nativeName.",
                turns = listOf(
                    "user" to buildString {
                        append("Check this $targetName sentence")
                        if (focusWord.isNotBlank()) append(" (target word: \"$focusWord\")")
                        append(": \"$sentence\"\n")
                        append("Format:\n")
                        append("VERDICT: <Natural OR Understandable OR Needs fix>\n")
                        append("CORRECTED: <corrected $targetName sentence>\n")
                        append("WHY: <1-2 clear sentences in $nativeName>")
                    }
                ),
                maxTokens = 160,
                temperature = 0.35f
            )

            if (!raw.isNullOrBlank()) {
                val verdict = extractLabel(raw, "VERDICT").ifBlank { "Checked" }
                val corrected = extractLabel(raw, "CORRECTED").ifBlank { sentence }
                val why = extractLabel(raw, "WHY")
                if (why.isNotBlank() || corrected != sentence) {
                    return@withContext AiSentenceCheck(verdict, corrected, why, "", fromOnDeviceAi = true)
                }
            }
        } catch (t: Throwable) {
            lastError = t.message
        }

        LinguisticEngine.offlineSentenceCheck(sentence, focusWord, targetLang, nativeLang)
    }

    suspend fun explainQuizAnswer(
        ctx: Context,
        prompt: String,
        correctAnswer: String,
        userAnswer: String,
        targetLang: String,
        nativeLang: String,
        preferredModelId: String
    ): String = withContext(Dispatchers.Default) {
        try {
            val targetName = languageLabel(targetLang)
            val nativeName = languageLabel(nativeLang)
            val raw = generateChat(
                ctx = ctx,
                preferredModelId = preferredModelId,
                systemPrompt = "You are a concise $targetName tutor explaining answers in $nativeName.",
                turns = listOf(
                    "user" to "Question: $prompt\nCorrect answer: $correctAnswer\nUser picked: $userAnswer\nExplain briefly in 1-2 sentences in $nativeName why \"$correctAnswer\" is correct."
                ),
                maxTokens = 110,
                temperature = 0.4f
            )
            if (!raw.isNullOrBlank()) return@withContext raw
        } catch (t: Throwable) {
            lastError = t.message
        }
        "The correct answer is \"$correctAnswer\"."
    }

    private fun isEcho(reply: String, userMsg: String): Boolean {
        val r = reply.trim().lowercase().replace(Regex("[^\\p{L}\\p{N}]"), "")
        val u = userMsg.trim().lowercase().replace(Regex("[^\\p{L}\\p{N}]"), "")
        if (r.isEmpty() || u.isEmpty()) return false
        return r == u || (u.length >= 6 && r.startsWith(u) && r.length <= u.length + 4)
    }

    private fun extractLabel(raw: String, label: String): String {
        val regex = Regex("(?im)^\\s*$label\\s*:\\s*(.+)$")
        return regex.find(raw)?.groupValues?.getOrNull(1)?.trim() ?: ""
    }

    private fun cleanModelText(text: String): String {
        var out = text
        for (stop in STOP_SEQUENCES) {
            val idx = out.indexOf(stop)
            if (idx >= 0) out = out.substring(0, idx)
        }
        return out
            .replace("<bos>", "")
            .replace("<eos>", "")
            .replace("**", "")
            .trim()
    }

    private fun loadCacheFromDisk() {
        val f = cacheFile ?: return
        if (!f.exists()) return
        try {
            val root = JSONObject(f.readText())
            if (root.optInt("v", 0) != CACHE_VERSION) return
            val exObj = root.optJSONObject("examples") ?: return
            val keys = exObj.keys()
            while (keys.hasNext()) {
                val k = keys.next()
                val item = exObj.getJSONObject(k)
                val arr = item.optJSONArray("lines") ?: JSONArray()
                val list = mutableListOf<ExLine>()
                for (i in 0 until arr.length()) {
                    val o = arr.getJSONObject(i)
                    list.add(ExLine(o.optString("t"), o.optString("s"), o.optString("g")))
                }
                exampleCache[k] = AiExampleResult(
                    lines = list,
                    usageTip = item.optString("tip"),
                    fromOnDeviceAi = item.optBoolean("ai", true)
                )
            }
        } catch (_: Exception) {
        }
    }

    private fun saveCacheToDisk() {
        val f = cacheFile ?: return
        try {
            val exObj = JSONObject()
            val snapshot = synchronized(exampleCache) { exampleCache.entries.toList().takeLast(100) }
            for ((k, v) in snapshot) {
                val arr = JSONArray()
                v.lines.forEach { l ->
                    arr.put(JSONObject().put("t", l.text).put("s", l.sub).put("g", l.gloss))
                }
                exObj.put(k, JSONObject().put("lines", arr).put("tip", v.usageTip).put("ai", v.fromOnDeviceAi))
            }
            f.writeText(JSONObject().put("v", CACHE_VERSION).put("examples", exObj).toString())
        } catch (_: Exception) {
        }
    }

    fun clearCache() {
        synchronized(exampleCache) { exampleCache.clear() }
        synchronized(insightCache) { insightCache.clear() }
        cacheFile?.delete()
    }

    fun cacheSizeCount(): Int = synchronized(exampleCache) { exampleCache.size } + synchronized(insightCache) { insightCache.size }

    fun lastErrorMessage(): String? = lastError
}
