package cloud.glitchdev.rfu.feature.other

import cloud.glitchdev.rfu.constants.text.Emoji
import cloud.glitchdev.rfu.constants.text.EmojiData
import cloud.glitchdev.rfu.data.other.EmojiPreferences
import java.text.Normalizer
import java.util.concurrent.ConcurrentHashMap

object EmojiSearch {
    private const val SCORE_EXACT_ALIAS = 1000.0
    private const val SCORE_EXACT_KEYWORD = 840.0
    private const val SCORE_ALIAS_PREFIX = 820.0
    private const val SCORE_ALIAS_COMPACT_PREFIX = 780.0
    private const val SCORE_MULTI_TOKEN_PREFIX = 740.0
    private const val SCORE_WORD_BOUNDARY_PREFIX = 700.0
    private const val SCORE_KEYWORD_PREFIX = 680.0
    private const val SCORE_KEYWORD_WORD_PREFIX = 610.0
    private const val SCORE_ALIAS_SUBSTRING = 560.0
    private const val SCORE_ACRONYM = 520.0
    private const val SCORE_OTHER_SUBSTRING = 500.0
    private const val SCORE_EDIT_DISTANCE_ONE = 470.0
    private const val SCORE_CATEGORY_EXACT = 420.0
    private const val SCORE_SUBSEQUENCE = 380.0
    private const val SCORE_CATEGORY_PREFIX = 360.0
    private const val SCORE_CATEGORY_CONTAINS = 300.0

    private const val ISO_FLAG_PENALTY = 180.0
    private const val FRECENCY_MULTIPLIER = 45.0
    private const val MAX_FRECENCY_BONUS = 260.0

    data class AutocompleteMatch(
        val emoji: EmojiData,
        val trigger: String,
        val matchedKeyword: String?,
        val score: Double,
    )

    private class IndexedTerm(val raw: String) {
        val folded: String = foldText(raw)
        val compact: String = compactText(folded)
        val words: List<String> = splitWords(folded)
        val wordStarts: IntArray = computeWordStarts(folded)
    }

    private class IndexedAlias(
        val trigger: String,
        val term: IndexedTerm,
        val isPrimary: Boolean,
    )

    private class IndexedEmoji(val emoji: EmojiData) {
        val colonAliases: List<IndexedAlias>
        val primaryColonTrigger: String?
        val keywords: List<IndexedTerm>
        val otherTriggers: List<IndexedTerm>
        val displayName: IndexedTerm
        val idTerm: IndexedTerm
        val categoryTerms: List<IndexedTerm>
        val isIsoFlag: Boolean
        val categoryBonus: Double

        init {
            val aliasList = ArrayList<IndexedAlias>(emoji.aliases.size + 1)
            val seenTriggers = HashSet<String>()
            emoji.aliases.forEachIndexed { index, alias ->
                val trigger = ":$alias:"
                if (seenTriggers.add(trigger.lowercase())) {
                    aliasList.add(IndexedAlias(trigger, IndexedTerm(alias), isPrimary = index == 0))
                }
            }
            for (custom in emoji.customTriggers) {
                if (custom.length >= 3 && custom.startsWith(':') && custom.endsWith(':')) {
                    if (seenTriggers.add(custom.lowercase())) {
                        aliasList.add(
                            IndexedAlias(
                                trigger = custom,
                                term = IndexedTerm(custom.substring(1, custom.length - 1)),
                                isPrimary = aliasList.isEmpty(),
                            )
                        )
                    }
                }
            }
            colonAliases = aliasList
            primaryColonTrigger = aliasList.firstOrNull()?.trigger
            keywords = emoji.keywords.map(::IndexedTerm)
            otherTriggers = emoji.customTriggers
                .map { it.trim(':') }
                .filter { it.isNotBlank() }
                .distinctBy { it.lowercase() }
                .map(::IndexedTerm)
            displayName = IndexedTerm(emoji.displayName)
            idTerm = IndexedTerm(emoji.id)
            categoryTerms = listOfNotNull(
                emoji.category,
                Emoji.formatDisplayName(emoji.category),
                emoji.subcategory,
            )
                .filter { it.isNotBlank() }
                .distinctBy { it.lowercase() }
                .map(::IndexedTerm)

            isIsoFlag = emoji.category.equals("flags", ignoreCase = true) &&
                emoji.id.startsWith("flag_", ignoreCase = true)

            categoryBonus = when (emoji.category.lowercase()) {
                "rfu", "sea_creatures", "hypixel" -> 18.0
                "people" -> 12.0
                "nature", "food", "activity", "objects", "dyes" -> 4.0
                else -> 0.0
            }
        }
    }

    private data class QueryContext(
        val folded: String,
        val compact: String,
        val tokens: List<String>,
        val explicitFlagQuery: Boolean,
    )

    private data class TermScore(
        val score: Double,
        val trigger: String?,
        val matchedKeyword: String?,
    )

    private val indexCache = ConcurrentHashMap<EmojiData, IndexedEmoji>()

    private val listedIndex: List<IndexedEmoji> by lazy {
        Emoji.EMOJIS.map(::indexedOf)
    }

    private fun indexedOf(emoji: EmojiData): IndexedEmoji =
        indexCache.computeIfAbsent(emoji, ::IndexedEmoji)

    fun searchAutocomplete(
        rawQuery: String,
        limit: Int = 25,
        nowMillis: Long = System.currentTimeMillis(),
    ): List<AutocompleteMatch> {
        val trimmed = rawQuery.trim()
        if (trimmed.isEmpty()) {
            return listedIndex.asSequence()
                .filter { it.primaryColonTrigger != null && EmojiPreferences.isEnabled(it.emoji) }
                .map { indexed ->
                    val frecency = EmojiPreferences.frecencyScore(indexed.emoji, nowMillis)
                    val score = frecency * 100.0 +
                        (if (indexed.isIsoFlag) -ISO_FLAG_PENALTY else indexed.categoryBonus)
                    AutocompleteMatch(
                        emoji = indexed.emoji,
                        trigger = indexed.primaryColonTrigger!!,
                        matchedKeyword = null,
                        score = score,
                    )
                }
                .sortedWith(AUTOCOMPLETE_COMPARATOR)
                .take(limit)
                .toList()
        }

        val query = buildQueryContext(trimmed)
        val results = ArrayList<AutocompleteMatch>()

        for (indexed in listedIndex) {
            val fallbackTrigger = indexed.primaryColonTrigger ?: continue
            if (!EmojiPreferences.isEnabled(indexed.emoji)) continue

            val hit = scoreIndexed(indexed, query, includeCatalogFields = false) ?: continue
            var totalScore = hit.score
            val matchedViaKeyword = hit.matchedKeyword != null

            if (indexed.isIsoFlag && !query.explicitFlagQuery && !matchedViaKeyword && totalScore < 950.0) {
                totalScore -= ISO_FLAG_PENALTY
            } else {
                totalScore += indexed.categoryBonus
            }

            val frecency = EmojiPreferences.frecencyScore(indexed.emoji, nowMillis)
            if (frecency > 0.0) {
                totalScore += minOf(frecency * FRECENCY_MULTIPLIER, MAX_FRECENCY_BONUS)
            }

            results.add(
                AutocompleteMatch(
                    emoji = indexed.emoji,
                    trigger = hit.trigger ?: fallbackTrigger,
                    matchedKeyword = hit.matchedKeyword,
                    score = totalScore,
                )
            )
        }

        if (results.isEmpty()) return emptyList()
        results.sortWith(AUTOCOMPLETE_COMPARATOR)
        return if (results.size > limit) results.subList(0, limit) else results
    }

    fun searchCatalog(
        catalog: List<EmojiData>,
        rawQuery: String,
        useFrecency: Boolean = false,
        nowMillis: Long = System.currentTimeMillis(),
    ): List<EmojiData> {
        val trimmed = rawQuery.trim().trim(':').trim()
        if (trimmed.isEmpty()) return catalog

        val query = buildQueryContext(trimmed)
        val scored = ArrayList<Pair<Double, EmojiData>>()

        for (emoji in catalog) {
            val indexed = indexedOf(emoji)
            val hit = scoreIndexed(indexed, query, includeCatalogFields = true) ?: continue
            var totalScore = hit.score
            val matchedViaKeyword = hit.matchedKeyword != null

            if (indexed.isIsoFlag && !query.explicitFlagQuery && !matchedViaKeyword && totalScore < 950.0) {
                totalScore -= ISO_FLAG_PENALTY * 0.5
            } else {
                totalScore += indexed.categoryBonus * 0.25
            }

            if (useFrecency) {
                val frecency = EmojiPreferences.frecencyScore(emoji, nowMillis)
                if (frecency > 0.0) {
                    totalScore += minOf(frecency * FRECENCY_MULTIPLIER, MAX_FRECENCY_BONUS)
                }
            }

            scored.add(totalScore to emoji)
        }

        if (scored.isEmpty()) return emptyList()
        scored.sortWith(
            compareByDescending<Pair<Double, EmojiData>> { it.first }
                .thenBy { it.second.displayName.lowercase() }
        )
        return scored.map { it.second }
    }

    private fun buildQueryContext(rawQuery: String): QueryContext {
        val folded = foldText(rawQuery)
        val compact = compactText(folded)
        val tokens = splitWords(folded)
        val explicitFlag = folded.startsWith("flag_") || folded.startsWith("flag ")
        return QueryContext(folded, compact, tokens, explicitFlag)
    }

    private fun scoreIndexed(
        indexed: IndexedEmoji,
        query: QueryContext,
        includeCatalogFields: Boolean,
    ): TermScore? {
        val q = query.folded
        val qCompact = query.compact
        val qTokens = query.tokens
        val primaryTrigger = indexed.primaryColonTrigger

        var bestScore = 0.0
        var bestTrigger: String? = primaryTrigger
        var bestKeyword: String? = null

        fun consider(score: Double, trigger: String?, keyword: String?) {
            if (score > bestScore) {
                bestScore = score
                bestTrigger = trigger
                bestKeyword = keyword
            }
        }

        // 1. Score colon aliases (primary & secondary)
        for (alias in indexed.colonAliases) {
            val term = alias.term
            val aliasScore = scoreAliasTerm(term, query, isPrimary = alias.isPrimary)
            if (aliasScore > 0.0) {
                // Keep the matched alias when the user matched it by exact/prefix; otherwise prefer primary
                val useMatchedTrigger = term.folded.startsWith(q) ||
                    (qCompact.isNotEmpty() && term.compact == qCompact) ||
                    primaryTrigger == null
                consider(aliasScore, if (useMatchedTrigger) alias.trigger else primaryTrigger, null)
            }
        }

        // 2. Score keywords (for queries >= 2 chars)
        if (q.length >= 2 && indexed.keywords.isNotEmpty()) {
            for (keyword in indexed.keywords) {
                val kwScore = scoreKeywordTerm(keyword, query)
                if (kwScore > 0.0) {
                    consider(kwScore, primaryTrigger, keyword.raw)
                }
            }
        }

        // 3. Catalog-only extra fields (ID, displayName, non-colon custom triggers)
        if (includeCatalogFields) {
            val idScore = scoreAliasTerm(indexed.idTerm, query, isPrimary = true)
            if (idScore > 0.0) consider(idScore, primaryTrigger, null)

            for (custom in indexed.otherTriggers) {
                val customScore = scoreAliasTerm(custom, query, isPrimary = false)
                if (customScore > 0.0) consider(customScore, primaryTrigger, null)
            }

            if (q.length >= 2) {
                val displayScore = scoreDisplayTerm(indexed.displayName, query)
                if (displayScore > 0.0) consider(displayScore, primaryTrigger, null)
            }
        }

        // 4. Category / subcategory terms (low priority, queries >= 3 chars)
        if (q.length >= 3 && bestScore < SCORE_OTHER_SUBSTRING) {
            for (cat in indexed.categoryTerms) {
                val catScore = when {
                    cat.folded == q || (qCompact.isNotEmpty() && cat.compact == qCompact) -> SCORE_CATEGORY_EXACT
                    cat.folded.startsWith(q) -> SCORE_CATEGORY_PREFIX
                    includeCatalogFields && cat.folded.contains(q) -> SCORE_CATEGORY_CONTAINS
                    else -> 0.0
                }
                if (catScore > 0.0) {
                    consider(catScore, primaryTrigger, cat.raw)
                }
            }
        }

        // 5. Fuzzy / typo tolerance (only when no strong direct match exists and compact query >= 3)
        if (bestScore < SCORE_OTHER_SUBSTRING && qCompact.length >= 3) {
            // 5a. Word-initial acronym match (e.g., "bro" -> "blue_ringed_octopus", "gws" -> "great_white_shark")
            for (alias in indexed.colonAliases) {
                if (matchesAcronym(qCompact, alias.term.words)) {
                    val score = SCORE_ACRONYM + (if (alias.isPrimary) 8.0 else 0.0) -
                        minOf(alias.term.folded.length, 40) * 0.5
                    consider(score, primaryTrigger ?: alias.trigger, null)
                }
            }

            // 5b. Edit-distance 1 typo tolerance (for queries >= 4 chars)
            if (bestScore < SCORE_EDIT_DISTANCE_ONE && qCompact.length >= 4) {
                for (alias in indexed.colonAliases) {
                    val term = alias.term
                    if (isEditDistanceOne(qCompact, term.compact) ||
                        term.words.any { it.length >= 4 && isEditDistanceOne(qCompact, it) }
                    ) {
                        val score = SCORE_EDIT_DISTANCE_ONE + (if (alias.isPrimary) 8.0 else 0.0) -
                            minOf(term.folded.length, 40) * 1.0
                        consider(score, primaryTrigger ?: alias.trigger, null)
                    }
                }
                for (keyword in indexed.keywords) {
                    if (isEditDistanceOne(qCompact, keyword.compact) ||
                        keyword.words.any { it.length >= 4 && isEditDistanceOne(qCompact, it) }
                    ) {
                        val score = SCORE_EDIT_DISTANCE_ONE - 15.0 - minOf(keyword.folded.length, 30) * 1.0
                        consider(score, primaryTrigger, keyword.raw)
                    }
                }
            }

            // 5c. Tight ordered subsequence match (e.g., "jwb" -> "jawbus", "thup" -> "thumbsup")
            if (bestScore < SCORE_SUBSEQUENCE) {
                for (alias in indexed.colonAliases) {
                    val subScore = subsequenceScore(qCompact, alias.term)
                    if (subScore > 0.0) {
                        consider(
                            subScore + (if (alias.isPrimary) 6.0 else 0.0),
                            primaryTrigger ?: alias.trigger,
                            null,
                        )
                    }
                }
            }
        }

        // Also support multi-token matching on displayName/id for catalog searches
        if (includeCatalogFields && bestScore == 0.0 && qTokens.size >= 2) {
            if (matchesMultiTokenWords(qTokens, indexed.displayName.words)) {
                consider(SCORE_MULTI_TOKEN_PREFIX - 30.0, primaryTrigger, null)
            }
        }

        return if (bestScore > 0.0) TermScore(bestScore, bestTrigger, bestKeyword) else null
    }

    private fun scoreAliasTerm(term: IndexedTerm, query: QueryContext, isPrimary: Boolean): Double {
        val q = query.folded
        val qCompact = query.compact
        val qTokens = query.tokens
        val primaryBonus = if (isPrimary) 12.0 else 0.0
        val lengthPenalty = minOf(term.folded.length, 40) * 1.5

        if (term.folded == q) {
            return SCORE_EXACT_ALIAS + (if (isPrimary) 20.0 else 0.0)
        }
        if (qCompact.isNotEmpty() && term.compact == qCompact) {
            return SCORE_EXACT_ALIAS - 8.0 + (if (isPrimary) 20.0 else 0.0)
        }
        if (term.folded.startsWith(q)) {
            return SCORE_ALIAS_PREFIX + primaryBonus - lengthPenalty
        }
        if (qCompact.length >= 2 && term.compact.startsWith(qCompact)) {
            return SCORE_ALIAS_COMPACT_PREFIX + primaryBonus - lengthPenalty
        }
        if (qTokens.size >= 2 && matchesMultiTokenWords(qTokens, term.words)) {
            return SCORE_MULTI_TOKEN_PREFIX + primaryBonus - minOf(term.folded.length, 40) * 1.0
        }
        if (q.length >= 2) {
            val wordIdx = term.words.indexOfFirst { word ->
                word.startsWith(q) || (qCompact.length >= 2 && word.startsWith(qCompact))
            }
            if (wordIdx >= 0) {
                return SCORE_WORD_BOUNDARY_PREFIX + primaryBonus - wordIdx * 8.0 - minOf(term.folded.length, 40) * 1.0
            }
            val foldedIdx = term.folded.indexOf(q)
            if (foldedIdx >= 0) {
                return SCORE_ALIAS_SUBSTRING + primaryBonus - foldedIdx * 2.0 - minOf(term.folded.length, 40) * 1.0
            }
            if (qCompact.length >= 2) {
                val compactIdx = term.compact.indexOf(qCompact)
                if (compactIdx >= 0) {
                    return SCORE_ALIAS_SUBSTRING - 12.0 + primaryBonus - compactIdx * 2.0 - minOf(term.folded.length, 40) * 1.0
                }
            }
        }
        return 0.0
    }

    private fun scoreKeywordTerm(term: IndexedTerm, query: QueryContext): Double {
        val q = query.folded
        val qCompact = query.compact
        val lengthPenalty = minOf(term.folded.length, 30) * 1.0

        if (term.folded == q || (qCompact.isNotEmpty() && term.compact == qCompact)) {
            return SCORE_EXACT_KEYWORD
        }
        if (term.folded.startsWith(q) || (qCompact.length >= 2 && term.compact.startsWith(qCompact))) {
            return SCORE_KEYWORD_PREFIX - lengthPenalty
        }
        if (q.length >= 3) {
            if (query.tokens.size >= 2 && matchesMultiTokenWords(query.tokens, term.words)) {
                return SCORE_KEYWORD_WORD_PREFIX + 15.0 - lengthPenalty
            }
            if (term.words.any { it.startsWith(q) || (qCompact.length >= 3 && it.startsWith(qCompact)) }) {
                return SCORE_KEYWORD_WORD_PREFIX - lengthPenalty
            }
            if (term.folded.contains(q) || (qCompact.length >= 3 && term.compact.contains(qCompact))) {
                return SCORE_OTHER_SUBSTRING - lengthPenalty
            }
        }
        return 0.0
    }

    private fun scoreDisplayTerm(term: IndexedTerm, query: QueryContext): Double {
        val q = query.folded
        val qCompact = query.compact
        if (term.folded == q || (qCompact.isNotEmpty() && term.compact == qCompact)) {
            return SCORE_EXACT_KEYWORD
        }
        if (term.folded.startsWith(q) || (qCompact.length >= 2 && term.compact.startsWith(qCompact))) {
            return SCORE_KEYWORD_PREFIX - minOf(term.folded.length, 30) * 1.0
        }
        if (term.folded.contains(q) || (qCompact.length >= 2 && term.compact.contains(qCompact))) {
            return SCORE_OTHER_SUBSTRING - minOf(term.folded.length, 30) * 1.0
        }
        return 0.0
    }

    private fun matchesMultiTokenWords(queryTokens: List<String>, targetWords: List<String>): Boolean {
        if (queryTokens.size > targetWords.size) return false
        var targetIdx = 0
        for (token in queryTokens) {
            while (targetIdx < targetWords.size && !targetWords[targetIdx].startsWith(token)) {
                targetIdx++
            }
            if (targetIdx >= targetWords.size) return false
            targetIdx++
        }
        return true
    }

    private fun matchesAcronym(qCompact: String, words: List<String>): Boolean {
        if (words.size < qCompact.length) return false
        var wIdx = 0
        for (cIdx in qCompact.indices) {
            val ch = qCompact[cIdx]
            while (wIdx < words.size && (words[wIdx].isEmpty() || words[wIdx][0] != ch)) {
                wIdx++
            }
            if (wIdx >= words.size) return false
            wIdx++
        }
        return true
    }

    private fun subsequenceScore(qCompact: String, term: IndexedTerm): Double {
        val target = term.folded
        if (qCompact.length > target.length) return 0.0
        val firstChar = qCompact[0]
        val maxExtraSpan = qCompact.length + 2
        var best = 0.0

        for (startPos in term.wordStarts) {
            if (startPos >= target.length || target[startPos] != firstChar) continue
            var qIdx = 1
            var prevPos = startPos
            var consecutive = 0
            var boundaryHits = 0
            var pos = startPos + 1

            while (qIdx < qCompact.length && pos < target.length) {
                val ch = target[pos]
                if (ch == qCompact[qIdx]) {
                    if (pos == prevPos + 1) consecutive++
                    if (pos > 0 && isSeparator(target[pos - 1])) boundaryHits++
                    prevPos = pos
                    qIdx++
                }
                pos++
            }

            if (qIdx == qCompact.length) {
                val span = prevPos - startPos + 1
                val extraSpan = span - qCompact.length
                if (extraSpan <= maxExtraSpan) {
                    val candidate = SCORE_SUBSEQUENCE +
                        consecutive * 8.0 +
                        boundaryHits * 12.0 -
                        extraSpan * 6.0 -
                        minOf(target.length, 40) * 0.8
                    if (candidate > best) best = candidate
                }
            }
        }
        return best
    }

    private fun isEditDistanceOne(a: String, b: String): Boolean {
        val lenA = a.length
        val lenB = b.length
        val diff = lenA - lenB
        if (diff < -1 || diff > 1) return false

        if (diff == 0) {
            var i = 0
            while (i < lenA && a[i] == b[i]) i++
            if (i == lenA) return false
            if (i + 1 < lenA && a[i] == b[i + 1] && a[i + 1] == b[i]) {
                var j = i + 2
                while (j < lenA && a[j] == b[j]) j++
                return j == lenA
            }
            var j = i + 1
            while (j < lenA && a[j] == b[j]) j++
            return j == lenA
        }

        val shorter = if (lenA < lenB) a else b
        val longer = if (lenA < lenB) b else a
        var i = 0
        var j = 0
        var skipped = false
        while (i < shorter.length && j < longer.length) {
            if (shorter[i] == longer[j]) {
                i++
                j++
            } else {
                if (skipped) return false
                skipped = true
                j++
            }
        }
        return true
    }

    private fun foldText(text: String): String {
        val lower = text.lowercase()
        var needsNormalize = false
        for (i in lower.indices) {
            if (lower[i].code >= 128) {
                needsNormalize = true
                break
            }
        }
        if (!needsNormalize) return lower
        val normalized = Normalizer.normalize(lower, Normalizer.Form.NFD)
        val out = StringBuilder(normalized.length)
        for (i in normalized.indices) {
            val ch = normalized[i]
            if (Character.getType(ch) != Character.NON_SPACING_MARK.toInt()) {
                out.append(ch)
            }
        }
        return out.toString()
    }

    private fun compactText(text: String): String {
        val out = StringBuilder(text.length)
        for (i in text.indices) {
            val ch = text[i]
            if (!isSeparator(ch) && ch != '\'') {
                out.append(ch)
            }
        }
        return out.toString()
    }

    private fun splitWords(text: String): List<String> {
        val words = ArrayList<String>(4)
        var start = -1
        for (i in text.indices) {
            if (isSeparator(text[i])) {
                if (start >= 0) {
                    words.add(text.substring(start, i))
                    start = -1
                }
            } else if (start < 0) {
                start = i
            }
        }
        if (start >= 0) {
            words.add(text.substring(start))
        }
        return words
    }

    private fun computeWordStarts(text: String): IntArray {
        val starts = ArrayList<Int>(4)
        var prevSep = true
        for (i in text.indices) {
            val sep = isSeparator(text[i])
            if (!sep && prevSep) {
                starts.add(i)
            }
            prevSep = sep
        }
        return IntArray(starts.size) { starts[it] }
    }

    private fun isSeparator(ch: Char): Boolean = ch == '_' || ch == '-' || ch.isWhitespace()

    private val AUTOCOMPLETE_COMPARATOR = compareByDescending<AutocompleteMatch> { it.score }
        .thenBy { it.trigger.length }
        .thenBy { it.trigger.lowercase() }
}
