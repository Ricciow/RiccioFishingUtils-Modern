package cloud.glitchdev.rfu.feature.other

import cloud.glitchdev.rfu.constants.text.Emoji
import cloud.glitchdev.rfu.constants.text.EmojiData
import com.mojang.brigadier.context.StringRange
import com.mojang.brigadier.suggestion.Suggestion
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component

class EmojiSuggestion(
    range: StringRange,
    val trigger: String,
    val emojiData: EmojiData,
    matchedKeyword: String? = null,
) : Suggestion(range, trigger, buildTooltip(emojiData, matchedKeyword)) {
    val emoji: String = emojiData.text

    // This weird thing is to prevent it from being replaced by the feature, leading it to having the background of the wrong size
    val displayText: String = "$emoji §r:§r${trigger.drop(1)}"

    private companion object {
        fun buildTooltip(emoji: EmojiData, matchedKeyword: String?): Component {
            val tooltip = Component.literal(emoji.displayName).withStyle(ChatFormatting.YELLOW)
            val categoryName = Emoji.formatDisplayName(emoji.category)
            if (!matchedKeyword.isNullOrBlank() &&
                !matchedKeyword.equals(emoji.displayName, ignoreCase = true) &&
                !matchedKeyword.equals(emoji.category, ignoreCase = true) &&
                !matchedKeyword.equals(categoryName, ignoreCase = true)
            ) {
                tooltip.append(Component.literal(" • $matchedKeyword").withStyle(ChatFormatting.AQUA))
            }
            tooltip.append(Component.literal(" ($categoryName)").withStyle(ChatFormatting.GRAY))
            return tooltip
        }
    }
}
