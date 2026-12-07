package com.nexo.kotoba

import com.nexo.kotoba.Examples.ExLine

/**
 * Clean, language-agnostic linguistic engine powered strictly by verified
 * curated sentences, bundled corpora (Sentences, Grammar, Tenses, Genki, JFZ,
 * Roleplays), 4,400+ verbs, 2,136 kanji, and 240k+ dictionary entries.
 *
 * Never invents fake fill-in-the-blank templates or single-word pseudo-glosses.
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
        val list = ArrayList<CorpusSentence>(2000)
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

    fun warmUp() {
        runCatching { corpus.size }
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
        return when (targetLang) {
            "ja" -> DictionaryData.jaAll
                .asSequence()
                .filter { it.common && (it.kanji.contains(query) || it.kana.contains(query) || it.gloss.contains(q, true)) }
                .map { it.kanji.ifEmpty { it.kana } + " — " + (cleanGloss(it.gloss) ?: it.gloss) }
                .filter { !it.startsWith(query) }
                .distinct()
                .take(limit)
                .toList()
            "en" -> DictionaryData.enAll
                .asSequence()
                .filter { it.head.startsWith(q) && !it.head.equals(q, true) }
                .map { it.head }
                .distinct()
                .take(limit)
                .toList()
            else -> TargetContent.words(targetLang)
                .asSequence()
                .filter { it.kana.contains(q, true) && !it.kana.equals(query, true) }
                .map { "${it.kana} — ${it.en}" }
                .distinct()
                .take(limit)
                .toList()
        }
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

    private fun containsWholeWord(sentence: String, term: String, lang: String): Boolean {
        val t = term.trim()
        if (t.length < 2) return false
        return if (lang == "ja") {
            sentence.contains(t)
        } else {
            Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(t) + "(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE)
                .containsMatchIn(sentence)
        }
    }

    fun blankTerm(sentence: String, term: String, lang: String): String? {
        val t = term.trim()
        if (t.length < 2) return null
        val replaced = if (lang == "ja") {
            if (sentence.contains(t)) sentence.replaceFirst(t, "_____") else sentence
        } else {
            sentence.replaceFirst(
                Regex("(?<![\\p{L}\\p{N}])" + Regex.escape(t) + "(?![\\p{L}\\p{N}])", RegexOption.IGNORE_CASE),
                "_____"
            )
        }
        return if (replaced != sentence && replaced.contains("_____")) replaced else null
    }

    fun corpusMatches(term: String, targetLang: String, nativeLang: String, limit: Int = 5): List<ExLine> {
        val t = term.trim()
        if (t.length < 2) return emptyList()
        val out = LinkedHashMap<String, ExLine>()

        if (targetLang == "ja" || targetLang == "en") {
            for (c in corpus) {
                if (c.lang != targetLang) continue
                if (!containsWholeWord(c.text, t, targetLang)) continue
                val gloss = when {
                    nativeLang == targetLang -> ""
                    nativeLang == "hi" && c.hi.isNotBlank() -> c.hi
                    nativeLang == "en" && c.en.isNotBlank() -> c.en
                    c.en.isNotBlank() -> cleanGloss(Gloss.lookup(c.en)) ?: c.en
                    else -> ""
                }
                out.putIfAbsent(c.text, ExLine(c.text, c.sub, gloss))
                if (out.size >= limit) break
            }
        } else {
            // Search translated target track sentences & patterns for any of the other 10 languages
            for (cat in TargetContent.sentenceCategories(targetLang)) {
                for (s in cat.sentences) {
                    if (containsWholeWord(s.ja, t, targetLang)) {
                        val gloss = when {
                            nativeLang == targetLang -> ""
                            nativeLang == "en" -> s.en
                            else -> cleanGloss(Gloss.lookup(s.en)) ?: s.en
                        }
                        out.putIfAbsent(s.ja, ExLine(s.ja, "", gloss))
                        if (out.size >= limit) return out.values.toList()
                    }
                }
            }
            for (pat in TargetContent.patterns(targetLang)) {
                for (ex in pat.examples) {
                    if (containsWholeWord(ex.ja, t, targetLang)) {
                        val gloss = when {
                            nativeLang == targetLang -> ""
                            nativeLang == "en" -> ex.en
                            else -> cleanGloss(Gloss.lookup(ex.en)) ?: ex.en
                        }
                        out.putIfAbsent(ex.ja, ExLine(ex.ja, "", gloss))
                        if (out.size >= limit) return out.values.toList()
                    }
                }
            }
        }
        return out.values.toList()
    }

    /**
     * Real curated and corpus-mined examples for [word] in ANY of the 12 languages.
     * Never returns synthetic placeholder templates.
     */
    fun realExamplesForWord(
        word: Word,
        targetLang: String,
        nativeLang: String,
        randomize: Boolean = false
    ): List<ExLine> {
        val out = LinkedHashMap<String, ExLine>()
        val showGloss = nativeLang.isNotBlank() && nativeLang != targetLang

        when (targetLang) {
            "en" -> {
                Examples.forWord(word).forEach { enSent ->
                    if (!isGenericFiller(enSent)) {
                        val gloss = if (showGloss) (cleanGloss(Gloss.lookup(enSent)) ?: "") else ""
                        out.putIfAbsent(enSent, ExLine(enSent, "", gloss))
                    }
                }
                corpusMatches(word.en, "en", nativeLang, limit = 6).forEach { out.putIfAbsent(it.text, it) }
            }

            "ja" -> {
                // Only keep real curated Japanese examples (drop generatedJa filler)
                Examples.jaForWord(word).forEach { ex ->
                    if (!isGenericFiller(ex.ja)) {
                        val gloss = if (showGloss) Examples.nativeJa(word, nativeLang, ex) else ""
                        out.putIfAbsent(ex.ja, ExLine(ex.ja, ex.romaji, gloss))
                    }
                }
                val key = word.kanji.ifEmpty { word.kana }
                if (key.isNotBlank()) {
                    corpusMatches(key, "ja", nativeLang, limit = 6).forEach { out.putIfAbsent(it.text, it) }
                }
                if (word.kana.isNotBlank() && word.kana != key) {
                    corpusMatches(word.kana, "ja", nativeLang, limit = 4).forEach { out.putIfAbsent(it.text, it) }
                }
            }

            else -> {
                // Other 10 target languages: translate curated English sentences via bundled gloss table
                Examples.forWord(word).forEach { enSent ->
                    val targetSent = Gloss.lookupTarget(enSent)
                    if (!targetSent.isNullOrBlank() && !isGenericFiller(enSent)) {
                        val gloss = when {
                            !showGloss -> ""
                            nativeLang == "en" -> enSent
                            else -> cleanGloss(Gloss.lookup(enSent)) ?: enSent
                        }
                        out.putIfAbsent(targetSent, ExLine(targetSent, "", gloss))
                    }
                }
                val term = targetTermFor(word, targetLang)
                corpusMatches(term, targetLang, nativeLang, limit = 6).forEach { out.putIfAbsent(it.text, it) }
            }
        }

        val list = out.values.toList()
        return if (randomize && list.size > 4) list.shuffled().take(5) else list.take(5)
    }

    fun usageTipFor(word: Word, targetLang: String): String {
        val verb = findVerb(word.en)
        if (verb != null && targetLang == "en") {
            return if (verb.irregular) {
                "Irregular verb: ${verb.base} → ${verb.v2} (past) → ${verb.v3} (participle)."
            } else {
                "Regular verb: ${verb.base} → ${verb.v2} → ${verb.v4}."
            }
        }
        if (targetLang == "ja" && word.kanji.isNotBlank()) {
            val ks = kanjiBreakdown(word.kanji)
            if (ks.isNotEmpty()) {
                return "Kanji: " + ks.joinToString(" · ") { "${it.kanji} (${it.meaning})" }
            }
        }
        return ""
    }

    fun buildOfflineInsight(
        query: String,
        glossHint: String,
        targetLang: String,
        nativeLang: String
    ): AiWordInsight {
        val related = relatedDictionaryTerms(query, targetLang, limit = 4)
        val matches = corpusMatches(query, targetLang, nativeLang, limit = 4)
        val verb = if (targetLang == "en") findVerb(query) else null
        val kanji = if (targetLang == "ja") kanjiBreakdown(query) else emptyList()

        val summary = buildString {
            append("\"$query\"")
            if (glossHint.isNotBlank()) append(" — $glossHint.")
            if (verb != null) append(" Forms: ${verb.base} / ${verb.v2} / ${verb.v3} / ${verb.v4}.")
        }
        val nuance = when {
            kanji.isNotEmpty() -> "Kanji: " + kanji.joinToString(", ") { "${it.kanji} = ${it.meaning}" }
            verb?.irregular == true -> "Irregular verb — past simple is '${verb.v2}', past participle is '${verb.v3}'."
            else -> ""
        }
        return AiWordInsight(summary, nuance, related, matches, fromOnDeviceAi = false)
    }

    fun buildClozeItem(word: Word, targetLang: String, nativeLang: String): AiClozeItem? {
        val term = targetTermFor(word, targetLang)
        if (term.length < 2) return null
        val candidates = realExamplesForWord(word, targetLang, nativeLang, randomize = true)
        for (ex in candidates) {
            val blanked = blankTerm(ex.text, term, targetLang)
            if (blanked != null) {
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
        return null
    }

    fun buildOfflineCustomLesson(topic: String, targetLang: String, nativeLang: String): AiCustomLesson {
        val pool = wordsForLanguage(targetLang)
        val tokens = topic.lowercase().split(Regex("\\s+")).filter { it.length > 2 }
        val matched = pool.filter { w ->
            tokens.any { t -> w.en.contains(t, true) || w.kana.contains(t, true) }
        }.take(6)
        val words = if (matched.size >= 4) matched else pool.shuffled().take(6)
        val dialogues = words.take(3).flatMap { realExamplesForWord(it, targetLang, nativeLang, randomize = true).take(1) }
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
        return AiChatReply(
            replyTarget = "",
            replyNative = "",
            coachingTip = "Download a multilingual offline AI model (Gemma 3 270M or Qwen 2.5 0.5B) in 'Get AI' for real live ${languageLabel(targetLang)} replies!",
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
        val verdict = if (trimmed.length >= 4 && hasWord) "Saved" else "Needs check"
        val why = if (!hasWord) {
            "Remember to include \"$focusWord\". Download a multilingual offline AI model in 'Get AI' for full grammar grading."
        } else {
            "Download a multilingual offline AI model (Gemma 3 270M or Qwen 2.5 0.5B) in 'Get AI' for full AI grammar correction."
        }
        return AiSentenceCheck(
            verdict = verdict,
            correctedSentence = trimmed,
            explanation = why,
            alternative = "",
            fromOnDeviceAi = false
        )
    }
}
