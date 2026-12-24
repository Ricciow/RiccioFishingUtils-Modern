package cloud.glitchdev.rfu.gui.components.cosmetics

import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.constants.text.Emoji
import cloud.glitchdev.rfu.constants.text.EmojiData
import cloud.glitchdev.rfu.constants.text.EmojiSpriteMetrics
import cloud.glitchdev.rfu.gui.UIScheme
import cloud.glitchdev.rfu.gui.components.UIButton
import cloud.glitchdev.rfu.gui.components.colors
import cloud.glitchdev.rfu.gui.components.elementa.UIEmoji
import cloud.glitchdev.rfu.gui.components.elementa.UIVanillaTooltip
import cloud.glitchdev.rfu.gui.components.textinput.UIDecoratedTextInput
import cloud.glitchdev.rfu.utils.gui.isHidden
import cloud.glitchdev.rfu.utils.gui.setHidden
import gg.essential.elementa.components.ScrollComponent
import gg.essential.elementa.components.UIContainer
import gg.essential.elementa.components.UIRoundedRectangle
import gg.essential.elementa.components.UIText
import gg.essential.elementa.constraints.CenterConstraint
import gg.essential.elementa.constraints.TextAspectConstraint
import gg.essential.elementa.dsl.childOf
import gg.essential.elementa.dsl.constrain
import gg.essential.elementa.dsl.effect
import gg.essential.elementa.dsl.max
import gg.essential.elementa.dsl.minus
import gg.essential.elementa.dsl.percent
import gg.essential.elementa.dsl.pixels
import gg.essential.elementa.dsl.toConstraint
import gg.essential.elementa.effects.ScissorEffect
import gg.essential.elementa.renderer.ElementaExtractor
import net.minecraft.ChatFormatting
import net.minecraft.network.chat.Component
import java.awt.Color
import kotlin.math.ceil
import kotlin.math.floor

class UIEmojiPickerOverlay : UIRoundedRectangle(4f) {
    companion object {
        private const val TILE_SIZE = 22f
        private const val TILE_GAP = 3f
        private const val ROW_STRIDE = TILE_SIZE + TILE_GAP
        private const val BUFFER_ROWS = 2
    }

    private var onSelectCallback: ((String?) -> Unit)? = null
    private var selectedEmojiId: String? = null
    private var availableCatalog: List<EmojiData> = emptyList()
    private var lockedBadges: Map<String, String> = emptyMap()
    private var displayedItems: List<EmojiData?> = emptyList()
    private var currentColumns: Int = 0
    private val renderedRows = HashMap<Int, UIContainer>()

    private lateinit var titleText: UIText
    private lateinit var searchInput: UIDecoratedTextInput
    private lateinit var statusText: UIText
    private lateinit var emojiGrid: ScrollComponent
    private lateinit var contentSpacer: UIContainer

    init {
        create()
    }

    fun open(
        title: String,
        currentEmojiId: String?,
        emojis: List<EmojiData>,
        lockedBadges: Map<String, String> = emptyMap(),
        onSelect: (String?) -> Unit
    ) {
        onSelectCallback = onSelect
        selectedEmojiId = currentEmojiId
        availableCatalog = emojis
        this.lockedBadges = lockedBadges
        titleText.setText(title)
        searchInput.setText("")
        setHidden(false)
        applyFilter("")
    }

    fun close() {
        if (::searchInput.isInitialized && searchInput.isFocused) {
            searchInput.textInput.releaseWindowFocus()
        }
        clearRenderedRows()
        onSelectCallback = null
        setHidden(true)
    }

    override fun extractComponent(extractor: ElementaExtractor) {
        if (!isHidden() && ::emojiGrid.isInitialized) {
            updateVisibleRows()
        }
        super.extractComponent(extractor)
    }

    private fun create() {
        constrain {
            x = 0.pixels()
            y = 0.pixels()
            width = 100.percent()
            height = 100.percent()
            color = UIScheme.cosmeticsEmojiOverlayBg.toConstraint()
        }

        onMouseClick { event -> event.stopPropagation() }
        onMouseScroll { event -> event.stopPropagation() }

        val inner = UIContainer().constrain {
            x = 7.pixels()
            y = 6.pixels()
            width = 100.percent() - 14.pixels()
            height = 100.percent() - 12.pixels()
        } childOf this

        val topBar = UIContainer().constrain {
            x = 0.pixels()
            y = 0.pixels()
            width = 100.percent()
            height = 16.pixels()
        } childOf inner

        titleText = UIText("Emoji").constrain {
            x = 0.pixels()
            y = CenterConstraint()
            width = TextAspectConstraint()
            height = (9f * 0.9f).pixels()
            color = UIScheme.primaryTextColor.toConstraint()
        } childOf topBar

        UIButton("Close", radiusProps = 3f, baseTextScale = 0.8f) {
            close()
        }.colors {
            primaryColor = UIScheme.cosmeticsEmojiButtonBg.toConstraint()
            hoverColor = UIScheme.cosmeticsEmojiButtonHoverBg.toConstraint()
            textColor = UIScheme.primaryTextColor.toConstraint()
        }.constrain {
            x = 0.pixels(alignOpposite = true)
            y = CenterConstraint()
            width = 36.pixels()
            height = 15.pixels()
        } childOf topBar

        searchInput = UIDecoratedTextInput("Search emojis...", radius = 3f) { query ->
            applyFilter(query)
        }.colors {
            primaryColor = UIScheme.cosmeticsEmojiInputBg.toConstraint()
            hoverColor = UIScheme.cosmeticsEmojiInputHoverBg.toConstraint()
            textColor = UIScheme.primaryTextColor.toConstraint()
            unselectedTextColor = UIScheme.placeholderTextColor.toConstraint()
        }.constrain {
            x = 0.pixels()
            y = 20.pixels()
            width = 100.percent()
            height = 16.pixels()
        } childOf inner

        statusText = UIText("").constrain {
            x = 1.pixels()
            y = 39.pixels()
            width = TextAspectConstraint()
            height = 7.pixels()
            color = UIScheme.secondaryTextColor.toConstraint()
        } childOf inner

        val gridContainer = UIContainer().constrain {
            x = 0.pixels()
            y = 49.pixels()
            width = 100.percent()
            height = max(24.pixels(), 100.percent() - 49.pixels())
        } childOf inner

        emojiGrid = ScrollComponent(
            verticalScrollEnabled = true,
            pixelsPerScroll = 32f
        ).constrain {
            x = 0.pixels()
            y = 0.pixels()
            width = 100.percent() - 6.pixels()
            height = 100.percent()
        } childOf gridContainer

        contentSpacer = UIContainer().constrain {
            x = 0.pixels()
            y = 0.pixels()
            width = 100.percent()
            height = 0.pixels()
        } childOf emojiGrid

        val scrollbarTrack = UIContainer().constrain {
            x = 0.pixels(alignOpposite = true)
            y = 0.pixels()
            width = 3.pixels()
            height = 100.percent()
        } childOf gridContainer

        val scrollbar = UIRoundedRectangle(1.5f).constrain {
            x = 0.pixels()
            y = 0.pixels()
            width = 100.percent()
            height = 100.percent()
            color = UIScheme.secondaryColor.toConstraint()
        } childOf scrollbarTrack
        emojiGrid.setVerticalScrollBarComponent(scrollbar, hideWhenUseless = true)
    }

    private fun applyFilter(rawQuery: String) {
        val query = rawQuery.trim().trim(':').trim()
        val catalog = availableCatalog
        val matches = if (query.isEmpty()) {
            catalog
        } else {
            catalog.mapNotNull { emoji -> searchRank(emoji, query)?.let { it to emoji } }
                .sortedBy { it.first }
                .map { it.second }
        }

        val includeNone = query.isEmpty() ||
            "none".contains(query, ignoreCase = true) ||
            "clear".contains(query, ignoreCase = true) ||
            "remove".contains(query, ignoreCase = true)

        displayedItems = if (includeNone) {
            ArrayList<EmojiData?>(matches.size + 1).apply {
                add(null)
                addAll(matches)
            }
        } else {
            matches
        }

        val status = when (matches.size) {
            0 -> if (includeNone) "0 emojis" else "No emojis found"
            1 -> "1 emoji"
            else -> "${matches.size} emojis"
        }
        statusText.setText(status)

        clearRenderedRows()
        currentColumns = 0
        emojiGrid.scrollToTop(smoothScroll = false)
        updateVisibleRows()
    }

    private fun clearRenderedRows() {
        renderedRows.clear()
        if (::contentSpacer.isInitialized) {
            contentSpacer.clearChildren()
        }
    }

    private fun updateVisibleRows() {
        val gridW = emojiGrid.getWidth()
        val gridH = emojiGrid.getHeight()
        if (gridW < TILE_SIZE || gridH <= 0f) return

        val cols = ((gridW + TILE_GAP) / ROW_STRIDE).toInt().coerceAtLeast(1)
        val totalRows = if (displayedItems.isEmpty()) 0 else (displayedItems.size + cols - 1) / cols

        if (cols != currentColumns) {
            currentColumns = cols
            clearRenderedRows()
            val totalHeight = if (totalRows == 0) 0f else (totalRows * ROW_STRIDE) - TILE_GAP
            contentSpacer.constrain {
                height = totalHeight.pixels()
            }
            if (totalHeight <= gridH) {
                emojiGrid.scrollToTop(smoothScroll = false)
            }
        }

        if (totalRows == 0) return

        val scrollTop = (emojiGrid.getTop() - contentSpacer.getTop()).coerceAtLeast(0f)
        val firstRow = (floor(scrollTop / ROW_STRIDE).toInt() - BUFFER_ROWS).coerceAtLeast(0)
        val lastRow = (ceil((scrollTop + gridH) / ROW_STRIDE).toInt() + BUFFER_ROWS).coerceAtMost(totalRows - 1)

        val iterator = renderedRows.entries.iterator()
        while (iterator.hasNext()) {
            val [rowIndex, rowContainer] = iterator.next()
            if (rowIndex < firstRow || rowIndex > lastRow) {
                contentSpacer.removeChild(rowContainer)
                iterator.remove()
            }
        }

        for (rowIndex in firstRow..lastRow) {
            if (renderedRows.containsKey(rowIndex)) continue
            val rowContainer = buildRow(rowIndex, cols)
            contentSpacer.addChild(rowContainer)
            renderedRows[rowIndex] = rowContainer
        }
    }

    private fun buildRow(rowIndex: Int, cols: Int): UIContainer {
        val row = UIContainer().constrain {
            x = 0.pixels()
            y = (rowIndex * ROW_STRIDE).pixels()
            width = 100.percent()
            height = TILE_SIZE.pixels()
        }

        val startIdx = rowIndex * cols
        val endIdx = (startIdx + cols).coerceAtMost(displayedItems.size)
        for (i in startIdx until endIdx) {
            val col = i - startIdx
            val item = displayedItems[i]
            if (item == null) {
                addNoneTile(row, col)
            } else {
                addEmojiTile(row, col, item)
            }
        }
        return row
    }

    private fun addNoneTile(row: UIContainer, col: Int) {
        val isSelected = selectedEmojiId == null
        val baseColor = if (isSelected) UIScheme.cosmeticsEmojiTileSelectedBg else UIScheme.cosmeticsEmojiTileBg

        val tile = UIRoundedRectangle(3f).constrain {
            x = (col * ROW_STRIDE).pixels()
            y = 0.pixels()
            width = TILE_SIZE.pixels()
            height = TILE_SIZE.pixels()
            color = baseColor.toConstraint()
        }.apply {
            onMouseEnter {
                if (!isSelected) setColor(UIScheme.cosmeticsEmojiTileHoverBg.toConstraint())
            }
            onMouseLeave {
                setColor(baseColor.toConstraint())
            }
            onMouseClick { event ->
                event.stopPropagation()
                onSelectCallback?.invoke(null)
                close()
            }
        } childOf row

        val tooltipLines = listOf(
            Component.literal("None").withStyle(ChatFormatting.YELLOW),
            Component.literal("No emoji").withStyle(ChatFormatting.GRAY)
        )
        val tooltip = UIVanillaTooltip(tooltipLines).constrain {
            x = 0.pixels()
            y = 0.pixels()
            width = 100.percent()
            height = 100.percent()
        } childOf tile

        UIText("\u00D7").constrain {
            x = CenterConstraint()
            y = CenterConstraint()
            width = TextAspectConstraint()
            height = (9f * 1.15f).pixels()
            color = (if (isSelected) UIScheme.primaryTextColor else UIScheme.secondaryTextColor).toConstraint()
        } childOf tooltip
    }

    private fun addEmojiTile(row: UIContainer, col: Int, emoji: EmojiData) {
        val unlockMessage = lockedBadges[emoji.id.lowercase()]
        val emojiTint = if (unlockMessage == null) Color.WHITE else UIScheme.cosmeticsLockedEmojiTint
        val isSelected = selectedEmojiId != null && emoji.id.equals(selectedEmojiId, ignoreCase = true)
        val baseColor = if (isSelected) UIScheme.cosmeticsEmojiTileSelectedBg else UIScheme.cosmeticsEmojiTileBg

        val tile = UIRoundedRectangle(3f).constrain {
            x = (col * ROW_STRIDE).pixels()
            y = 0.pixels()
            width = TILE_SIZE.pixels()
            height = TILE_SIZE.pixels()
            color = baseColor.toConstraint()
        }.apply {
            onMouseEnter {
                if (!isSelected && unlockMessage == null) setColor(UIScheme.cosmeticsEmojiTileHoverBg.toConstraint())
            }
            onMouseLeave {
                setColor(baseColor.toConstraint())
            }
            onMouseClick { event ->
                event.stopPropagation()
                if (unlockMessage != null) return@onMouseClick
                onSelectCallback?.invoke(emoji.id)
                close()
            }
        } childOf row

        val tooltipLines = buildList {
            add(Component.literal(emoji.displayName).withStyle(ChatFormatting.YELLOW))
            add(Component.literal(":${emoji.primaryAlias}:").withStyle(ChatFormatting.GRAY))
            if (unlockMessage != null) {
                add(Component.literal("Locked").withStyle(ChatFormatting.RED))
                if (unlockMessage.isNotBlank()) addAll(lockTooltipLines(unlockMessage))
            }
        }
        val tooltip = UIVanillaTooltip(tooltipLines).constrain {
            x = 0.pixels()
            y = 0.pixels()
            width = 100.percent()
            height = 100.percent()
        } childOf tile

        val maxContentWidth = TILE_SIZE - 4f
        if (emoji.font != null) {
            val sprite = mc.atlasManager.getAtlasOrThrow(emoji.font.atlasId()).getSprite(emoji.font.spriteId())
            val baseWidth = EmojiSpriteMetrics.of(sprite.contents()).visibleWidth(emoji).coerceAtLeast(1f)
            val spriteScale = (maxContentWidth / baseWidth).coerceIn(0.4f, 1.35f)
            UIEmoji(emoji, spriteScale).constrain {
                x = CenterConstraint()
                y = CenterConstraint()
                color = emojiTint.toConstraint()
            } childOf tooltip
        } else {
            tile effect ScissorEffect()
            val baseWidth = mc.font.width(emoji.text).toFloat().coerceAtLeast(1f)
            val textScale = (maxContentWidth / baseWidth).coerceIn(0.4f, 1.0f)
            UIText(emoji.text).constrain {
                x = CenterConstraint()
                y = CenterConstraint()
                width = TextAspectConstraint()
                height = (9f * textScale).pixels()
                color = emojiTint.toConstraint()
            } childOf tooltip
        }

        if (unlockMessage != null) {
            val lockBackground = UIRoundedRectangle(2f).constrain {
                x = 0.pixels(alignOpposite = true)
                y = 0.pixels(alignOpposite = true)
                width = 9.pixels()
                height = 11.pixels()
                color = UIScheme.cosmeticsLockOverlayBg.toConstraint()
            } childOf tooltip
            UILockIcon(0.5f).constrain {
                x = CenterConstraint()
                y = CenterConstraint()
            } childOf lockBackground
        }
    }

    private fun searchRank(emoji: EmojiData, query: String): Int? {
        val shortcuts = emoji.aliases + emoji.id + emoji.customTriggers.map { it.trim(':') }
        if (shortcuts.any { it.equals(query, ignoreCase = true) }) return 0

        val fields = shortcuts + listOfNotNull(
            emoji.displayName,
            emoji.category,
            Emoji.formatDisplayName(emoji.category),
            emoji.subcategory
        )
        return when {
            fields.any { it.startsWith(query, ignoreCase = true) } -> 1
            fields.any { it.contains(query, ignoreCase = true) } -> 2
            else -> null
        }
    }
}
