package cloud.glitchdev.rfu.gui.components.cosmetics

import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.constants.text.EmojiData
import cloud.glitchdev.rfu.constants.text.TextColor
import cloud.glitchdev.rfu.feature.cosmetics.NameStyleFormatter
import cloud.glitchdev.rfu.gui.UIScheme
import cloud.glitchdev.rfu.gui.components.elementa.UIEmoji
import cloud.glitchdev.rfu.model.cosmetics.CosmeticEmojis
import cloud.glitchdev.rfu.model.cosmetics.CosmeticPartFlags
import cloud.glitchdev.rfu.model.cosmetics.NameStyle
import cloud.glitchdev.rfu.utils.User
import cloud.glitchdev.rfu.utils.gui.ColorUtils
import cloud.glitchdev.rfu.utils.gui.ColorUtils.toJavaColor
import gg.essential.elementa.components.UIContainer
import gg.essential.elementa.components.UIRoundedRectangle
import gg.essential.elementa.components.UIText
import gg.essential.elementa.constraints.CenterConstraint
import gg.essential.elementa.constraints.ChildBasedMaxSizeConstraint
import gg.essential.elementa.constraints.ChildBasedSizeConstraint
import gg.essential.elementa.constraints.SiblingConstraint
import gg.essential.elementa.constraints.TextAspectConstraint
import gg.essential.elementa.dsl.childOf
import gg.essential.elementa.dsl.constrain
import gg.essential.elementa.dsl.effect
import gg.essential.elementa.dsl.minus
import gg.essential.elementa.dsl.percent
import gg.essential.elementa.dsl.pixels
import gg.essential.elementa.dsl.toConstraint
import gg.essential.elementa.effects.ScissorEffect
import gg.essential.elementa.renderer.ElementaExtractor
import net.hypixel.data.rank.MonthlyPackageRank
import net.hypixel.data.rank.PackageRank
import net.hypixel.data.rank.PlayerRank
import net.hypixel.modapi.packet.impl.clientbound.ClientboundPlayerInfoPacket
import net.minecraft.network.chat.Component
import java.awt.Color

class UIChatPreview : UIRoundedRectangle(4f) {
    companion object {
        private const val CHAT_SCALE = 0.82f
    }

    private data class StyledChatChar(val ch: Char, val originalColor: Color, val component: UIText)
    private data class ResolvedRank(val tag: String?, val colors: List<Color>, val defaultNameColor: Color)

    private var previewStyle: NameStyle? = null
    private var currentFlags: Int = 0
    private var currentPrefixEmojiId: String? = null
    private var currentSuffixEmojiId: String? = null

    private var playerName: String = "Player"
    private var lastDisplaySignature: String? = null
    private var levelTag: String? = null
    private var levelColors: List<Color> = emptyList()
    private var emblemTag: String? = null
    private var emblemColors: List<Color> = emptyList()
    private var rankTag: String? = null
    private var rankColors: List<Color> = emptyList()
    private var nameFallbackColor: Color = TextColor.GRAY.toJavaColor()
    private var nameOriginalColors: List<Color> = emptyList()

    private val levelChars = mutableListOf<StyledChatChar>()
    private val emblemChars = mutableListOf<StyledChatChar>()
    private val rankChars = mutableListOf<StyledChatChar>()
    private val nameChars = mutableListOf<UIText>()
    private val mentionChars = mutableListOf<UIText>()

    private lateinit var chatRow: UIContainer

    init {
        create()
        refreshPlayerContext(force = true)
    }

    fun refreshPlayerContext(force: Boolean = false) {
        val rawName = runCatching { User.getUsername() }.getOrNull().orEmpty().ifBlank { "Player" }
        val liveDisplay = runCatching { mc.player?.displayName }.getOrNull()
        val playerInfo = User.hypixelPlayerInfo
        val signature = "$rawName|${liveDisplay?.toString().orEmpty()}|${playerInfo?.toString().orEmpty()}"
        if (!force && signature == lastDisplaySignature) return
        lastDisplaySignature = signature

        playerName = rawName
        val parts = NameStyleFormatter.extractPreviewParts(liveDisplay, playerName)

        levelTag = parts?.levelTag
        levelColors = if (parts?.levelTag != null) {
            extractCharColors(parts.levelOriginal, parts.levelTag.length, Color.WHITE)
        } else {
            emptyList()
        }

        val detectedEmblem = parts?.prefixEmblem ?: parts?.suffixEmblem
        emblemTag = detectedEmblem
        emblemColors = when {
            parts?.prefixEmblem != null -> extractCharColors(parts.prefixEmblemOriginal, parts.prefixEmblem.length, Color.WHITE)
            parts?.suffixEmblem != null -> extractCharColors(parts.suffixEmblemOriginal, parts.suffixEmblem.length, Color.WHITE)
            else -> emptyList()
        }

        if (parts?.rankTag != null) {
            rankTag = parts.rankTag
            rankColors = extractCharColors(parts.rankOriginal, parts.rankTag.length, TextColor.AQUAMARINE.toJavaColor())
            nameFallbackColor = Color.WHITE
        } else if (playerInfo != null) {
            val resolved = resolveHypixelRank(playerInfo)
            rankTag = resolved.tag
            rankColors = resolved.colors
            nameFallbackColor = resolved.defaultNameColor
        } else {
            rankTag = null
            rankColors = emptyList()
            nameFallbackColor = TextColor.GRAY.toJavaColor()
        }

        nameOriginalColors = if (parts != null) {
            extractCharColors(parts.nameOriginal, playerName.length, nameFallbackColor)
        } else {
            List(playerName.length) { nameFallbackColor }
        }

        rebuildChatRow()
        rebuildFormatting()
        applyColors(System.currentTimeMillis())
    }

    fun setStyle(style: NameStyle?) {
        val nextFlags = style?.flags ?: 0
        val nextPrefixEmojiId = style?.prefixEmojiId
        val nextSuffixEmojiId = style?.suffixEmojiId

        val emojiChanged = nextPrefixEmojiId != currentPrefixEmojiId ||
            nextSuffixEmojiId != currentSuffixEmojiId
        val formatChanged = nextFlags != currentFlags || (style == null) != (previewStyle == null)

        previewStyle = style
        currentFlags = nextFlags
        currentPrefixEmojiId = nextPrefixEmojiId
        currentSuffixEmojiId = nextSuffixEmojiId

        if (emojiChanged) {
            rebuildChatRow()
            rebuildFormatting()
        } else if (formatChanged) {
            rebuildFormatting()
        }
        applyColors(System.currentTimeMillis())
    }

    private fun create() {
        constrain {
            color = UIScheme.cosmeticsPreviewBorder.toConstraint()
        }

        val inner = UIRoundedRectangle(3f).constrain {
            x = CenterConstraint()
            y = CenterConstraint()
            width = 100.percent() - 2.pixels()
            height = 100.percent() - 2.pixels()
            color = UIScheme.cosmeticsPreviewBg.toConstraint()
        } childOf this effect ScissorEffect()

        chatRow = UIContainer().constrain {
            x = 6.pixels()
            y = CenterConstraint()
            width = ChildBasedSizeConstraint()
            height = ChildBasedMaxSizeConstraint()
        } childOf inner
    }

    private fun rebuildChatRow() {
        if (!::chatRow.isInitialized) return
        chatRow.clearChildren()
        levelChars.clear()
        emblemChars.clear()
        rankChars.clear()
        nameChars.clear()
        mentionChars.clear()

        val currentLevel = levelTag
        if (currentLevel != null) {
            appendTagged(chatRow, currentLevel, levelColors, Color.WHITE, levelChars)
            appendPlain(chatRow, " ", Color.WHITE)
        }
        val currentEmblem = emblemTag
        if (currentEmblem != null) {
            appendTagged(chatRow, currentEmblem, emblemColors, Color.WHITE, emblemChars)
            appendPlain(chatRow, " ", Color.WHITE)
        }
        val currentRank = rankTag
        if (currentRank != null) {
            appendTagged(chatRow, currentRank, rankColors, TextColor.AQUAMARINE.toJavaColor(), rankChars)
            appendPlain(chatRow, " ", Color.WHITE)
        }

        CosmeticEmojis.findById(currentPrefixEmojiId)?.let { emoji ->
            appendEmoji(chatRow, emoji)
            appendPlain(chatRow, " ", Color.WHITE)
        }

        for (i in playerName.indices) {
            val origColor = nameOriginalColors.getOrElse(i) { nameFallbackColor }
            nameChars.add(appendChar(chatRow, playerName[i], origColor))
        }

        CosmeticEmojis.findById(currentSuffixEmojiId)?.let { emoji ->
            appendPlain(chatRow, " ", Color.WHITE)
            appendEmoji(chatRow, emoji)
        }

        appendPlain(chatRow, ": Hello ", UIScheme.cosmeticsChatMessageColor)
        for (ch in playerName) {
            mentionChars.add(appendChar(chatRow, ch, UIScheme.cosmeticsChatMessageColor))
        }
        appendPlain(chatRow, "!", UIScheme.cosmeticsChatMessageColor)
    }

    private fun appendTagged(
        row: UIContainer,
        text: String,
        colors: List<Color>,
        fallback: Color,
        target: MutableList<StyledChatChar>
    ) {
        for (i in text.indices) {
            val ch = text[i]
            val c = colors.getOrElse(i) { fallback }
            target.add(StyledChatChar(ch, c, appendChar(row, ch, c)))
        }
    }

    private fun appendPlain(row: UIContainer, text: String, color: Color) {
        UIText(text).constrain {
            x = if (row.children.isEmpty()) 0.pixels() else SiblingConstraint()
            y = CenterConstraint()
            width = TextAspectConstraint()
            height = (9f * CHAT_SCALE).pixels()
            this.color = color.toConstraint()
        } childOf row
    }

    private fun appendEmoji(row: UIContainer, emoji: EmojiData) {
        if (emoji.font != null) {
            UIEmoji(emoji, CHAT_SCALE, includeSpacing = true).constrain {
                x = if (row.children.isEmpty()) 0.pixels() else SiblingConstraint()
                y = CenterConstraint()
                color = Color.WHITE.toConstraint()
            } childOf row
        } else {
            appendPlain(row, emoji.text, Color.WHITE)
        }
    }

    private fun appendChar(row: UIContainer, ch: Char, color: Color): UIText =
        UIText(ch.toString()).constrain {
            x = if (row.children.isEmpty()) 0.pixels() else SiblingConstraint()
            y = CenterConstraint()
            width = TextAspectConstraint()
            height = (9f * CHAT_SCALE).pixels()
            this.color = color.toConstraint()
        } childOf row

    private fun formatPrefix(bold: Boolean, italic: Boolean): String = buildString {
        if (bold) append("\u00a7l")
        if (italic) append("\u00a7o")
    }

    private fun rebuildFormatting() {
        val style = previewStyle
        for (entry in levelChars) {
            val isBracket = entry.ch == '[' || entry.ch == ']'
            val prefix = when {
                style == null -> ""
                isBracket && style.styleLevelBrackets -> formatPrefix(style.levelBracketsBold, style.levelBracketsItalic)
                !isBracket && style.styleLevelTag -> formatPrefix(style.levelBold, style.levelItalic)
                else -> ""
            }
            entry.component.setText(prefix + entry.ch)
        }

        val emblemPrefix = if (style != null && style.styleEmblem) formatPrefix(style.emblemBold, style.emblemItalic) else ""
        for (entry in emblemChars) entry.component.setText(emblemPrefix + entry.ch)

        for (entry in rankChars) {
            val isPlus = entry.ch == '+'
            val prefix = when {
                style == null -> ""
                isPlus && style.styleRankPlus -> formatPrefix(style.rankPlusBold, style.rankPlusItalic)
                !isPlus && style.styleRankTag -> formatPrefix(style.rankBold, style.rankItalic)
                else -> ""
            }
            entry.component.setText(prefix + entry.ch)
        }

        val namePrefix = if (style != null) formatPrefix(style.bold, style.italic) else ""
        for (i in playerName.indices) {
            nameChars.getOrNull(i)?.setText(namePrefix + playerName[i])
        }

        val mentionPrefix = if (style != null && style.styleMentions) namePrefix else ""
        for (i in playerName.indices) {
            mentionChars.getOrNull(i)?.setText(mentionPrefix + playerName[i])
        }
    }

    private fun applyColors(timeMs: Long) {
        val style = previewStyle
        val nameLen = nameChars.size
        if (style == null) {
            for (entry in levelChars) resetCharColor(entry.component, entry.originalColor)
            for (entry in emblemChars) resetCharColor(entry.component, entry.originalColor)
            for (entry in rankChars) resetCharColor(entry.component, entry.originalColor)
            for (i in 0 until nameLen) {
                val origColor = nameOriginalColors.getOrElse(i) { nameFallbackColor }
                resetCharColor(nameChars[i], origColor)
            }
            for (i in mentionChars.indices) resetCharColor(mentionChars[i], UIScheme.cosmeticsChatMessageColor)
            return
        }

        val levelPart = style.partStyle(CosmeticPartFlags.KEY_LEVEL)
        val bracketPart = style.partStyle(CosmeticPartFlags.KEY_LEVEL_BRACKETS)
        val emblemPart = style.partStyle(CosmeticPartFlags.KEY_EMBLEM)
        val rankPart = style.partStyle(CosmeticPartFlags.KEY_RANK)
        val rankPlusPart = style.partStyle(CosmeticPartFlags.KEY_RANK_PLUS)

        val levelDigits = levelChars.filter { it.ch != '[' && it.ch != ']' }
        val levelBrackets = levelChars.filter { it.ch == '[' || it.ch == ']' }
        val rankBase = rankChars.filter { it.ch != '+' }
        val rankPluses = rankChars.filter { it.ch == '+' }

        var syncTotal = nameLen
        for (entry in levelChars) {
            val isBracket = entry.ch == '[' || entry.ch == ']'
            val sync = if (isBracket) style.styleLevelBrackets && bracketPart == null else style.styleLevelTag && levelPart == null
            if (sync) syncTotal++
        }
        if (style.styleEmblem && emblemPart == null) syncTotal += emblemChars.size
        for (entry in rankChars) {
            val isPlus = entry.ch == '+'
            val sync = if (isPlus) style.styleRankPlus && rankPlusPart == null else style.styleRankTag && rankPart == null
            if (sync) syncTotal++
        }

        var syncPos = 0
        for (entry in levelChars) {
            val isBracket = entry.ch == '[' || entry.ch == ']'
            if (isBracket) {
                if (!style.styleLevelBrackets) resetCharColor(entry.component, entry.originalColor)
                else if (bracketPart == null) applyStyledCharColor(entry.component, style.colorAt(syncPos++, syncTotal, timeMs))
            } else {
                if (!style.styleLevelTag) resetCharColor(entry.component, entry.originalColor)
                else if (levelPart == null) applyStyledCharColor(entry.component, style.colorAt(syncPos++, syncTotal, timeMs))
            }
        }
        for (entry in emblemChars) {
            if (!style.styleEmblem) resetCharColor(entry.component, entry.originalColor)
            else if (emblemPart == null) applyStyledCharColor(entry.component, style.colorAt(syncPos++, syncTotal, timeMs))
        }
        for (entry in rankChars) {
            val isPlus = entry.ch == '+'
            if (isPlus) {
                if (!style.styleRankPlus) resetCharColor(entry.component, entry.originalColor)
                else if (rankPlusPart == null) applyStyledCharColor(entry.component, style.colorAt(syncPos++, syncTotal, timeMs))
            } else {
                if (!style.styleRankTag) resetCharColor(entry.component, entry.originalColor)
                else if (rankPart == null) applyStyledCharColor(entry.component, style.colorAt(syncPos++, syncTotal, timeMs))
            }
        }
        for (i in 0 until nameLen) {
            applyStyledCharColor(nameChars[i], style.colorAt(syncPos++, syncTotal, timeMs))
        }

        if (style.styleLevelTag && levelPart != null) {
            levelDigits.forEachIndexed { idx, e -> applyStyledCharColor(e.component, levelPart.colorAt(idx, levelDigits.size, timeMs)) }
        }
        if (style.styleLevelBrackets && bracketPart != null) {
            levelBrackets.forEachIndexed { idx, e -> applyStyledCharColor(e.component, bracketPart.colorAt(idx, levelBrackets.size, timeMs)) }
        }
        if (style.styleEmblem && emblemPart != null) {
            emblemChars.forEachIndexed { idx, e -> applyStyledCharColor(e.component, emblemPart.colorAt(idx, emblemChars.size, timeMs)) }
        }
        if (style.styleRankTag && rankPart != null) {
            rankBase.forEachIndexed { idx, e -> applyStyledCharColor(e.component, rankPart.colorAt(idx, rankBase.size, timeMs)) }
        }
        if (style.styleRankPlus && rankPlusPart != null) {
            rankPluses.forEachIndexed { idx, e -> applyStyledCharColor(e.component, rankPlusPart.colorAt(idx, rankPluses.size, timeMs)) }
        }

        val mentionLen = mentionChars.size
        if (style.styleMentions) {
            for (i in 0 until mentionLen) {
                applyStyledCharColor(mentionChars[i], style.colorAt(i, mentionLen, timeMs))
            }
        } else {
            for (i in 0 until mentionLen) {
                resetCharColor(mentionChars[i], UIScheme.cosmeticsChatMessageColor)
            }
        }
    }

    private fun applyStyledCharColor(component: UIText, rgb: Int) {
        component.setColor(Color(rgb).toConstraint())
    }

    private fun resetCharColor(component: UIText, color: Color) {
        component.setColor(color.toConstraint())
    }

    override fun extractComponent(extractor: ElementaExtractor) {
        if (previewStyle?.isAnimated == true) {
            applyColors(System.currentTimeMillis())
        }
        super.extractComponent(extractor)
    }

    private fun extractCharColors(component: Component, expectedLen: Int, fallback: Color): List<Color> {
        val colors = ArrayList<Color>(expectedLen)
        component.visualOrderText.accept { _, style, _ ->
            val rgb = style.color?.value
            colors.add(if (rgb != null) Color(rgb) else fallback)
            true
        }
        return colors
    }

    @Suppress("DEPRECATION")
    private fun resolveHypixelRank(info: ClientboundPlayerInfoPacket): ResolvedRank {
        val rankAqua = TextColor.AQUAMARINE.toJavaColor()
        val rankRed = TextColor.LIGHT_RED.toJavaColor()
        val rankGold = TextColor.GOLD.toJavaColor()
        val rankGreen = TextColor.LIGHT_GREEN.toJavaColor()
        val rankDarkGreen = TextColor.DARK_GREEN.toJavaColor()
        val rankGray = TextColor.GRAY.toJavaColor()

        val customPrefix = info.prefix.orElse(null)?.trim()?.takeIf { it.isNotEmpty() }
        if (customPrefix != null) {
            val [plain, colors] = parseLegacyText(customPrefix, rankRed)
            val fallbackName = colors.firstOrNull() ?: rankRed
            return ResolvedRank(plain, colors, fallbackName)
        }

        return when (info.playerRank) {
            PlayerRank.ADMIN -> {
                val tag = "[ADMIN]"
                ResolvedRank(tag, List(tag.length) { rankRed }, rankRed)
            }
            PlayerRank.STAFF -> {
                val tag = "[GM]"
                ResolvedRank(tag, List(tag.length) { rankDarkGreen }, rankDarkGreen)
            }
            PlayerRank.YOUTUBER -> {
                val tag = "[YOUTUBE]"
                val colors = tag.map { if (it == '[' || it == ']') rankRed else Color.WHITE }
                ResolvedRank(tag, colors, rankRed)
            }
            else -> when {
                info.monthlyPackageRank == MonthlyPackageRank.SUPERSTAR -> {
                    val tag = "[MVP++]"
                    val colors = tag.map { if (it == '+') rankRed else rankGold }
                    ResolvedRank(tag, colors, rankGold)
                }
                info.packageRank == PackageRank.MVP_PLUS -> {
                    val tag = "[MVP+]"
                    val colors = tag.map { if (it == '+') rankRed else rankAqua }
                    ResolvedRank(tag, colors, rankAqua)
                }
                info.packageRank == PackageRank.MVP -> {
                    val tag = "[MVP]"
                    ResolvedRank(tag, List(tag.length) { rankAqua }, rankAqua)
                }
                info.packageRank == PackageRank.VIP_PLUS -> {
                    val tag = "[VIP+]"
                    val colors = tag.map { if (it == '+') rankGold else rankGreen }
                    ResolvedRank(tag, colors, rankGreen)
                }
                info.packageRank == PackageRank.VIP -> {
                    val tag = "[VIP]"
                    ResolvedRank(tag, List(tag.length) { rankGreen }, rankGreen)
                }
                else -> ResolvedRank(null, emptyList(), rankGray)
            }
        }
    }

    private fun parseLegacyText(input: String, defaultColor: Color): Pair<String, List<Color>> {
        val plain = StringBuilder(input.length)
        val colors = ArrayList<Color>(input.length)
        var currentColor = defaultColor
        var i = 0
        while (i < input.length) {
            val ch = input[i]
            if (ch == '\u00a7' && i + 1 < input.length) {
                val code = input[i + 1].lowercaseChar()
                if (code == 'r') {
                    currentColor = defaultColor
                } else {
                    ColorUtils.fromLegacyCode(code)?.let { currentColor = it }
                }
                i += 2
                continue
            }
            plain.append(ch)
            colors.add(currentColor)
            i++
        }
        return plain.toString() to colors
    }
}