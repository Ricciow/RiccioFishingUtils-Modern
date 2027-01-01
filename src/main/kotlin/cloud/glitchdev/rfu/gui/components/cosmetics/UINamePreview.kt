package cloud.glitchdev.rfu.gui.components.cosmetics

import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.constants.text.EmojiData
import cloud.glitchdev.rfu.feature.cosmetics.NameStyleFormatter
import cloud.glitchdev.rfu.gui.UIScheme
import cloud.glitchdev.rfu.gui.components.elementa.UIEmoji
import cloud.glitchdev.rfu.gui.components.elementa.UIEntityModel
import cloud.glitchdev.rfu.model.cosmetics.CosmeticEmojis
import cloud.glitchdev.rfu.model.cosmetics.CosmeticPartFlags
import cloud.glitchdev.rfu.model.cosmetics.NameStyle
import cloud.glitchdev.rfu.utils.User
import cloud.glitchdev.rfu.utils.gui.ColorUtils
import gg.essential.elementa.components.UIContainer
import gg.essential.elementa.components.UIRoundedRectangle
import gg.essential.elementa.components.UIText
import gg.essential.elementa.constraints.CenterConstraint
import gg.essential.elementa.constraints.ChildBasedMaxSizeConstraint
import gg.essential.elementa.constraints.ChildBasedSizeConstraint
import gg.essential.elementa.constraints.FillConstraint
import gg.essential.elementa.constraints.SiblingConstraint
import gg.essential.elementa.constraints.TextAspectConstraint
import gg.essential.elementa.dsl.childOf
import gg.essential.elementa.dsl.constrain
import gg.essential.elementa.dsl.effect
import gg.essential.elementa.dsl.max
import gg.essential.elementa.dsl.minus
import gg.essential.elementa.dsl.percent
import gg.essential.elementa.dsl.pixels
import gg.essential.elementa.dsl.plus
import gg.essential.elementa.dsl.toConstraint
import gg.essential.elementa.effects.ScissorEffect
import gg.essential.elementa.renderer.ElementaExtractor
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.Style
import java.awt.Color

class UINamePreview(private val showPlayerModel: Boolean = true) : UIRoundedRectangle(5f) {
    companion object {
        private const val PREVIEW_SCALE = 1.05f
    }

    private data class StyledPreviewChar(val ch: Char, val originalColor: Color, val component: UIText)

    private var previewStyle: NameStyle? = null
    private var currentFlags: Int = 0
    private var currentPrefixEmojiId: String? = null
    private var currentSuffixEmojiId: String? = null

    private var playerName: String = "Player"
    private var lastDisplaySignature: String? = null
    private var beforeLevelText: String = ""
    private var levelTag: String? = null
    private var levelOriginalColors: List<Color> = emptyList()
    private var betweenLevelAndPrefixEmblemText: String = ""
    private var prefixEmblem: String? = null
    private var prefixEmblemOriginalColors: List<Color> = emptyList()
    private var betweenPrefixEmblemAndRankText: String = ""
    private var rankTag: String? = null
    private var rankOriginalColors: List<Color> = emptyList()
    private var betweenRankAndNameText: String = ""
    private var betweenNameAndSuffixEmblemText: String = ""
    private var suffixEmblem: String? = null
    private var suffixEmblemOriginalColors: List<Color> = emptyList()
    private var suffixText: String = ""
    private var nameOriginalColors: List<Color> = emptyList()

    private val levelChars = mutableListOf<StyledPreviewChar>()
    private val prefixEmblemChars = mutableListOf<StyledPreviewChar>()
    private val rankChars = mutableListOf<StyledPreviewChar>()
    private val nameChars = mutableListOf<UIText>()
    private val suffixEmblemChars = mutableListOf<StyledPreviewChar>()

    private lateinit var nameRow: UIContainer
    private lateinit var subtitleText: UIText

    init {
        create()
        refreshPlayerContext(force = true)
    }

    fun refreshPlayerContext(force: Boolean = false) {
        val rawName = runCatching { User.getUsername() }.getOrNull().orEmpty().ifBlank { "Player" }
        val liveDisplay = runCatching { mc.player?.displayName }.getOrNull()
        val signature = "$rawName|${liveDisplay?.toString().orEmpty()}"
        if (!force && signature == lastDisplaySignature) return
        lastDisplaySignature = signature

        playerName = rawName
        val parts = NameStyleFormatter.extractPreviewParts(liveDisplay, playerName)
        if (parts != null) {
            beforeLevelText = componentToLegacy(parts.beforeLevel)
            levelTag = parts.levelTag
            levelOriginalColors = if (parts.levelTag != null) {
                extractCharColors(parts.levelOriginal, parts.levelTag.length, Color.WHITE)
            } else emptyList()
            betweenLevelAndPrefixEmblemText = componentToLegacy(parts.betweenLevelAndPrefixEmblem)
            prefixEmblem = parts.prefixEmblem
            prefixEmblemOriginalColors = if (parts.prefixEmblem != null) {
                extractCharColors(parts.prefixEmblemOriginal, parts.prefixEmblem.length, Color.WHITE)
            } else emptyList()
            betweenPrefixEmblemAndRankText = componentToLegacy(parts.betweenPrefixEmblemAndRank)
            rankTag = parts.rankTag
            rankOriginalColors = if (parts.rankTag != null) {
                extractCharColors(parts.rankOriginal, parts.rankTag.length, Color.WHITE)
            } else emptyList()
            betweenRankAndNameText = componentToLegacy(parts.betweenRankAndName)
            betweenNameAndSuffixEmblemText = componentToLegacy(parts.betweenNameAndSuffixEmblem)
            suffixEmblem = parts.suffixEmblem
            suffixEmblemOriginalColors = if (parts.suffixEmblem != null) {
                extractCharColors(parts.suffixEmblemOriginal, parts.suffixEmblem.length, Color.WHITE)
            } else emptyList()
            suffixText = componentToLegacy(parts.suffix)
            nameOriginalColors = extractCharColors(parts.nameOriginal, playerName.length, Color.WHITE)
        } else {
            beforeLevelText = ""
            levelTag = null
            levelOriginalColors = emptyList()
            betweenLevelAndPrefixEmblemText = ""
            prefixEmblem = null
            prefixEmblemOriginalColors = emptyList()
            betweenPrefixEmblemAndRankText = ""
            rankTag = null
            rankOriginalColors = emptyList()
            betweenRankAndNameText = ""
            betweenNameAndSuffixEmblemText = ""
            suffixEmblem = null
            suffixEmblemOriginalColors = emptyList()
            suffixText = ""
            nameOriginalColors = List(playerName.length) { Color.WHITE }
        }

        rebuildNameRow()
        rebuildCharFormatting()
        applyColors(System.currentTimeMillis())
    }

    fun setStyle(style: NameStyle?, caption: String = "") {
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
            rebuildNameRow()
            rebuildCharFormatting()
        } else if (formatChanged) {
            rebuildCharFormatting()
        }
        if (::subtitleText.isInitialized) {
            subtitleText.setText(caption)
        }
        applyColors(System.currentTimeMillis())
    }

    private fun create() {
        constrain {
            color = UIScheme.cosmeticsPreviewBorder.toConstraint()
        }

        val inner = UIRoundedRectangle(4f).constrain {
            x = CenterConstraint()
            y = CenterConstraint()
            width = 100.percent() - 2.pixels()
            height = 100.percent() - 2.pixels()
            color = UIScheme.cosmeticsPreviewBg.toConstraint()
        } childOf this
        if (!showPlayerModel) inner effect ScissorEffect()

        val tagPill = UIRoundedRectangle(2f).constrain {
            x = if (showPlayerModel) CenterConstraint() else 2.pixels()
            y = if (showPlayerModel) 6.pixels() else CenterConstraint()
            width = ChildBasedSizeConstraint() + 10.pixels()
            height = ChildBasedMaxSizeConstraint() + 6.pixels()
            color = UIScheme.darkBackground.toConstraint()
        } childOf inner

        nameRow = UIContainer().constrain {
            x = CenterConstraint()
            y = CenterConstraint()
            width = ChildBasedSizeConstraint()
            height = ChildBasedMaxSizeConstraint()
        } childOf tagPill

        if (!showPlayerModel) return

        UIEntityModel({ mc.player }).constrain {
            x = 4.pixels()
            y = SiblingConstraint(2f)
            width = 100.percent() - 8.pixels()
            height = max(24.pixels(), FillConstraint() - 16.pixels())
        } childOf inner

        subtitleText = UIText("Default").constrain {
            x = CenterConstraint()
            y = 4.pixels(alignOpposite = true)
            width = TextAspectConstraint()
            height = (9f * 0.75f).pixels()
            color = UIScheme.secondaryTextColor.toConstraint()
        } childOf inner
    }

    private fun rebuildNameRow() {
        if (!::nameRow.isInitialized) return
        nameRow.clearChildren()
        levelChars.clear()
        prefixEmblemChars.clear()
        rankChars.clear()
        nameChars.clear()
        suffixEmblemChars.clear()

        if (beforeLevelText.isNotEmpty()) appendStaticText(nameRow, beforeLevelText)
        appendTaggedChars(nameRow, levelTag, levelOriginalColors, Color.WHITE, levelChars)
        if (betweenLevelAndPrefixEmblemText.isNotEmpty()) appendStaticText(nameRow, betweenLevelAndPrefixEmblemText)
        appendTaggedChars(nameRow, prefixEmblem, prefixEmblemOriginalColors, Color.WHITE, prefixEmblemChars)
        if (betweenPrefixEmblemAndRankText.isNotEmpty()) appendStaticText(nameRow, betweenPrefixEmblemAndRankText)
        appendTaggedChars(nameRow, rankTag, rankOriginalColors, Color.WHITE, rankChars)
        if (betweenRankAndNameText.isNotEmpty()) appendStaticText(nameRow, betweenRankAndNameText)
        CosmeticEmojis.findById(currentPrefixEmojiId)?.let { emoji ->
            appendEmoji(nameRow, emoji)
            appendStaticText(nameRow, " ")
        }
        for (i in playerName.indices) {
            val origColor = nameOriginalColors.getOrElse(i) { Color.WHITE }
            nameChars.add(appendCharText(nameRow, playerName[i], origColor))
        }
        CosmeticEmojis.findById(currentSuffixEmojiId)?.let { emoji ->
            appendStaticText(nameRow, " ")
            appendEmoji(nameRow, emoji)
        }
        if (betweenNameAndSuffixEmblemText.isNotEmpty()) appendStaticText(nameRow, betweenNameAndSuffixEmblemText)
        appendTaggedChars(nameRow, suffixEmblem, suffixEmblemOriginalColors, Color.WHITE, suffixEmblemChars)
        if (suffixText.isNotEmpty()) appendStaticText(nameRow, suffixText)
    }

    private fun appendTaggedChars(
        row: UIContainer,
        text: String?,
        originalColors: List<Color>,
        fallbackColor: Color,
        target: MutableList<StyledPreviewChar>
    ) {
        if (text == null) return
        for (i in text.indices) {
            val ch = text[i]
            val origColor = originalColors.getOrElse(i) { fallbackColor }
            target.add(StyledPreviewChar(ch, origColor, appendCharText(row, ch, origColor)))
        }
    }

    private fun appendStaticText(row: UIContainer, text: String) {
        UIText(text).constrain {
            x = if (row.children.isEmpty()) 0.pixels() else SiblingConstraint()
            y = CenterConstraint()
            width = TextAspectConstraint()
            height = (9f * PREVIEW_SCALE).pixels()
            color = Color.WHITE.toConstraint()
        } childOf row
    }

    private fun appendEmoji(row: UIContainer, emoji: EmojiData) {
        if (emoji.font != null) {
            UIEmoji(emoji, PREVIEW_SCALE, includeSpacing = true).constrain {
                x = if (row.children.isEmpty()) 0.pixels() else SiblingConstraint()
                y = CenterConstraint()
                color = Color.WHITE.toConstraint()
            } childOf row
        } else {
            appendStaticText(row, emoji.text)
        }
    }

    private fun appendCharText(row: UIContainer, ch: Char, initialColor: Color): UIText =
        UIText(ch.toString()).constrain {
            x = if (row.children.isEmpty()) 0.pixels() else SiblingConstraint()
            y = CenterConstraint()
            width = TextAspectConstraint()
            height = (9f * PREVIEW_SCALE).pixels()
            color = initialColor.toConstraint()
        } childOf row

    private fun formatPrefix(bold: Boolean, italic: Boolean): String = buildString {
        if (bold) append("\u00a7l")
        if (italic) append("\u00a7o")
    }

    private fun rebuildCharFormatting() {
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
        for (entry in prefixEmblemChars) entry.component.setText(emblemPrefix + entry.ch)
        for (entry in suffixEmblemChars) entry.component.setText(emblemPrefix + entry.ch)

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
    }

    private fun applyColors(timeMs: Long) {
        val style = previewStyle
        val nameLen = nameChars.size
        if (style == null) {
            for (entry in levelChars) resetCharColor(entry.component, entry.originalColor)
            for (entry in prefixEmblemChars) resetCharColor(entry.component, entry.originalColor)
            for (entry in rankChars) resetCharColor(entry.component, entry.originalColor)
            for (entry in suffixEmblemChars) resetCharColor(entry.component, entry.originalColor)
            for (i in 0 until nameLen) {
                val origColor = nameOriginalColors.getOrElse(i) { Color.WHITE }
                resetCharColor(nameChars[i], origColor)
            }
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
        val allEmblems = prefixEmblemChars + suffixEmblemChars

        var syncTotal = nameLen
        for (entry in levelChars) {
            val isBracket = entry.ch == '[' || entry.ch == ']'
            val sync = if (isBracket) style.styleLevelBrackets && bracketPart == null else style.styleLevelTag && levelPart == null
            if (sync) syncTotal++
        }
        if (style.styleEmblem && emblemPart == null) syncTotal += allEmblems.size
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
        for (entry in prefixEmblemChars) {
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
        for (entry in suffixEmblemChars) {
            if (!style.styleEmblem) resetCharColor(entry.component, entry.originalColor)
            else if (emblemPart == null) applyStyledCharColor(entry.component, style.colorAt(syncPos++, syncTotal, timeMs))
        }

        if (style.styleLevelTag && levelPart != null) {
            levelDigits.forEachIndexed { idx, e -> applyStyledCharColor(e.component, levelPart.colorAt(idx, levelDigits.size, timeMs)) }
        }
        if (style.styleLevelBrackets && bracketPart != null) {
            levelBrackets.forEachIndexed { idx, e -> applyStyledCharColor(e.component, bracketPart.colorAt(idx, levelBrackets.size, timeMs)) }
        }
        if (style.styleEmblem && emblemPart != null) {
            allEmblems.forEachIndexed { idx, e -> applyStyledCharColor(e.component, emblemPart.colorAt(idx, allEmblems.size, timeMs)) }
        }
        if (style.styleRankTag && rankPart != null) {
            rankBase.forEachIndexed { idx, e -> applyStyledCharColor(e.component, rankPart.colorAt(idx, rankBase.size, timeMs)) }
        }
        if (style.styleRankPlus && rankPlusPart != null) {
            rankPluses.forEachIndexed { idx, e -> applyStyledCharColor(e.component, rankPlusPart.colorAt(idx, rankPluses.size, timeMs)) }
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

    private fun componentToLegacy(component: Component): String {
        val out = StringBuilder()
        var lastCode: String? = null
        component.visualOrderText.accept { _, resolvedStyle, codePoint ->
            val code = styleToLegacyCode(resolvedStyle)
            if (code != lastCode) {
                out.append(code)
                lastCode = code
            }
            if (Character.isBmpCodePoint(codePoint)) {
                out.append(codePoint.toChar())
            } else {
                out.append(Character.toChars(codePoint).contentToString())
            }
            true
        }
        return out.toString()
    }

    private fun styleToLegacyCode(style: Style): String {
        val colorCode = ColorUtils.nearestLegacyCode(style.color?.value)
        return buildString {
            append("\u00a7r")
            if (colorCode != null) {
                append('\u00a7').append(colorCode)
            }
            if (style.isBold) append("\u00a7l")
            if (style.isItalic) append("\u00a7o")
            if (style.isUnderlined) append("\u00a7n")
            if (style.isStrikethrough) append("\u00a7m")
        }
    }
}
