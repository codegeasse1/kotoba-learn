package com.nexo.kotoba

import android.content.Context
import com.nexo.kotoba.Examples.ExLine
import dev.ffmpegkit.llama.Llama
import dev.ffmpegkit.llama.LlamaConfig
import dev.ffmpegkit.llama.LlamaModel
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import kotlin.math.min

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
    val verdict: String, // "Natural" | "Understandable" | "Needs tweak"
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

    private val mutex = Mutex()
    private var model: LlamaModel? = null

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
        "shopping or weekend plans",
        "weather, health, or daily routine"
    )

    fun init(ctx: Context) {
        val appCtx = ctx.applicationContext
        cacheFile = File(appCtx.filesDir, "ai_cache.json")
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
            if (!ModelManager.isArm64Supported()) {
                val msg = "Device CPU ABI does not include arm64-v8a; using smart offline linguistic mode."
                lastError = msg
                _state.value = AiEngineState.Unavailable(msg)
                return@withLock false
            }

            try {
                val availMb = ModelManager.availRamMb(appCtx)
                if (availMb < spec.sizeMb + 160L) {
                    val msg = "Low free RAM (${availMb} MB free). Close other apps or pick SmolLM2 135M (138 MB)."
                    lastError = msg
                    _state.value = AiEngineState.Unavailable(msg)
                    return@withLock false
                }
                model?.let {
                    runCatching { Llama.releaseModel(it) }
                    model = null
                    loadedModelId = null
                }
                _state.value = AiEngineState.Loading(spec.name)
                val cores = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
                val cfg = LlamaConfig(
                    contextSize = 768,
                    threads = cores,
                    gpuLayers = 0,
                    temperature = 0.65f,
                    topP = 0.9f,
                    topK = 40
                )
                val file = ModelManager.fileFor(appCtx, spec)
                val loaded = Llama.loadModel(file.absolutePath, cfg)
                model = loaded
                loadedModelId = spec.id
                lastError = null
                _state.value = AiEngineState.Ready(spec.id, spec.name)
                true
            } catch (t: Throwable) {
                val msg = t.message ?: "Could not load ${spec.name}"
                lastError = msg
                model = null
                loadedModelId = null
                _state.value = AiEngineState.Unavailable(msg)
                false
            }
        }
    }

    suspend fun unload() {
        mutex.withLock {
            model?.let { runCatching { Llama.releaseModel(it) } }
            model = null
            loadedModelId = null
            _state.value = AiEngineState.Unloaded
        }
    }

    private suspend fun completeRaw(
        ctx: Context,
        preferredModelId: String,
        systemPrompt: String,
        userPrompt: String,
        maxTokens: Int = 220
    ): String? = withContext(Dispatchers.Default) {
        if (!ensureLoaded(ctx, preferredModelId)) return@withContext null
        mutex.withLock {
            val m = model ?: return@withLock null
            try {
                val res = Llama.complete(
                    model = m,
                    prompt = userPrompt,
                    systemPrompt = systemPrompt,
                    maxTokens = maxTokens
                )
                cleanModelText(res.text)
            } catch (t: Throwable) {
                lastError = t.message
                null
            }
        }
    }

    suspend fun runSanityCheck(ctx: Context, preferredModelId: String): String {
        val t0 = System.currentTimeMillis()
        val reply = completeRaw(
            ctx = ctx,
            preferredModelId = preferredModelId,
            systemPrompt = "You are a concise language tutor.",
            userPrompt = "Reply with one short friendly Japanese greeting and its English meaning.",
            maxTokens = 64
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
            val term = if (targetLang == "ja") word.kana.ifEmpty { word.en } else word.kana.ifEmpty { word.en }
            val key = "${targetLang}|${nativeLang}|${word.id}|$term"
            if (!bypassCache) {
                synchronized(exampleCache) {
                    exampleCache[key]?.let { return@withContext it }
                }
            }

            val targetName = languageLabel(targetLang)
            val nativeName = languageLabel(nativeLang)
            val topic = TOPICS.random()

            val raw = completeRaw(
                ctx = ctx,
                preferredModelId = preferredModelId,
                systemPrompt = "You are a practical $targetName teacher. Always follow the exact output format with no extra chatter.",
                userPrompt = buildString {
                    append("Create 4 natural, varied everyday sentences in $targetName using \"$term\" (meaning: \"${word.en}\") set $topic.\n")
                    if (targetLang != nativeLang) {
                        append("After each $targetName sentence, put ' | ' and its natural $nativeName translation.\n")
                    }
                    append("On a final line starting with 'TIP: ', give one short 1-sentence usage tip in $nativeName.\n")
                    append("Format:\n1. <sentence> | <translation>\n2. <sentence> | <translation>\n3. <sentence> | <translation>\n4. <sentence> | <translation>\nTIP: <short tip>")
                },
                maxTokens = 240
            )

            if (!raw.isNullOrBlank()) {
                val parsed = parseExampleLines(raw, targetLang, nativeLang)
                if (parsed.first.size >= 2) {
                    val res = AiExampleResult(parsed.first, parsed.second, fromOnDeviceAi = true)
                    synchronized(exampleCache) { exampleCache[key] = res }
                    saveCacheToDisk()
                    return@withContext res
                }
            }
        } catch (t: Throwable) {
            lastError = t.message
        }

        val fallback = LinguisticEngine.richExamplesForWord(word, targetLang, nativeLang, randomize = bypassCache)
        val tip = LinguisticEngine.usageTipFor(word, targetLang, nativeLang)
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

            val raw = completeRaw(
                ctx = ctx,
                preferredModelId = preferredModelId,
                systemPrompt = "You are an expert bilingual $targetName-$nativeName dictionary and tutor. Be concise and accurate.",
                userPrompt = buildString {
                    append("Explain \"$cleanQ\" ($targetName")
                    if (glossHint.isNotBlank()) append(", gloss: $glossHint")
                    append(") for a $nativeName speaker.\n")
                    append("Use these exact labels:\n")
                    append("MEANING: <1 clear sentence in $nativeName>\n")
                    append("NUANCE: <formality, register, or common mistake in 1 sentence>\n")
                    append("COLLOCATIONS: <3 short natural phrases with this word, comma-separated>\n")
                    append("EX1: <natural $targetName sentence> | <$nativeName translation>\n")
                    append("EX2: <natural $targetName sentence> | <$nativeName translation>\n")
                    append("EX3: <natural $targetName sentence> | <$nativeName translation>")
                },
                maxTokens = 280
            )

            if (!raw.isNullOrBlank()) {
                val insight = parseInsight(raw, targetLang, nativeLang)
                if (insight.examples.isNotEmpty() || insight.summary.isNotBlank()) {
                    synchronized(insightCache) { insightCache[key] = insight }
                    return@withContext insight
                }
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
    ): AiClozeItem = withContext(Dispatchers.Default) {
        try {
            val term = if (targetLang == "ja") word.kana.ifEmpty { word.en } else word.kana.ifEmpty { word.en }
            val targetName = languageLabel(targetLang)
            val nativeName = languageLabel(nativeLang)

            val raw = completeRaw(
                ctx = ctx,
                preferredModelId = preferredModelId,
                systemPrompt = "You generate fill-in-the-blank language quiz items. Follow the exact format.",
                userPrompt = buildString {
                    append("Write 1 short, natural $targetName sentence that uses the word \"$term\" (meaning: ${word.en}).\n")
                    append("Replace \"$term\" with _____ in the BLANK line.\n")
                    append("Format:\n")
                    append("FULL: <complete $targetName sentence>\n")
                    append("BLANK: <same sentence with _____ instead of $term>\n")
                    append("TRANS: <$nativeName translation>\n")
                    append("HINT: <short 4-word clue in $nativeName>")
                },
                maxTokens = 140
            )

            if (!raw.isNullOrBlank()) {
                val full = extractLabel(raw, "FULL")
                var blank = extractLabel(raw, "BLANK")
                val trans = extractLabel(raw, "TRANS")
                val hint = extractLabel(raw, "HINT")
                if (full.isNotBlank() && full.contains(term, ignoreCase = true)) {
                    if (!blank.contains("_____")) {
                        blank = full.replace(term, "_____", ignoreCase = true)
                    }
                    if (blank.contains("_____")) {
                        return@withContext AiClozeItem(
                            word = word,
                            sentenceWithBlank = blank,
                            fullSentence = full,
                            translation = trans.ifBlank { word.glossFor(nativeLang) },
                            hint = hint.ifBlank { word.glossFor(nativeLang) },
                            fromOnDeviceAi = true
                        )
                    }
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

            val raw = completeRaw(
                ctx = ctx,
                preferredModelId = preferredModelId,
                systemPrompt = "You design compact, practical $targetName lessons for $nativeName speakers.",
                userPrompt = buildString {
                    append("Create a mini lesson on \"$cleanTopic\" for learning $targetName.\n")
                    append("Output 6 essential words/phrases and 3 useful sentences.\n")
                    append("Format EXACTLY:\n")
                    append("W1: <word in $targetName> | <pronunciation/romaji or -> | <meaning in $nativeName>\n")
                    append("W2: ...\nW3: ...\nW4: ...\nW5: ...\nW6: ...\n")
                    append("S1: <sentence in $targetName> | <translation in $nativeName>\n")
                    append("S2: <sentence in $targetName> | <translation in $nativeName>\n")
                    append("S3: <sentence in $targetName> | <translation in $nativeName>")
                },
                maxTokens = 320
            )

            if (!raw.isNullOrBlank()) {
                val words = mutableListOf<Word>()
                val sentences = mutableListOf<ExLine>()
                raw.lines().forEachIndexed { idx, line ->
                    val l = line.trim()
                    if (Regex("^W\\d+:").containsMatchIn(l)) {
                        val body = l.substringAfter(':').trim()
                        val parts = body.split("|").map { it.trim() }
                        if (parts.size >= 2) {
                            val targetTxt = parts[0]
                            val pron = if (parts.size >= 3 && parts[1] != "-") parts[1] else ""
                            val meaning = parts.last()
                            if (targetTxt.isNotBlank() && meaning.isNotBlank()) {
                                words.add(
                                    Word(
                                        id = "ai-${cleanTopic.hashCode()}-$idx",
                                        emoji = "✨",
                                        kana = if (targetLang == "en") "" else targetTxt,
                                        romaji = if (targetLang == "ja") pron else "",
                                        kanji = "",
                                        en = if (targetLang == "en") targetTxt else meaning,
                                        ipa = if (targetLang == "en") pron else "",
                                        hi = if (nativeLang == "hi") meaning else "",
                                        lang = targetLang
                                    )
                                )
                            }
                        }
                    } else if (Regex("^S\\d+:").containsMatchIn(l)) {
                        val body = l.substringAfter(':').trim()
                        val parts = body.split("|").map { it.trim() }
                        if (parts.isNotEmpty() && parts[0].isNotBlank()) {
                            sentences.add(ExLine(parts[0], "", parts.getOrElse(1) { "" }))
                        }
                    }
                }
                if (words.size >= 3) {
                    return@withContext AiCustomLesson(
                        title = cleanTopic.replaceFirstChar { it.uppercase() },
                        words = words,
                        dialogues = sentences,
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
            val nativeName = languageLabel(nativeLang)
            val recentHistory = history.takeLast(4).joinToString("\n") { msg ->
                if (msg.role == "user") "Learner: ${msg.targetText}" else "Tutor: ${msg.targetText}"
            }

            val raw = completeRaw(
                ctx = ctx,
                preferredModelId = preferredModelId,
                systemPrompt = "You are a friendly $targetName conversation tutor. Scenario: $scenario. Learner level: $level. Keep replies short (1-2 sentences) in $targetName.",
                userPrompt = buildString {
                    if (recentHistory.isNotBlank()) {
                        append("Conversation so far:\n$recentHistory\n")
                    }
                    append("Learner says: \"$userMessage\"\n")
                    append("Reply naturally in $targetName to continue the conversation. ")
                    append("Also provide a $nativeName translation, a brief 1-line grammar/wording tip if helpful (or 'Great phrasing!'), and 2 short reply ideas in $targetName.\n")
                    append("Format:\n")
                    append("REPLY: <1-2 sentences in $targetName>\n")
                    append("TRANS: <$nativeName translation>\n")
                    append("TIP: <brief encouragement or correction in $nativeName>\n")
                    append("NEXT1: <short reply option in $targetName>\n")
                    append("NEXT2: <short reply option in $targetName>")
                },
                maxTokens = 230
            )

            if (!raw.isNullOrBlank()) {
                val reply = extractLabel(raw, "REPLY")
                val trans = extractLabel(raw, "TRANS")
                val tip = extractLabel(raw, "TIP")
                val n1 = extractLabel(raw, "NEXT1")
                val n2 = extractLabel(raw, "NEXT2")
                if (reply.isNotBlank()) {
                    return@withContext AiChatReply(
                        replyTarget = reply,
                        replyNative = trans,
                        coachingTip = tip,
                        suggestions = listOfNotNull(n1.ifBlank { null }, n2.ifBlank { null }),
                        fromOnDeviceAi = true
                    )
                }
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

            val raw = completeRaw(
                ctx = ctx,
                preferredModelId = preferredModelId,
                systemPrompt = "You are a supportive $targetName writing coach for a $nativeName speaker.",
                userPrompt = buildString {
                    append("Check this $targetName sentence")
                    if (focusWord.isNotBlank()) append(" (target word: \"$focusWord\")")
                    append(": \"$sentence\"\n")
                    append("Format:\n")
                    append("VERDICT: <Natural OR Understandable OR Needs tweak>\n")
                    append("CORRECTED: <natural $targetName sentence>\n")
                    append("WHY: <1-2 clear sentences in $nativeName>\n")
                    append("ALT: <another natural way to say it in $targetName>")
                },
                maxTokens = 200
            )

            if (!raw.isNullOrBlank()) {
                val verdict = extractLabel(raw, "VERDICT").ifBlank { "Checked" }
                val corrected = extractLabel(raw, "CORRECTED").ifBlank { sentence }
                val why = extractLabel(raw, "WHY")
                val alt = extractLabel(raw, "ALT")
                if (why.isNotBlank() || corrected.isNotBlank()) {
                    return@withContext AiSentenceCheck(verdict, corrected, why, alt, fromOnDeviceAi = true)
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
            val raw = completeRaw(
                ctx = ctx,
                preferredModelId = preferredModelId,
                systemPrompt = "You are a concise $targetName tutor explaining quiz answers in $nativeName.",
                userPrompt = "Question: $prompt\nCorrect answer: $correctAnswer\nUser picked: $userAnswer\nExplain in 2 short sentences in $nativeName why \"$correctAnswer\" is right.",
                maxTokens = 120
            )
            if (!raw.isNullOrBlank()) return@withContext raw
        } catch (t: Throwable) {
            lastError = t.message
        }
        "The correct form is \"$correctAnswer\". Practice reading it aloud in context to lock in the pattern."
    }

    private fun parseExampleLines(raw: String, targetLang: String, nativeLang: String): Pair<List<ExLine>, String> {
        val lines = mutableListOf<ExLine>()
        var tip = ""
        for (line in raw.lines()) {
            val trimmed = line.trim()
            if (trimmed.isEmpty()) continue
            if (trimmed.startsWith("TIP:", ignoreCase = true)) {
                tip = trimmed.substringAfter(':').trim()
                continue
            }
            val cleaned = trimmed
                .replace(Regex("^\\d+[.)]\\s*"), "")
                .replace(Regex("^[-•*]\\s*"), "")
                .trim()
            if (cleaned.length < 4) continue
            val parts = when {
                " | " in cleaned -> cleaned.split(" | ", limit = 2)
                "|" in cleaned -> cleaned.split("|", limit = 2)
                " — " in cleaned -> cleaned.split(" — ", limit = 2)
                else -> listOf(cleaned)
            }
            val sentence = parts[0].trim().trim('"')
            val gloss = parts.getOrElse(1) { "" }.trim().trim('"')
            if (sentence.isNotBlank() && !sentence.startsWith("Format", ignoreCase = true)) {
                val finalGloss = if (targetLang == nativeLang) "" else gloss
                lines.add(ExLine(sentence, "", finalGloss))
            }
        }
        return lines.take(5) to tip
    }

    private fun parseInsight(raw: String, targetLang: String, nativeLang: String): AiWordInsight {
        val summary = extractLabel(raw, "MEANING")
        val nuance = extractLabel(raw, "NUANCE")
        val colRaw = extractLabel(raw, "COLLOCATIONS")
        val collocations = colRaw.split(",", "·", ";")
            .map { it.trim() }
            .filter { it.isNotBlank() }
            .take(4)
        val examples = listOf("EX1", "EX2", "EX3").mapNotNull { label ->
            val v = extractLabel(raw, label)
            if (v.isBlank()) null
            else {
                val p = v.split("|", limit = 2)
                ExLine(p[0].trim(), "", if (targetLang == nativeLang) "" else p.getOrElse(1) { "" }.trim())
            }
        }
        return AiWordInsight(summary, nuance, collocations, examples, fromOnDeviceAi = true)
    }

    private fun extractLabel(raw: String, label: String): String {
        val regex = Regex("(?im)^\\s*$label\\s*:\\s*(.+)$")
        return regex.find(raw)?.groupValues?.getOrNull(1)?.trim() ?: ""
    }

    private fun cleanModelText(text: String): String {
        return text
            .replace("<end_of_turn>", "")
            .replace("<start_of_turn>", "")
            .replace("<|im_end|>", "")
            .replace("<|im_start|>", "")
            .replace("<|eot_id|>", "")
            .replace("**", "")
            .trim()
    }

    private fun loadCacheFromDisk() {
        val f = cacheFile ?: return
        if (!f.exists()) return
        try {
            val root = JSONObject(f.readText())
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
            f.writeText(JSONObject().put("examples", exObj).toString())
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
