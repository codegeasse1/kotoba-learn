package com.nexo.kotoba

import com.nexo.kotoba.Examples.ExLine
import java.util.Random
import kotlin.math.min

/**
 * Rich linguistic intelligence layer powered by the app's bundled corpora
 * (Sentences, Grammar patterns, Roleplays, 4,400+ Verbs, 5,000+ Kanji, and
 * 240k+ dictionary entries). Provides natural situational examples, corpus
 * mining, verb inflection, kanji decomposition, and offline fallbacks when
 * an on-device GGUF AI model is not yet downloaded.
 */
object LinguisticEngine {

    private data class CorpusSentence(
        val lang: String,
        val text: String,
        val sub: String,
        val en: String,
        val hi: String
    )

    private val corpus: List<CorpusSentence> by lazy {
        val list = ArrayList<CorpusSentence>(1600)
        Sentences.categories.forEach { cat ->
            cat.sentences.forEach { s ->
                list.add(CorpusSentence(cat.lang, s.ja, s.romaji, s.en, s.hi))
            }
        }
        Data.allPhrases.forEach { p ->
            list.add(CorpusSentence("ja", p.ja, p.romaji, p.en, p.hi))
        }
        (Data.allPatterns + EnglishGrammar.patterns + JapaneseGrammar.patterns +
            Tenses.patterns + Genki.patterns + Jfz.patterns).forEach { pat ->
            pat.examples.forEach { ex ->
                list.add(CorpusSentence(pat.lang, ex.ja, ex.romaji, ex.en, ex.hi))
            }
        }
        Roleplays.all.forEach { rp ->
            rp.turns.forEach { t ->
                list.add(CorpusSentence(rp.lang, t.npc, "", if (rp.lang == "en") t.npc else "", t.npcHi))
                t.options.forEach { o ->
                    list.add(CorpusSentence(rp.lang, o.text, "", if (rp.lang == "en") o.text else "", o.textHi))
                }
            }
        }
        list
    }

    fun findVerb(enWord: String): VerbEntry? {
        if (!Verbs.loaded) return null
        val clean = enWord.trim().lowercase().removePrefix("to ").trim()
        if (clean.isEmpty() || ' ' in clean) return null
        return Verbs.all.firstOrNull {
            it.base.equals(clean, true) ||
                it.v2.equals(clean, true) ||
                it.v3.equals(clean, true) ||
                it.v4.equals(clean, true)
        }
    }

    fun kanjiBreakdown(text: String): List<KanjiChar> {
        if (text.isBlank()) return emptyList()
        val seen = HashSet<String>()
        val out = mutableListOf<KanjiChar>()
        for (ch in text) {
            if (ch.code in 0x4E00..0x9FFF) {
                val s = ch.toString()
                if (seen.add(s)) {
                    KanjiData.all.firstOrNull { it.kanji == s }?.let { out.add(it) }
                }
            }
        }
        return out
    }

    fun relatedDictionaryTerms(query: String, targetLang: String, limit: Int = 5): List<String> {
        if (!DictionaryData.loaded || query.isBlank()) return emptyList()
        val q = query.trim().lowercase()
        return if (targetLang == "ja") {
            DictionaryData.jaAll
                .asSequence()
                .filter { it.common && (it.kanji.contains(query) || it.kana.contains(query) || it.gloss.contains(q, true)) }
                .map { it.kanji.ifEmpty { it.kana } + " — " + (cleanGloss(it.gloss) ?: it.gloss) }
                .filter { !it.startsWith(query) }
                .distinct()
                .take(limit)
                .toList()
        } else {
            DictionaryData.enAll
                .asSequence()
                .filter { it.head.startsWith(q) && !it.head.equals(q, true) }
                .map { it.head }
                .distinct()
                .take(limit)
                .toList()
        }
    }

    fun corpusMatches(term: String, targetLang: String, nativeLang: String, limit: Int = 5): List<ExLine> {
        val t = term.trim()
        if (t.length < 2) return emptyList()
        val lower = t.lowercase()
        val matches = corpus.asSequence()
            .filter { it.lang == targetLang }
            .filter { c ->
                if (targetLang == "en") {
                    Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(lower) + "(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
                        .containsMatchIn(c.text)
                } else {
                    c.text.contains(t)
                }
            }
            .distinctBy { it.text }
            .take(limit)
            .map { c ->
                val gloss = when {
                    nativeLang == targetLang -> ""
                    nativeLang == "hi" && c.hi.isNotBlank() -> c.hi
                    nativeLang == "en" && c.en.isNotBlank() -> c.en
                    c.en.isNotBlank() -> Gloss.lookup(c.en) ?: c.en
                    else -> c.hi
                }
                ExLine(c.text, c.sub, gloss)
            }
            .toList()
        return matches
    }

    fun richExamplesForWord(
        word: Word,
        targetLang: String,
        nativeLang: String,
        randomize: Boolean = false
    ): List<ExLine> {
        val out = LinkedHashMap<String, ExLine>()
        val searchKey = when (targetLang) {
            "ja" -> word.kanji.ifEmpty { word.kana }
            "en" -> word.en
            else -> word.kana.ifEmpty { word.en }
        }

        // 1. Existing curated sentences (excluding generic filler)
        val base = Examples.exLines(word, targetLang, nativeLang)
        base.filterNot { isGenericFiller(it.text) }.forEach { out[it.text] = it }

        // 2. Real corpus mining
        corpusMatches(searchKey, targetLang, nativeLang, limit = 4).forEach { out.putIfAbsent(it.text, it) }
        if (targetLang == "ja" && word.kana.isNotBlank() && word.kana != searchKey) {
            corpusMatches(word.kana, "ja", nativeLang, limit = 3).forEach { out.putIfAbsent(it.text, it) }
        }

        // 3. Inflected & situational synthesis
        val synthesized = synthesizeSituationalExamples(word, targetLang, nativeLang)
        synthesized.forEach { out.putIfAbsent(it.text, it) }

        val list = out.values.toList()
        return if (randomize && list.size > 4) list.shuffled().take(6) else list.take(6)
    }

    private fun isGenericFiller(s: String): Boolean {
        val l = s.lowercase()
        return l.startsWith("i learned the word ") ||
            l.startsWith("how do you write ") ||
            l.startsWith("how do you pronounce ") ||
            l.startsWith("let's say ") ||
            l.startsWith("please repeat the word ") ||
            l.contains("どういういみですか") ||
            l.contains("ということばをききました") ||
            l.contains("のいみをおしえてください")
    }

    private fun synthesizeSituationalExamples(word: Word, targetLang: String, nativeLang: String): List<ExLine> {
        val meaning = word.glossFor(nativeLang)
        val bucket = Examples.posBucket(word)
        if (targetLang == "en") {
            val w = word.en.trim()
            val verb = if (bucket == "verb") findVerb(w) else null
            val raw = when {
                verb != null -> listOf(
                    "I usually ${verb.base} with my friends on weekends." to "",
                    "Yesterday I ${verb.v2} earlier than usual." to "",
                    "Have you ${verb.v3} before?" to "",
                    "She is ${verb.v4} right now, so let's wait a moment." to "",
                    "Could you help me ${verb.base} this today?" to ""
                )
                bucket == "adjective" -> listOf(
                    "The street looked surprisingly $w this morning." to "",
                    "Everyone thought the trip was really $w." to "",
                    "Is it always this $w around here?" to "",
                    "Honestly, I expected something a bit more $w." to ""
                )
                bucket == "adverb" -> listOf(
                    "They handled the situation $w and stayed calm." to "",
                    "Please speak $w so everyone can follow." to "",
                    "She finished the whole task $w before noon." to ""
                )
                bucket == "phrase" -> listOf(
                    "\"$w,\" she smiled as she walked into the cafe." to "",
                    "When you greet a neighbor, saying \"$w\" always feels warm." to "",
                    "He checked the time and said, \"$w!\"" to ""
                )
                else -> {
                    val art = if (w.firstOrNull()?.lowercaseChar() in listOf('a', 'e', 'i', 'o', 'u')) "an" else "a"
                    listOf(
                        "We talked about $w over coffee this morning." to "",
                        "Do you know where I can find $art $w nearby?" to "",
                        "My friend brought $art $w for everyone to see." to "",
                        "I've been looking for a better $w all week." to ""
                    )
                }
            }
            return raw.map { (en, _) ->
                val gloss = if (nativeLang == "en") "" else (Gloss.lookup(en) ?: meaning)
                ExLine(en, "", gloss)
            }
        }

        if (targetLang == "ja") {
            val k = word.kana.ifEmpty { word.en }.trim()
            val e = word.en.trim()
            val pairs = when {
                k.endsWith("い") && bucket == "adjective" -> listOf(
                    "きょうの天気は本当に${k}ですね。" to "Today's weather/day is really $e, isn't it?",
                    "この店は安くて${k}ので人気があります。" to "This shop is popular because it's cheap and $e.",
                    "もっと${k}のを見せていただけますか。" to "Could you show me one that is more $e?"
                )
                bucket == "verb" -> listOf(
                    "毎日少しずつ${k}ようにしています。" to "I try to $e a little bit every day.",
                    "あした友達と一緒に${k}つもりです。" to "I plan to $e with my friend tomorrow.",
                    "すみません、ここで${k}ことができますか。" to "Excuse me, can I $e here?"
                )
                bucket == "phrase" -> listOf(
                    "A: 「${k}」\nB: 「はい、よろしくお願いします。」" to "A: \"$e\" / B: \"Yes, nice to meet you.\"",
                    "朝会ったら、まず「${k}」と言います。" to "When you meet in the morning, first say \"$e\"."
                )
                else -> listOf(
                    "駅の近くにいい${k}がありますよ。" to "There is a nice $e near the station.",
                    "すみません、${k}はどこで買えますか。" to "Excuse me, where can I get $e?",
                    "この${k}はとても便利ですね。" to "This $e is very convenient, isn't it?"
                )
            }
            return pairs.map { (ja, en) ->
                val gloss = when (nativeLang) {
                    "ja" -> ""
                    "en" -> en
                    "hi" -> Gloss.lookup(en) ?: word.hi.ifEmpty { en }
                    else -> Gloss.lookup(en) ?: en
                }
                ExLine(ja, "", gloss)
            }
        }

        // Generic target languages (es, fr, de, ar, hi, etc.)
        val tWord = word.kana.ifEmpty { word.en }
        val enSentences = listOf(
            "Where can I find $tWord nearby?",
            "I need $tWord for my trip tomorrow.",
            "My friend really likes $tWord.",
            "Do you use $tWord every day?"
        )
        return enSentences.map { en ->
            val translated = Gloss.lookupTarget(en) ?: en.replace(tWord, tWord)
            val gloss = if (nativeLang == targetLang) "" else if (nativeLang == "en") en else (Gloss.lookup(en) ?: en)
            ExLine(translated, "", gloss)
        }
    }

    fun usageTipFor(word: Word, targetLang: String, nativeLang: String): String {
        val verb = findVerb(word.en)
        if (verb != null) {
            return if (verb.irregular) {
                "Irregular verb: ${verb.base} → ${verb.v2} (past) → ${verb.v3} (participle). Practice all 4 forms in sentences."
            } else {
                "Regular verb: ${verb.base} → ${verb.v2} → ${verb.v4}. Try making a past-tense sentence with it!"
            }
        }
        if (targetLang == "ja" && word.kanji.isNotBlank()) {
            val ks = kanjiBreakdown(word.kanji)
            if (ks.isNotEmpty()) {
                val summary = ks.joinToString(" · ") { "${it.kanji} (${it.meaning})" }
                return "Kanji breakdown: $summary"
            }
        }
        val bucket = Examples.posBucket(word)
        return when (bucket) {
            "phrase" -> "Conversational chunk — memorize it as a whole expression with natural rhythm."
            "adjective" -> "Pair this adjective with real nouns around you to remember it twice as fast."
            "verb" -> "Think of an action you did today and make a short sentence with this verb."
            else -> "Picture the real object or situation rather than translating word-for-word."
        }
    }

    fun buildOfflineInsight(
        query: String,
        glossHint: String,
        targetLang: String,
        nativeLang: String
    ): AiWordInsight {
        val related = relatedDictionaryTerms(query, targetLang, limit = 4)
        val matches = corpusMatches(query, targetLang, nativeLang, limit = 3)
        val verb = findVerb(query)
        val kanji = if (targetLang == "ja") kanjiBreakdown(query) else emptyList()

        val summary = buildString {
            append("\"$query\"")
            if (glossHint.isNotBlank()) append(" means \"$glossHint\".")
            else append(" in ${languageLabel(targetLang)}.")
            if (verb != null) {
                append(" Forms: ${verb.base} / ${verb.v2} / ${verb.v3} / ${verb.v4}.")
            }
        }
        val nuance = when {
            kanji.isNotEmpty() -> "Kanji components: " + kanji.joinToString(", ") { "${it.kanji} = ${it.meaning}" }
            verb?.irregular == true -> "Irregular verb — watch out for past form '${verb.v2}' instead of adding -ed."
            else -> "Tip: Download an offline AI model in Profile or AI Studio for live AI nuance & custom dialogues."
        }
        val fallbackEx = if (matches.isNotEmpty()) matches else listOf(
            ExLine(
                text = if (targetLang == "ja") "毎日「$query」を使ってみましょう。" else "Try using \"$query\" in a real conversation today.",
                sub = "",
                gloss = glossHint
            )
        )
        return AiWordInsight(summary, nuance, related, fallbackEx, fromOnDeviceAi = false)
    }

    fun buildClozeItem(word: Word, targetLang: String, nativeLang: String): AiClozeItem {
        val term = when (targetLang) {
            "ja" -> word.kana.ifEmpty { word.en }
            "en" -> word.en
            else -> word.kana.ifEmpty { word.en }
        }.trim()

        val candidates = richExamplesForWord(word, targetLang, nativeLang, randomize = true)
        for (ex in candidates) {
            if (term.length >= 2 && ex.text.contains(term, ignoreCase = true)) {
                val blanked = if (targetLang == "en") {
                    ex.text.replace(
                        Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(term) + "(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE),
                        "_____"
                    )
                } else {
                    ex.text.replace(term, "_____")
                }
                if (blanked.contains("_____") && blanked != "_____") {
                    return AiClozeItem(
                        word = word,
                        sentenceWithBlank = blanked,
                        fullSentence = ex.text,
                        translation = ex.gloss.ifBlank { word.glossFor(nativeLang) },
                        hint = word.glossFor(nativeLang),
                        fromOnDeviceAi = false
                    )
                }
            }
        }

        val fallbackSentence = when (targetLang) {
            "ja" -> "きょう、${term}を初めて使いました。"
            "en" -> "We really need $term for our plan today."
            else -> "I use $term every day."
        }
        val blanked = fallbackSentence.replace(term, "_____")
        return AiClozeItem(
            word = word,
            sentenceWithBlank = blanked,
            fullSentence = fallbackSentence,
            translation = word.glossFor(nativeLang),
            hint = word.glossFor(nativeLang),
            fromOnDeviceAi = false
        )
    }

    fun buildOfflineCustomLesson(topic: String, targetLang: String, nativeLang: String): AiCustomLesson {
        val pool = if (targetLang == "ja" || targetLang == "en") {
            Data.allWords.filter { it.lang == targetLang }
        } else {
            TargetContent.words(targetLang)
        }
        val tokens = topic.lowercase().split(Regex("\\s+")).filter { it.length > 2 }
        val matched = pool.filter { w ->
            tokens.any { t -> w.en.contains(t, true) || w.kana.contains(t, true) }
        }.take(6)
        val words = if (matched.size >= 4) matched else pool.shuffled().take(6)
        val dialogues = words.take(3).flatMap { richExamplesForWord(it, targetLang, nativeLang, randomize = true).take(1) }
        return AiCustomLesson(
            title = topic.replaceFirstChar { it.uppercase() },
            words = words,
            dialogues = dialogues,
            fromOnDeviceAi = false
        )
    }

    fun buildOfflineChatReply(
        scenario: String,
        userMessage: String,
        targetLang: String,
        nativeLang: String
    ): AiChatReply {
        val rp = Roleplays.all.filter { it.lang == targetLang }.randomOrNull()
        val turn = rp?.turns?.randomOrNull()
        if (turn != null) {
            val trans = if (nativeLang == "hi") turn.npcHi else (Gloss.lookup(turn.npc) ?: turn.npcHi)
            val suggs = turn.options.map { it.text }.take(2)
            return AiChatReply(
                replyTarget = turn.npc,
                replyNative = trans,
                coachingTip = "Download an offline AI model (~138–230 MB) in the AI Studio for true free-form AI conversation!",
                suggestions = suggs,
                fromOnDeviceAi = false
            )
        }
        val fallback = when (targetLang) {
            "ja" -> "いいですね！もう少し詳しく教えてくれますか。"
            "es" -> "¡Qué bien! ¿Puedes contarme un poco más?"
            "fr" -> "C'est super ! Peux-tu m'en dire un peu plus ?"
            "de" -> "Sehr gut! Kannst du mir noch etwas mehr erzählen?"
            else -> "That sounds great! Tell me a little more about it."
        }
        return AiChatReply(
            replyTarget = fallback,
            replyNative = "That sounds great! Can you tell me a bit more?",
            coachingTip = "Tip: Download an on-device AI model to unlock live adaptive conversations.",
            suggestions = emptyList(),
            fromOnDeviceAi = false
        )
    }

    fun offlineSentenceCheck(
        sentence: String,
        focusWord: String,
        targetLang: String,
        nativeLang: String
    ): AiSentenceCheck {
        val trimmed = sentence.trim()
        val hasWord = focusWord.isBlank() || trimmed.contains(focusWord, ignoreCase = true)
        val endsPunct = trimmed.endsWith(".") || trimmed.endsWith("!") || trimmed.endsWith("?") ||
            trimmed.endsWith("。") || trimmed.endsWith("？")
        val verdict = when {
            trimmed.length < 4 -> "Needs tweak"
            hasWord && endsPunct -> "Understandable"
            else -> "Good start"
        }
        val why = buildString {
            if (!hasWord) append("Try including the target word \"$focusWord\". ")
            if (!endsPunct) append("Remember to finish your sentence with punctuation. ")
            if (hasWord && endsPunct) append("Nice sentence structure! Download the offline AI model for deep grammar grading.")
        }
        return AiSentenceCheck(
            verdict = verdict,
            correctedSentence = if (endsPunct) trimmed else "$trimmed.",
            explanation = why.trim(),
            alternative = "",
            fromOnDeviceAi = false
        )
    }
}
