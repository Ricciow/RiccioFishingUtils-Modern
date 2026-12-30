package cloud.glitchdev.rfu.feature.other

import cloud.glitchdev.rfu.config.categories.OtherSettings
import com.mojang.brigadier.context.StringRange
import com.mojang.brigadier.suggestion.Suggestions
import java.util.concurrent.CompletableFuture

object EmojiAutocomplete {
    private const val MAX_SUGGESTIONS = 25

    @JvmStatic
    fun getEmojiSuggestions(input: String, cursorPosition: Int): CompletableFuture<Suggestions>? {
        if (!OtherSettings.emojis) return null

        val clampedCursor = cursorPosition.coerceIn(0, input.length)
        val openColon = findActiveEmojiColon(input, clampedCursor) ?: return null
        val query = input.substring(openColon + 1, clampedCursor)
        if (query.length < OtherSettings.requiredChars) return null

        val matches = EmojiSearch.searchAutocomplete(query, limit = MAX_SUGGESTIONS)
        if (matches.isEmpty()) return null

        val range = StringRange.between(openColon, clampedCursor)
        val suggestionsList = matches.map { match ->
            EmojiSuggestion(range, match.trigger, match.emoji, match.matchedKeyword)
        }

        return CompletableFuture.completedFuture(Suggestions(range, suggestionsList))
    }

    /**
     * Finds the opening ':' of an unclosed emoji trigger ending at [cursor],
     * supporting punctuation prefixes (e.g. `(:sm`) and adjacent emojis (e.g. `:fire::sm`)
     * while ignoring mid-word colons like `12:30` or `http://`.
     */
    internal fun findActiveEmojiColon(input: String, cursor: Int): Int? {
        if (cursor <= 0) return null
        var wordStart = cursor
        while (wordStart > 0 && !input[wordStart - 1].isWhitespace()) {
            wordStart--
        }

        var openColon = -1
        for (i in wordStart until cursor) {
            if (input[i] != ':') continue
            if (openColon == -1) {
                if (i == wordStart || !input[i - 1].isLetterOrDigit()) {
                    openColon = i
                }
            } else {
                // Either closes a `:token:` pair or cancels on double-colon `::`
                openColon = -1
            }
        }
        return openColon.takeIf { it >= 0 }
    }
}