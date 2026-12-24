package cloud.glitchdev.rfu.gui.components.cosmetics

import cloud.glitchdev.rfu.config.categories.OtherSettings
import cloud.glitchdev.rfu.constants.text.EmojiData
import cloud.glitchdev.rfu.feature.cosmetics.CosmeticsManager
import cloud.glitchdev.rfu.gui.components.elementa.UIEmoji
import cloud.glitchdev.rfu.model.cosmetics.CosmeticEmojis
import cloud.glitchdev.rfu.model.cosmetics.NameStyle
import gg.essential.elementa.components.UIContainer
import gg.essential.elementa.components.UIText
import gg.essential.elementa.constraints.CenterConstraint
import gg.essential.elementa.constraints.ChildBasedSizeConstraint
import gg.essential.elementa.constraints.SiblingConstraint
import gg.essential.elementa.constraints.TextAspectConstraint
import gg.essential.elementa.dsl.childOf
import gg.essential.elementa.dsl.constrain
import gg.essential.elementa.dsl.pixels
import gg.essential.elementa.dsl.toConstraint
import gg.essential.elementa.renderer.ElementaExtractor
import java.awt.Color

class UICosmeticUsername(
    private val username: String,
    private val scale: Float,
    private val defaultColor: Color
) : UIContainer() {
    private var appliedVersion: Long = Long.MIN_VALUE
    private var appliedEnabled: Boolean = false
    private var appliedEmojis: Boolean = false
    private var appliedBrighten: Boolean = false
    private var appliedMinLuminance: Int = -1
    private var currentStyle: NameStyle? = null
    private val nameChars = mutableListOf<UIText>()

    init {
        constrain {
            width = ChildBasedSizeConstraint()
            height = (9f * scale).pixels()
        }
        syncIfNeeded()
    }

    private fun syncIfNeeded() {
        val version = CosmeticsManager.currentCatalogVersion
        val enabled = OtherSettings.cosmeticsEnabled
        val showEmojis = OtherSettings.cosmeticsNameEmojis
        val brighten = OtherSettings.cosmeticsBrightenDarkNames
        val minLum = OtherSettings.cosmeticsMinLuminance

        if (version == appliedVersion &&
            enabled == appliedEnabled &&
            showEmojis == appliedEmojis &&
            brighten == appliedBrighten &&
            minLum == appliedMinLuminance
        ) {
            return
        }

        val nextStyle = if (enabled) CosmeticsManager.getStyleByUsername(username) else null
        val structureChanged = version != appliedVersion ||
            enabled != appliedEnabled ||
            showEmojis != appliedEmojis ||
            nextStyle != currentStyle

        appliedVersion = version
        appliedEnabled = enabled
        appliedEmojis = showEmojis
        appliedBrighten = brighten
        appliedMinLuminance = minLum
        currentStyle = nextStyle

        if (structureChanged) {
            rebuild(nextStyle, showEmojis)
        }
        if (nextStyle != null) {
            applyColors(System.currentTimeMillis())
        }
    }

    private fun rebuild(style: NameStyle?, showEmojis: Boolean) {
        clearChildren()
        nameChars.clear()

        if (style == null) {
            UIText(username).constrain {
                x = 0.pixels()
                y = CenterConstraint()
                width = TextAspectConstraint()
                height = (9f * scale).pixels()
                color = defaultColor.toConstraint()
            } childOf this
            return
        }

        if (showEmojis) {
            CosmeticEmojis.findById(style.prefixEmojiId)?.let { emoji ->
                appendEmoji(emoji)
                appendSpacer()
            }
        }

        val formatPrefix = buildString {
            if (style.bold) append("\u00a7l")
            if (style.italic) append("\u00a7o")
        }

        for (ch in username) {
            val charText = UIText(formatPrefix + ch).constrain {
                x = if (children.isEmpty()) 0.pixels() else SiblingConstraint()
                y = CenterConstraint()
                width = TextAspectConstraint()
                height = (9f * scale).pixels()
                color = defaultColor.toConstraint()
            } childOf this
            nameChars.add(charText)
        }

        if (showEmojis) {
            CosmeticEmojis.findById(style.suffixEmojiId)?.let { emoji ->
                appendSpacer()
                appendEmoji(emoji)
            }
        }
    }

    private fun appendSpacer() {
        UIText(" ").constrain {
            x = if (children.isEmpty()) 0.pixels() else SiblingConstraint()
            y = CenterConstraint()
            width = TextAspectConstraint()
            height = (9f * scale).pixels()
            color = defaultColor.toConstraint()
        } childOf this
    }

    private fun appendEmoji(emoji: EmojiData) {
        if (emoji.font != null) {
            UIEmoji(emoji, scale, includeSpacing = true).constrain {
                x = if (children.isEmpty()) 0.pixels() else SiblingConstraint()
                y = CenterConstraint()
                color = Color.WHITE.toConstraint()
            } childOf this
        } else {
            UIText(emoji.text).constrain {
                x = if (children.isEmpty()) 0.pixels() else SiblingConstraint()
                y = CenterConstraint()
                width = TextAspectConstraint()
                height = (9f * scale).pixels()
                color = Color.WHITE.toConstraint()
            } childOf this
        }
    }

    private fun applyColors(timeMs: Long) {
        val style = currentStyle ?: return
        val totalLen = nameChars.size
        if (totalLen <= 0) return

        val minLuminance = if (appliedBrighten) appliedMinLuminance / 100f else 0f
        for (i in 0 until totalLen) {
            val rgb = style.colorAt(i, totalLen, timeMs, minLuminance)
            nameChars[i].setColor(Color(rgb).toConstraint())
        }
    }

    override fun extractComponent(extractor: ElementaExtractor) {
        syncIfNeeded()
        if (currentStyle?.isAnimated == true) {
            applyColors(System.currentTimeMillis())
        }
        super.extractComponent(extractor)
    }
}