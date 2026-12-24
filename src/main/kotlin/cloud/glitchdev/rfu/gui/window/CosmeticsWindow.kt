package cloud.glitchdev.rfu.gui.window

import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.constants.text.EmojiData
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.connection.registerPlayerInfoEvent
import cloud.glitchdev.rfu.feature.cosmetics.CosmeticsManager
import cloud.glitchdev.rfu.feature.cosmetics.NameStyleFormatter
import cloud.glitchdev.rfu.gui.UIScheme
import cloud.glitchdev.rfu.gui.components.UIButton
import cloud.glitchdev.rfu.gui.components.checkbox.UICheckbox
import cloud.glitchdev.rfu.gui.components.colors
import cloud.glitchdev.rfu.gui.components.cosmetics.UIChatPreview
import cloud.glitchdev.rfu.gui.components.cosmetics.UIColorPicker
import cloud.glitchdev.rfu.gui.components.cosmetics.UIEmojiPickerOverlay
import cloud.glitchdev.rfu.gui.components.cosmetics.UILockIcon
import cloud.glitchdev.rfu.gui.components.cosmetics.UINamePreview
import cloud.glitchdev.rfu.gui.components.cosmetics.UISavedStylesModal
import cloud.glitchdev.rfu.gui.components.cosmetics.UISlider
import cloud.glitchdev.rfu.gui.components.cosmetics.lockTooltipLines
import cloud.glitchdev.rfu.gui.components.elementa.BoundingBoxConstraint
import cloud.glitchdev.rfu.gui.components.elementa.UIEmoji
import cloud.glitchdev.rfu.gui.components.elementa.UIVanillaTooltip
import cloud.glitchdev.rfu.model.cosmetics.CosmeticEffect
import cloud.glitchdev.rfu.model.cosmetics.CosmeticEmojis
import cloud.glitchdev.rfu.model.cosmetics.CosmeticMode
import cloud.glitchdev.rfu.model.cosmetics.CosmeticPartFlags
import cloud.glitchdev.rfu.model.cosmetics.CosmeticPartStyle
import cloud.glitchdev.rfu.model.cosmetics.CosmeticPreset
import cloud.glitchdev.rfu.model.cosmetics.NameStyle
import cloud.glitchdev.rfu.model.cosmetics.PlayerCosmeticSelection
import cloud.glitchdev.rfu.utils.User
import cloud.glitchdev.rfu.utils.gui.Gui
import cloud.glitchdev.rfu.utils.gui.isHidden
import cloud.glitchdev.rfu.utils.gui.setHidden
import cloud.glitchdev.rfu.utils.network.CosmeticsWebSocket
import cloud.glitchdev.rfu.utils.network.WebSocketClient
import gg.essential.elementa.UIComponent
import gg.essential.elementa.components.ScrollComponent
import gg.essential.elementa.components.UIBlock
import gg.essential.elementa.components.UIContainer
import gg.essential.elementa.components.UIRoundedRectangle
import gg.essential.elementa.components.UIText
import gg.essential.elementa.constraints.CenterConstraint
import gg.essential.elementa.constraints.FillConstraint
import gg.essential.elementa.constraints.SiblingConstraint
import gg.essential.elementa.constraints.TextAspectConstraint
import gg.essential.elementa.dsl.basicHeightConstraint
import gg.essential.elementa.dsl.basicWidthConstraint
import gg.essential.elementa.dsl.childOf
import gg.essential.elementa.dsl.constrain
import gg.essential.elementa.dsl.effect
import gg.essential.elementa.dsl.max
import gg.essential.elementa.dsl.min
import gg.essential.elementa.dsl.minus
import gg.essential.elementa.dsl.percent
import gg.essential.elementa.dsl.pixels
import gg.essential.elementa.dsl.plus
import gg.essential.elementa.dsl.toConstraint
import gg.essential.elementa.effects.ScissorEffect
import net.hypixel.data.rank.MonthlyPackageRank
import net.hypixel.data.rank.PackageRank
import net.hypixel.data.rank.PlayerRank
import net.minecraft.client.gui.screens.Screen
import java.awt.Color

object CosmeticsWindow : BaseWindow() {

    private sealed interface SidebarTab {
        data object Custom : SidebarTab
        data class Preset(val id: String) : SidebarTab
    }

    private enum class ColorTarget(
        val label: String,
        val key: String?,
        val enabledBit: Int,
        val boldBit: Int,
        val italicBit: Int
    ) {
        NAME("Name", null, 0, CosmeticPartFlags.NAME_BOLD, CosmeticPartFlags.NAME_ITALIC),
        LEVEL("Level", CosmeticPartFlags.KEY_LEVEL, CosmeticPartFlags.STYLE_LEVEL, CosmeticPartFlags.LEVEL_BOLD, CosmeticPartFlags.LEVEL_ITALIC),
        LEVEL_BRACKETS("Level []", CosmeticPartFlags.KEY_LEVEL_BRACKETS, CosmeticPartFlags.STYLE_LEVEL_BRACKETS, CosmeticPartFlags.LEVEL_BRACKETS_BOLD, CosmeticPartFlags.LEVEL_BRACKETS_ITALIC),
        RANK("Rank", CosmeticPartFlags.KEY_RANK, CosmeticPartFlags.STYLE_RANK, CosmeticPartFlags.RANK_BOLD, CosmeticPartFlags.RANK_ITALIC),
        RANK_PLUS("Rank +", CosmeticPartFlags.KEY_RANK_PLUS, CosmeticPartFlags.STYLE_RANK_PLUS, CosmeticPartFlags.RANK_PLUS_BOLD, CosmeticPartFlags.RANK_PLUS_ITALIC),
        EMBLEM("Emblem", CosmeticPartFlags.KEY_EMBLEM, CosmeticPartFlags.STYLE_EMBLEM, CosmeticPartFlags.EMBLEM_BOLD, CosmeticPartFlags.EMBLEM_ITALIC)
    }

    private data class PartCardUi(
        val target: ColorTarget,
        val frame: UIRoundedRectangle,
        val bg: UIRoundedRectangle,
        val checkbox: UICheckbox?,
        val modeBtn: UIRoundedRectangle,
        val modeSwatch: UIRoundedRectangle,
        val modeLabel: UIText
    )

    private var draft: PlayerCosmeticSelection = CosmeticsManager.localSelection ?: PlayerCosmeticSelection()
    private var hasSyncedDefaultColor: Boolean = CosmeticsManager.localSelection != null
    private var hasSyncedFromServer: Boolean = CosmeticsManager.hasSyncedPersonalState
    private var isWindowOpen: Boolean = false
    private var isSaving: Boolean = false
    private var statusMessage: String? = null
    private var statusIsError: Boolean = false
    private var activeTab: SidebarTab = initialTabFromSelection(CosmeticsManager.localSelection)
    private var activeColorTarget: ColorTarget = ColorTarget.NAME
    private var selectedColorIndex: Int = 0
    private var parentScreen: Screen? = null

    private lateinit var namePreview: UINamePreview
    private lateinit var chatPreview: UIChatPreview
    private lateinit var modesPanel: UIRoundedRectangle
    private lateinit var modeButtonsScroll: ScrollComponent
    private lateinit var modeButtonsContent: UIContainer
    private lateinit var footerStatusText: UIText
    private lateinit var resetButton: UIButton
    private lateinit var applyButton: UIButton
    private lateinit var applyLockTooltip: UIVanillaTooltip
    private var applyLockMessage: String? = null

    private lateinit var customEditorScroll: ScrollComponent
    private lateinit var customEditorScrollbar: UIRoundedRectangle
    private lateinit var presetEditorPanel: UIContainer
    private lateinit var presetBadgeSection: UIContainer
    private lateinit var emojiPickerOverlay: UIEmojiPickerOverlay
    private lateinit var savedStylesButton: UIButton
    private lateinit var savedStylesModal: UISavedStylesModal

    private val sidebarButtons = LinkedHashMap<SidebarTab, UIButton>()
    private var renderedPresetSignature: List<String> = emptyList()
    private val effectButtons = LinkedHashMap<CosmeticEffect, UIButton>()

    private lateinit var boldCheckbox: UICheckbox
    private lateinit var italicCheckbox: UICheckbox
    private lateinit var mentionsCheckbox: UICheckbox
    private val partCards = LinkedHashMap<ColorTarget, PartCardUi>()
    private lateinit var presetLevelCheckbox: UICheckbox
    private lateinit var presetLevelBracketsCheckbox: UICheckbox
    private lateinit var presetRankCheckbox: UICheckbox
    private lateinit var presetRankPlusCheckbox: UICheckbox
    private lateinit var presetEmblemCheckbox: UICheckbox
    private lateinit var presetMentionsCheckbox: UICheckbox
    private lateinit var speedSlider: UISlider
    private lateinit var spreadSlider: UISlider
    private lateinit var prefixEmojiContent: UIContainer
    private lateinit var suffixEmojiContent: UIContainer
    private lateinit var presetPrefixEmojiContent: UIContainer
    private lateinit var presetSuffixEmojiContent: UIContainer
    private var renderedPrefixEmojiId: String? = ""
    private var renderedSuffixEmojiId: String? = ""
    private var renderedPresetPrefixEmojiId: String? = ""
    private var renderedPresetSuffixEmojiId: String? = ""

    private data class ColorStopChip(val swatch: UIRoundedRectangle, val hexLabel: UIText?)

    private lateinit var colorStopsContainer: UIContainer
    private val colorStopChips = mutableListOf<ColorStopChip>()
    private lateinit var addColorButton: UIButton
    private lateinit var removeColorButton: UIButton
    private lateinit var partControlBar: UIContainer
    private lateinit var partControlLabel: UIText
    private lateinit var partSyncCheckbox: UICheckbox
    private lateinit var colorPicker: UIColorPicker

    init {
        create()
        syncUiFromDraft(rebuildColorStops = true)
    }

    fun open(parentScreen: Screen? = null) {
        this.parentScreen = parentScreen
        Gui.openGui(this)
    }

    override fun onOpenWindow() {
        isWindowOpen = true
        emojiPickerOverlay.close()
        savedStylesModal.close()
        namePreview.refreshPlayerContext()
        chatPreview.refreshPlayerContext()
        if (!hasSyncedDefaultColor && CosmeticsManager.localSelection == null) {
            draft = defaultDraftForCurrentPlayer()
            selectedColorIndex = 0
            hasSyncedDefaultColor = true
        }
        rebuildSidebarButtonsIfNeeded()
        syncUiFromDraft(rebuildColorStops = true)
    }

    override fun onWindowClose() {
        isWindowOpen = false
        if (::emojiPickerOverlay.isInitialized) {
            emojiPickerOverlay.close()
        }
        savedStylesModal.close()
        val returnScreen = parentScreen
        parentScreen = null
        if (returnScreen != null) {
            displayScreen(returnScreen)
        }
    }

    fun onServerStateUpdated() {
        val defaultRgb = resolveCurrentNameRgb()
        val hadPendingLocalEdits = hasSyncedFromServer &&
            hasPendingChanges(canonicalizeSelection(draft, defaultRgb), defaultRgb)
        val shouldSyncDraft = isSaving || !hasSyncedFromServer || !hadPendingLocalEdits

        if (isSaving) {
            isSaving = false
            clearStatus()
        }
        hasSyncedFromServer = true

        if (shouldSyncDraft) {
            val serverSelection = CosmeticsManager.localSelection
            draft = serverSelection ?: defaultDraftForCurrentPlayer()
            hasSyncedDefaultColor = true
            selectedColorIndex = 0
            activeTab = initialTabFromSelection(serverSelection)
        } else {
            val currentTab = activeTab
            if (currentTab is SidebarTab.Preset && CosmeticsManager.unlocks.findPreset(currentTab.id) == null) {
                activeTab = SidebarTab.Custom
            }
        }

        if (::modesPanel.isInitialized) {
            emojiPickerOverlay.close()
            rebuildSidebarButtonsIfNeeded()
            syncUiFromDraft(rebuildColorStops = true)
        }
    }

    fun onServerError(message: String): Boolean {
        isSaving = false
        setStatus(message, isError = true)
        if (::applyButton.isInitialized) {
            syncUiFromDraft(updatePicker = false)
        }
        return isWindowOpen
    }

    fun onBackendDisconnected() {
        if (!isSaving) return
        isSaving = false
        setStatus("Disconnected from RFU Backend.", isError = true)
        if (::applyButton.isInitialized) {
            syncUiFromDraft(updatePicker = false)
        }
    }

    private fun initialTabFromSelection(selection: PlayerCosmeticSelection?): SidebarTab {
        if (selection?.mode == CosmeticMode.PRESET) {
            val preset = CosmeticsManager.unlocks.findPreset(selection.presetId)
            if (preset != null) {
                return SidebarTab.Preset(preset.id)
            }
        }
        return SidebarTab.Custom
    }

    override fun initializeWindow(scope: EventScope) {
        scope.onClose(savedStylesModal::releaseRenderResources)
        scope.registerPlayerInfoEvent {
            mc.execute {
                chatPreview.refreshPlayerContext()
            }
        }
    }

    private fun create() {
        val background = UIRoundedRectangle(5f).constrain {
            x = CenterConstraint()
            y = CenterConstraint()
            width = min(90.percent(), 520.pixels())
            height = min(94.percent(), 352.pixels())
            color = UIScheme.pfWindowBackground.toConstraint()
        } childOf window

        val padding = 7f
        val inner = UIContainer().constrain {
            x = padding.pixels()
            y = padding.pixels()
            width = 100.percent() - (padding * 2).pixels()
            height = 100.percent() - (padding * 2).pixels()
        } childOf background

        createHeader(inner)

        UIBlock(UIScheme.pfWindowSeparator).constrain {
            x = 0.pixels()
            y = SiblingConstraint(4f)
            width = 100.percent()
            height = 1.pixels()
        } childOf inner

        val body = UIContainer().constrain {
            x = 0.pixels()
            y = SiblingConstraint(6f)
            width = 100.percent()
            height = max(0.pixels(), FillConstraint() - 25.pixels())
        } childOf inner

        createLeftColumn(body)
        createEditorPane(body)
        createFooter(inner)

        savedStylesModal = UISavedStylesModal(
            currentDraft = { draft },
            previewStyle = { selection ->
                canonicalizeSelection(selection, resolveCurrentNameRgb())
                    ?.resolveEffectiveStyle(CosmeticsManager.unlocks, ignoreLocks = true)
            }
        ) { selection ->
            draft = selection
            activeColorTarget = ColorTarget.NAME
            selectedColorIndex = 0
            clearStatus()
            syncUiFromDraft(rebuildColorStops = true)
        } childOf window
        savedStylesModal.close()
    }

    private fun createHeader(parent: UIComponent) {
        val header = UIContainer().constrain {
            x = 0.pixels()
            y = 0.pixels()
            width = 100.percent()
            height = 20.pixels()
        } childOf parent

        UIText("RFU Cosmetics").constrain {
            x = 2.pixels()
            y = CenterConstraint()
            width = TextAspectConstraint()
            height = (9f * 1.25f).pixels()
            color = UIScheme.pfTitleText.toConstraint()
        } childOf header
    }

    private fun createLeftColumn(parent: UIComponent) {
        val leftCol = UIContainer().constrain {
            x = 0.pixels()
            y = 0.pixels()
            width = 41.percent()
            height = 100.percent()
        } childOf parent

        val chatPreviewHeight = 18f
        val columnGap = 4f

        namePreview = UINamePreview().constrain {
            x = 0.pixels()
            y = 0.pixels()
            width = 100.percent()
            height = basicHeightConstraint {
                (leftCol.getHeight() - modesPanel.getHeight() - chatPreviewHeight - (columnGap * 2f)).coerceAtLeast(36f)
            }
        } childOf leftCol

        chatPreview = UIChatPreview().constrain {
            x = 0.pixels()
            y = SiblingConstraint(columnGap)
            width = 100.percent()
            height = chatPreviewHeight.pixels()
        } childOf leftCol

        modesPanel = UIRoundedRectangle(4f).constrain {
            x = 0.pixels()
            y = SiblingConstraint(columnGap)
            width = 100.percent()
            height = 58.pixels()
            color = UIScheme.sidebarBackground.toConstraint()
        } childOf leftCol

        val modesInner = UIContainer().constrain {
            x = 5.pixels()
            y = 5.pixels()
            width = 100.percent() - 10.pixels()
            height = 100.percent() - 10.pixels()
        } childOf modesPanel

        UIText("Mode").constrain {
            x = 2.pixels()
            y = 0.pixels()
            width = TextAspectConstraint()
            height = (9f * 0.8f).pixels()
            color = UIScheme.secondaryTextColor.toConstraint()
        } childOf modesInner

        modeButtonsScroll = ScrollComponent(verticalScrollEnabled = true).constrain {
            x = 0.pixels()
            y = SiblingConstraint(3f)
            width = 100.percent()
            height = max(0.pixels(), FillConstraint())
        } childOf modesInner

        modeButtonsContent = UIContainer().constrain {
            x = 0.pixels()
            y = 0.pixels()
            width = 100.percent()
            height = BoundingBoxConstraint()
        } childOf modeButtonsScroll

        rebuildSidebarButtonsIfNeeded(force = true)
    }

    private fun rebuildSidebarButtonsIfNeeded(force: Boolean = false) {
        val presets = CosmeticsManager.unlocks.presets
        val signature = presets.map { "${it.id}:${it.displayName}:${it.unlocked}" }
        if (!force && signature == renderedPresetSignature) return
        renderedPresetSignature = signature

        modeButtonsContent.clearChildren()
        sidebarButtons.clear()

        val entries = buildList<Pair<SidebarTab, String>> {
            add(SidebarTab.Custom to CosmeticMode.CUSTOM.displayName)
            for (preset in presets) {
                add(SidebarTab.Preset(preset.id) to preset.displayName)
            }
        }

        val btnHeight = 18f
        val btnGap = 2.5f
        val panelHeight = (21f + entries.size * btnHeight + (entries.size - 1).coerceAtLeast(0) * btnGap)
            .coerceIn(39f, 84f)
        modesPanel.constrain {
            height = panelHeight.pixels()
        }

        for ([index, entry] in entries.withIndex()) {
            val [tab, label] = entry
            val button = UIButton(label, radiusProps = 3f, baseTextScale = 0.85f) {
                selectSidebarTab(tab)
            }.constrain {
                x = 0.pixels()
                y = if (index == 0) 0.pixels() else SiblingConstraint(btnGap)
                width = 100.percent()
                height = btnHeight.pixels()
            } childOf modeButtonsContent
            sidebarButtons[tab] = button
        }
    }

    private fun createEditorPane(parent: UIComponent) {
        val editorBg = UIRoundedRectangle(4f).constrain {
            x = SiblingConstraint(6f)
            y = 0.pixels()
            width = FillConstraint()
            height = 100.percent()
            color = UIScheme.contentBackground.toConstraint()
        } childOf parent

        val editorContentLayer = UIContainer().constrain {
            x = 0.pixels()
            y = 0.pixels()
            width = 100.percent()
            height = 100.percent()
        } childOf editorBg

        customEditorScroll = ScrollComponent(verticalScrollEnabled = true).constrain {
            x = 7.pixels()
            y = 5.pixels()
            width = 100.percent() - 16.pixels()
            height = 100.percent() - 10.pixels()
        } childOf editorContentLayer

        customEditorScrollbar = UIRoundedRectangle(1.5f).constrain {
            x = 2.pixels(alignOpposite = true)
            y = 5.pixels()
            width = 3.pixels()
            height = 100.percent() - 10.pixels()
            color = UIScheme.secondaryColor.toConstraint()
        } childOf editorContentLayer
        customEditorScroll.setVerticalScrollBarComponent(customEditorScrollbar, hideWhenUseless = true)

        val content = UIContainer().constrain {
            x = 0.pixels()
            y = 0.pixels()
            width = 100.percent()
            height = BoundingBoxConstraint() + 2.pixels()
        } childOf customEditorScroll

        UIText("Emoji").constrain {
            x = 0.pixels()
            y = 0.pixels()
            width = TextAspectConstraint()
            height = (9f * 0.85f).pixels()
            color = UIScheme.secondaryTextColor.toConstraint()
        } childOf content

        val emojisRow = UIContainer().constrain {
            x = 0.pixels()
            y = SiblingConstraint(3f)
            width = 100.percent()
            height = 18.pixels()
        } childOf content

        prefixEmojiContent = createEmojiSlot(
            parent = emojisRow,
            label = "Before:",
            alignRight = false,
            onClear = {
                if (!canEditCustom() || draft.prefixEmojiId == null) return@createEmojiSlot
                draft = draft.copy(mode = CosmeticMode.CUSTOM, presetId = null, prefixEmojiId = null)
                syncUiFromDraft(updatePicker = false)
            }
        ) {
            if (!canEditCustom()) return@createEmojiSlot
            emojiPickerOverlay.open("Before Name Emoji", draft.prefixEmojiId, customEmojiCatalog(), customBadgeLocks()) { selectedId ->
                draft = draft.copy(mode = CosmeticMode.CUSTOM, presetId = null, prefixEmojiId = selectedId)
                syncUiFromDraft(updatePicker = false)
            }
        }

        suffixEmojiContent = createEmojiSlot(
            parent = emojisRow,
            label = "After:",
            alignRight = true,
            onClear = {
                if (!canEditCustom() || draft.suffixEmojiId == null) return@createEmojiSlot
                draft = draft.copy(mode = CosmeticMode.CUSTOM, presetId = null, suffixEmojiId = null)
                syncUiFromDraft(updatePicker = false)
            }
        ) {
            if (!canEditCustom()) return@createEmojiSlot
            emojiPickerOverlay.open("After Name Emoji", draft.suffixEmojiId, customEmojiCatalog(), customBadgeLocks()) { selectedId ->
                draft = draft.copy(mode = CosmeticMode.CUSTOM, presetId = null, suffixEmojiId = selectedId)
                syncUiFromDraft(updatePicker = false)
            }
        }

        UIText("Parts").constrain {
            x = 0.pixels()
            y = SiblingConstraint(5f)
            width = TextAspectConstraint()
            height = (9f * 0.85f).pixels()
            color = UIScheme.secondaryTextColor.toConstraint()
        } childOf content

        val partsGrid = UIContainer().constrain {
            x = 0.pixels()
            y = SiblingConstraint(3f)
            width = 100.percent()
            height = 58.pixels()
        } childOf content

        val partRows = listOf(
            ColorTarget.NAME to ColorTarget.EMBLEM,
            ColorTarget.LEVEL to ColorTarget.LEVEL_BRACKETS,
            ColorTarget.RANK to ColorTarget.RANK_PLUS
        )
        partRows.forEachIndexed { rowIdx, [leftTarget, rightTarget] ->
            val row = UIContainer().constrain {
                x = 0.pixels()
                y = (rowIdx * 20).pixels()
                width = 100.percent()
                height = 18.pixels()
            } childOf partsGrid
            partCards[leftTarget] = createPartCard(row, leftTarget, alignRight = false)
            partCards[rightTarget] = createPartCard(row, rightTarget, alignRight = true)
        }

        partControlBar = UIContainer().constrain {
            x = 0.pixels()
            y = SiblingConstraint(0f)
            width = 100.percent()
            height = 0.pixels()
        } childOf content

        partControlLabel = UIText("Editing: Name").constrain {
            x = 0.pixels()
            y = CenterConstraint()
            width = TextAspectConstraint()
            height = (9f * 0.78f).pixels()
            color = UIScheme.secondaryTextColor.toConstraint()
        } childOf partControlBar

        partSyncCheckbox = UICheckbox("Sync Color", defaultState = true) { checked ->
            val target = activeColorTarget
            if (!canEditCustom() || target == ColorTarget.NAME || !isPartEnabled(target)) return@UICheckbox
            if (checked) {
                setPartStyle(target, null)
            } else {
                setPartStyle(target, nameStyleSnapshot())
            }
            selectedColorIndex = 0
            syncUiFromDraft(updatePicker = true, rebuildColorStops = true)
        }.constrain {
            x = 52.percent()
            y = CenterConstraint()
            width = 48.percent()
            height = 100.percent()
        } childOf partControlBar
        partControlBar.setHidden(true)

        UIText("Effect").constrain {
            x = 0.pixels()
            y = SiblingConstraint(5f)
            width = TextAspectConstraint()
            height = (9f * 0.85f).pixels()
            color = UIScheme.secondaryTextColor.toConstraint()
        } childOf content

        val effectsRow = UIContainer().constrain {
            x = 0.pixels()
            y = SiblingConstraint(3f)
            width = 100.percent()
            height = 19.pixels()
        } childOf content

        val effectCount = CosmeticEffect.entries.size
        val effectGap = 3f
        for ([index, effect] in CosmeticEffect.entries.withIndex()) {
            val btn = UIButton(effect.displayName, radiusProps = 3f, baseTextScale = 0.85f) {
                selectEffect(effect)
            }.constrain {
                x = if (index == 0) 0.pixels() else SiblingConstraint(effectGap)
                y = 0.pixels()
                width = (100f / effectCount).percent() - ((effectGap * (effectCount - 1)) / effectCount).pixels()
                height = 100.percent()
            } childOf effectsRow
            effectButtons[effect] = btn
        }

        val optionsRow = UIContainer().constrain {
            x = 0.pixels()
            y = SiblingConstraint(5f)
            width = 100.percent()
            height = 13.pixels()
        } childOf content

        boldCheckbox = UICheckbox("Bold", defaultState = hasFlag(activeColorTarget.boldBit)) { checked ->
            if (!canEditActiveTarget()) return@UICheckbox
            draft = draft.copy(
                mode = CosmeticMode.CUSTOM,
                presetId = null,
                flags = setFlag(activeColorTarget.boldBit, checked)
            )
            syncUiFromDraft(updatePicker = false)
        }.constrain {
            x = 0.percent()
            y = CenterConstraint()
            width = 33.33.percent()
            height = 100.percent()
        } childOf optionsRow

        italicCheckbox = UICheckbox("Italic", defaultState = hasFlag(activeColorTarget.italicBit)) { checked ->
            if (!canEditActiveTarget()) return@UICheckbox
            draft = draft.copy(
                mode = CosmeticMode.CUSTOM,
                presetId = null,
                flags = setFlag(activeColorTarget.italicBit, checked)
            )
            syncUiFromDraft(updatePicker = false)
        }.constrain {
            x = 33.33.percent()
            y = CenterConstraint()
            width = 33.33.percent()
            height = 100.percent()
        } childOf optionsRow

        mentionsCheckbox = UICheckbox("Mentions", defaultState = hasFlag(CosmeticPartFlags.STYLE_MENTIONS)) { checked ->
            if (!canEditCustom()) return@UICheckbox
            draft = draft.copy(
                mode = CosmeticMode.CUSTOM,
                presetId = null,
                flags = setFlag(CosmeticPartFlags.STYLE_MENTIONS, checked)
            )
            syncUiFromDraft(updatePicker = false)
        }.constrain {
            x = 66.66.percent()
            y = CenterConstraint()
            width = 33.34.percent()
            height = 100.percent()
        } childOf optionsRow

        val slidersRow = UIContainer().constrain {
            x = 0.pixels()
            y = SiblingConstraint(5f)
            width = 100.percent()
            height = 16.pixels()
        } childOf content

        speedSlider = UISlider(
            label = "Speed",
            minValue = NameStyle.MIN_SPEED_PERCENT,
            maxValue = NameStyle.MAX_SPEED_PERCENT,
            step = 10,
            initialValue = draft.speedPercent,
            formatValue = NameStyle::formatSpeed
        ) { nextSpeed ->
            if (!canEditActiveTarget()) return@UISlider
            mutateActiveStyle { it.copy(speedPercent = nextSpeed) }
            syncUiFromDraft(updatePicker = false)
        }.constrain {
            x = 0.pixels()
            y = CenterConstraint()
            width = 50.percent() - 4.pixels()
        } childOf slidersRow

        spreadSlider = UISlider(
            label = "Spread",
            minValue = NameStyle.MIN_SPREAD_PERCENT,
            maxValue = NameStyle.MAX_SPREAD_PERCENT,
            step = 10,
            initialValue = draft.spreadPercent,
            formatValue = NameStyle::formatSpread
        ) { nextSpread ->
            if (!canEditActiveTarget()) return@UISlider
            mutateActiveStyle { it.copy(spreadPercent = nextSpread) }
            syncUiFromDraft(updatePicker = false)
        }.constrain {
            x = 0.pixels(alignOpposite = true)
            y = CenterConstraint()
            width = 50.percent() - 4.pixels()
        } childOf slidersRow

        val colorSection = UIContainer().constrain {
            x = 0.pixels()
            y = SiblingConstraint(5f)
            width = 100.percent()
            height = 104.pixels()
        } childOf content

        val stopsRow = UIContainer().constrain {
            x = 0.pixels()
            y = 0.pixels()
            width = 100.percent()
            height = 18.pixels()
        } childOf colorSection

        colorStopsContainer = UIContainer().constrain {
            x = 0.pixels()
            y = 0.pixels()
            width = max(20.pixels(), 100.percent() - 40.pixels())
            height = 100.percent()
        } childOf stopsRow

        addColorButton = UIButton("+", radiusProps = 3f, baseTextScale = 1.0f) {
            addColorStop()
        }.colors {
            primaryColor = UIScheme.cosmeticsCardBg.toConstraint()
            hoverColor = UIScheme.cosmeticsCardHoverBg.toConstraint()
            disabledColor = UIScheme.cosmeticsIconDisabledBg.toConstraint()
            textColor = UIScheme.primaryTextColor.toConstraint()
            secondaryTextColor = UIScheme.cosmeticsIconDisabledText.toConstraint()
        }.constrain {
            x = 0.pixels(alignOpposite = true)
            y = 0.pixels()
            width = 17.pixels()
            height = 100.percent()
        } childOf stopsRow

        removeColorButton = UIButton("-", radiusProps = 3f, baseTextScale = 1.0f) {
            removeSelectedColorStop()
        }.colors {
            primaryColor = UIScheme.cosmeticsCardBg.toConstraint()
            hoverColor = UIScheme.cosmeticsCardHoverBg.toConstraint()
            disabledColor = UIScheme.cosmeticsIconDisabledBg.toConstraint()
            textColor = UIScheme.primaryTextColor.toConstraint()
            secondaryTextColor = UIScheme.cosmeticsIconDisabledText.toConstraint()
        }.constrain {
            x = 20.pixels(alignOpposite = true)
            y = 0.pixels()
            width = 17.pixels()
            height = 100.percent()
        } childOf stopsRow

        colorPicker = UIColorPicker(draft.colors.firstOrNull() ?: NameStyle.DEFAULT_PRIMARY_RGB) { rgb ->
            if (!canEditActiveTarget()) return@UIColorPicker
            val currentStyle = activeEffectiveStyle()
            if (!currentStyle.effect.usesColors) return@UIColorPicker
            val updated = currentStyle.colors.toMutableList()
            val idx = selectedColorIndex.coerceIn(0, (updated.size - 1).coerceAtLeast(0))
            if (updated.isEmpty()) {
                updated.add(rgb)
            } else {
                updated[idx] = rgb
            }
            mutateActiveStyle { it.copy(colors = updated) }
            colorStopChips.getOrNull(idx)?.let { chip ->
                chip.swatch.setColor(Color(rgb).toConstraint())
                chip.hexLabel?.setText(NameStyle.formatHex(rgb))
            }
            syncUiFromDraft(updatePicker = false, rebuildColorStops = false)
        }.constrain {
            x = 0.pixels()
            y = SiblingConstraint(5f)
            width = 100.percent()
            height = max(58.pixels(), 100.percent() - 23.pixels())
        } childOf colorSection

        createPresetEditorPanel(editorContentLayer)
        emojiPickerOverlay = UIEmojiPickerOverlay() childOf editorBg
        emojiPickerOverlay.setHidden(true)
    }

    private fun createPresetEditorPanel(parent: UIComponent) {
        presetEditorPanel = UIContainer().constrain {
            x = 7.pixels()
            y = 7.pixels()
            width = 100.percent() - 14.pixels()
            height = 100.percent() - 14.pixels()
        } childOf parent

        UIText("Apply Style To").constrain {
            x = 0.pixels()
            y = 0.pixels()
            width = TextAspectConstraint()
            height = (9f * 0.85f).pixels()
            color = UIScheme.secondaryTextColor.toConstraint()
        } childOf presetEditorPanel

        val row1 = UIContainer().constrain {
            x = 0.pixels()
            y = SiblingConstraint(6f)
            width = 100.percent()
            height = 13.pixels()
        } childOf presetEditorPanel

        presetLevelCheckbox = UICheckbox("Level", defaultState = hasFlag(CosmeticPartFlags.STYLE_LEVEL)) { checked ->
            val preset = activePreset() ?: return@UICheckbox
            if (!CosmeticPartFlags.has(preset.style.flags, CosmeticPartFlags.STYLE_LEVEL)) return@UICheckbox
            draft = draft.copy(mode = CosmeticMode.PRESET, presetId = preset.id, flags = setFlag(CosmeticPartFlags.STYLE_LEVEL, checked))
            syncUiFromDraft(updatePicker = false)
        }.constrain {
            x = 0.percent()
            y = CenterConstraint()
            width = 50.percent()
            height = 100.percent()
        } childOf row1

        presetLevelBracketsCheckbox = UICheckbox("Level []", defaultState = hasFlag(CosmeticPartFlags.STYLE_LEVEL_BRACKETS)) { checked ->
            val preset = activePreset() ?: return@UICheckbox
            if (!CosmeticPartFlags.has(preset.style.flags, CosmeticPartFlags.STYLE_LEVEL_BRACKETS)) return@UICheckbox
            draft = draft.copy(mode = CosmeticMode.PRESET, presetId = preset.id, flags = setFlag(CosmeticPartFlags.STYLE_LEVEL_BRACKETS, checked))
            syncUiFromDraft(updatePicker = false)
        }.constrain {
            x = 50.percent()
            y = CenterConstraint()
            width = 50.percent()
            height = 100.percent()
        } childOf row1

        val row2 = UIContainer().constrain {
            x = 0.pixels()
            y = SiblingConstraint(5f)
            width = 100.percent()
            height = 13.pixels()
        } childOf presetEditorPanel

        presetRankCheckbox = UICheckbox("Rank", defaultState = hasFlag(CosmeticPartFlags.STYLE_RANK)) { checked ->
            val preset = activePreset() ?: return@UICheckbox
            if (!CosmeticPartFlags.has(preset.style.flags, CosmeticPartFlags.STYLE_RANK)) return@UICheckbox
            draft = draft.copy(mode = CosmeticMode.PRESET, presetId = preset.id, flags = setFlag(CosmeticPartFlags.STYLE_RANK, checked))
            syncUiFromDraft(updatePicker = false)
        }.constrain {
            x = 0.percent()
            y = CenterConstraint()
            width = 50.percent()
            height = 100.percent()
        } childOf row2

        presetRankPlusCheckbox = UICheckbox("Rank +", defaultState = hasFlag(CosmeticPartFlags.STYLE_RANK_PLUS)) { checked ->
            val preset = activePreset() ?: return@UICheckbox
            if (!CosmeticPartFlags.has(preset.style.flags, CosmeticPartFlags.STYLE_RANK_PLUS)) return@UICheckbox
            draft = draft.copy(mode = CosmeticMode.PRESET, presetId = preset.id, flags = setFlag(CosmeticPartFlags.STYLE_RANK_PLUS, checked))
            syncUiFromDraft(updatePicker = false)
        }.constrain {
            x = 50.percent()
            y = CenterConstraint()
            width = 50.percent()
            height = 100.percent()
        } childOf row2

        val row3 = UIContainer().constrain {
            x = 0.pixels()
            y = SiblingConstraint(5f)
            width = 100.percent()
            height = 13.pixels()
        } childOf presetEditorPanel

        presetEmblemCheckbox = UICheckbox("Emblem", defaultState = hasFlag(CosmeticPartFlags.STYLE_EMBLEM)) { checked ->
            val preset = activePreset() ?: return@UICheckbox
            if (!CosmeticPartFlags.has(preset.style.flags, CosmeticPartFlags.STYLE_EMBLEM)) return@UICheckbox
            draft = draft.copy(mode = CosmeticMode.PRESET, presetId = preset.id, flags = setFlag(CosmeticPartFlags.STYLE_EMBLEM, checked))
            syncUiFromDraft(updatePicker = false)
        }.constrain {
            x = 0.percent()
            y = CenterConstraint()
            width = 50.percent()
            height = 100.percent()
        } childOf row3

        presetMentionsCheckbox = UICheckbox("Mentions", defaultState = hasFlag(CosmeticPartFlags.STYLE_MENTIONS)) { checked ->
            val preset = activePreset() ?: return@UICheckbox
            if (!CosmeticPartFlags.has(preset.style.flags, CosmeticPartFlags.STYLE_MENTIONS)) return@UICheckbox
            draft = draft.copy(mode = CosmeticMode.PRESET, presetId = preset.id, flags = setFlag(CosmeticPartFlags.STYLE_MENTIONS, checked))
            syncUiFromDraft(updatePicker = false)
        }.constrain {
            x = 50.percent()
            y = CenterConstraint()
            width = 50.percent()
            height = 100.percent()
        } childOf row3

        presetBadgeSection = UIContainer().constrain {
            x = 0.pixels()
            y = SiblingConstraint(12f)
            width = 100.percent()
            height = 36.pixels()
        } childOf presetEditorPanel

        UIText("Emoji").constrain {
            x = 0.pixels()
            y = 0.pixels()
            width = TextAspectConstraint()
            height = (9f * 0.85f).pixels()
            color = UIScheme.secondaryTextColor.toConstraint()
        } childOf presetBadgeSection

        val presetEmojisRow = UIContainer().constrain {
            x = 0.pixels()
            y = SiblingConstraint(5f)
            width = 100.percent()
            height = 18.pixels()
        } childOf presetBadgeSection

        presetPrefixEmojiContent = createEmojiSlot(
            parent = presetEmojisRow,
            label = "Before:",
            alignRight = false,
            onClear = {
                val preset = activePreset() ?: return@createEmojiSlot
                if (preset.resolveBadge(draft.prefixEmojiId, draft.presetPrefixBadge) == null) return@createEmojiSlot
                draft = draft.copy(mode = CosmeticMode.PRESET, presetId = preset.id, prefixEmojiId = null, presetPrefixBadge = false)
                syncUiFromDraft(updatePicker = false)
            }
        ) {
            val preset = activePreset() ?: return@createEmojiSlot
            val currentId = preset.resolveBadge(draft.prefixEmojiId, draft.presetPrefixBadge)
            emojiPickerOverlay.open("Before Name Emoji", currentId, presetEmojiCatalog(preset)) { selectedId ->
                draft = draft.copy(
                    mode = CosmeticMode.PRESET,
                    presetId = preset.id,
                    prefixEmojiId = selectedId,
                    presetPrefixBadge = selectedId != null
                )
                syncUiFromDraft(updatePicker = false)
            }
        }

        presetSuffixEmojiContent = createEmojiSlot(
            parent = presetEmojisRow,
            label = "After:",
            alignRight = true,
            onClear = {
                val preset = activePreset() ?: return@createEmojiSlot
                if (preset.resolveBadge(draft.suffixEmojiId, draft.presetSuffixBadge) == null) return@createEmojiSlot
                draft = draft.copy(mode = CosmeticMode.PRESET, presetId = preset.id, suffixEmojiId = null, presetSuffixBadge = false)
                syncUiFromDraft(updatePicker = false)
            }
        ) {
            val preset = activePreset() ?: return@createEmojiSlot
            val currentId = preset.resolveBadge(draft.suffixEmojiId, draft.presetSuffixBadge)
            emojiPickerOverlay.open("After Name Emoji", currentId, presetEmojiCatalog(preset)) { selectedId ->
                draft = draft.copy(
                    mode = CosmeticMode.PRESET,
                    presetId = preset.id,
                    suffixEmojiId = selectedId,
                    presetSuffixBadge = selectedId != null
                )
                syncUiFromDraft(updatePicker = false)
            }
        }
    }

    private fun createEmojiSlot(
        parent: UIComponent,
        label: String,
        alignRight: Boolean,
        onClear: () -> Unit,
        onOpen: () -> Unit
    ): UIContainer {
        val card = UIRoundedRectangle(3f).constrain {
            x = if (alignRight) 0.pixels(alignOpposite = true) else 0.pixels()
            y = 0.pixels()
            width = 50.percent() - 3.pixels()
            height = 100.percent()
            color = UIScheme.cosmeticsCardBg.toConstraint()
        }.apply {
            onMouseEnter {
                setColor(UIScheme.cosmeticsCardHoverBg.toConstraint())
            }
            onMouseLeave {
                setColor(UIScheme.cosmeticsCardBg.toConstraint())
            }
            onMouseClick { event ->
                event.stopPropagation()
                if (event.mouseButton == 1) {
                    onClear()
                } else {
                    onOpen()
                }
            }
        } childOf parent effect ScissorEffect()

        UIText(label).constrain {
            x = 5.pixels()
            y = CenterConstraint()
            width = TextAspectConstraint()
            height = (9f * 0.78f).pixels()
            color = UIScheme.secondaryTextColor.toConstraint()
        } childOf card

        return UIContainer().constrain {
            x = SiblingConstraint(4f)
            y = CenterConstraint()
            width = max(10.pixels(), FillConstraint() - 4.pixels())
            height = 100.percent()
        } childOf card
    }

    private fun refreshEmojiSlot(container: UIContainer, emojiId: String?) {
        container.clearChildren()
        val emoji = CosmeticEmojis.findById(emojiId)
        if (emoji == null) {
            UIText("None").constrain {
                x = 0.pixels()
                y = CenterConstraint()
                width = TextAspectConstraint()
                height = (9f * 0.78f).pixels()
                color = UIScheme.cosmeticsIconDisabledText.toConstraint()
            } childOf container
            return
        }

        if (emoji.font != null) {
            UIEmoji(emoji, 1.0f).constrain {
                x = 0.pixels()
                y = CenterConstraint()
                color = Color.WHITE.toConstraint()
            } childOf container
        } else {
            UIText(emoji.text).constrain {
                x = 0.pixels()
                y = CenterConstraint()
                width = TextAspectConstraint()
                height = (9f * 0.85f).pixels()
                color = Color.WHITE.toConstraint()
            } childOf container
        }

        UIText(emoji.displayName).constrain {
            x = SiblingConstraint(4f)
            y = CenterConstraint()
            width = TextAspectConstraint()
            height = (9f * 0.78f).pixels()
            color = UIScheme.primaryTextColor.toConstraint()
        } childOf container
    }

    private fun createFooter(parent: UIComponent) {
        val footer = UIContainer().constrain {
            x = 0.pixels()
            y = 0.pixels(alignOpposite = true)
            width = 100.percent()
            height = 20.pixels()
        } childOf parent

        val statusClip = UIContainer().constrain {
            x = 2.pixels()
            y = 0.pixels()
            width = basicWidthConstraint {
                val firstButton = if (savedStylesButton.isHidden()) resetButton else savedStylesButton
                (firstButton.getLeft() - footer.getLeft() - 7f).coerceAtLeast(0f)
            }
            height = 100.percent()
        } childOf footer effect ScissorEffect()

        footerStatusText = UIText(" ").constrain {
            x = 0.pixels()
            y = CenterConstraint()
            width = TextAspectConstraint()
            height = (9f * 0.8f).pixels()
            color = UIScheme.secondaryTextColor.toConstraint()
        } childOf statusClip
        footerStatusText.setHidden(true)

        savedStylesButton = UIButton("Saved Styles", radiusProps = 3f, baseTextScale = 0.85f) {
            if (!canEditCustom() || !CosmeticsManager.unlocks.canUseCustom) return@UIButton
            emojiPickerOverlay.close()
            savedStylesModal.open()
        }.colors {
            primaryColor = UIScheme.cosmeticsCardBg.toConstraint()
            hoverColor = UIScheme.cosmeticsCardHoverBg.toConstraint()
            disabledColor = UIScheme.cosmeticsApplyDisabledColor.toConstraint()
            secondaryTextColor = UIScheme.disabledTextColor.toConstraint()
        }.constrain {
            x = 134.pixels(alignOpposite = true)
            y = CenterConstraint()
            width = min(76.pixels(), max(0.pixels(), 100.percent() - 134.pixels()))
            height = 20.pixels()
        } childOf footer

        resetButton = UIButton("Reset", radiusProps = 3f, baseTextScale = 0.9f) {
            if (isSaving) return@UIButton
            val defaultRgb = resolveCurrentNameRgb()
            if (canonicalizeSelection(draft, defaultRgb) == null) return@UIButton
            emojiPickerOverlay.close()
            clearStatus()
            activeTab = SidebarTab.Custom
            activeColorTarget = ColorTarget.NAME
            selectedColorIndex = 0
            draft = defaultDraftForCurrentPlayer()
            syncUiFromDraft(rebuildColorStops = true)
        }.colors {
            primaryColor = UIScheme.cosmeticsCardBg.toConstraint()
            hoverColor = UIScheme.cosmeticsCardHoverBg.toConstraint()
            disabledColor = UIScheme.cosmeticsApplyDisabledColor.toConstraint()
            textColor = UIScheme.primaryTextColor.toConstraint()
            secondaryTextColor = UIScheme.disabledTextColor.toConstraint()
        }.constrain {
            x = 71.pixels(alignOpposite = true)
            y = CenterConstraint()
            width = 58.pixels()
            height = 20.pixels()
        } childOf footer

        applyButton = UIButton("Apply", radiusProps = 3f, baseTextScale = 0.9f) {
            if (isSaving) return@UIButton
            val defaultRgb = resolveCurrentNameRgb()
            val effectiveDraft = canonicalizeSelection(draft, defaultRgb)
            if (applyLockReason(effectiveDraft) != null || !hasPendingChanges(effectiveDraft, defaultRgb)) return@UIButton
            if (!WebSocketClient.isConnected) {
                setStatus("Not connected to RFU Backend.", isError = true)
                return@UIButton
            }
            isSaving = true
            setStatus("Saving...", isError = false)
            if (effectiveDraft == null) {
                CosmeticsWebSocket.deleteSelection()
            } else {
                CosmeticsWebSocket.updateSelection(effectiveDraft)
            }
            syncUiFromDraft(updatePicker = false)
        }.colors {
            primaryColor = UIScheme.cosmeticsApplyColor.toConstraint()
            hoverColor = UIScheme.cosmeticsApplyHoverColor.toConstraint()
            disabledColor = UIScheme.cosmeticsApplyDisabledColor.toConstraint()
            textColor = UIScheme.primaryTextColor.toConstraint()
            secondaryTextColor = UIScheme.disabledTextColor.toConstraint()
        }.constrain {
            x = 0.pixels(alignOpposite = true)
            y = CenterConstraint()
            width = 66.pixels()
            height = 20.pixels()
        } childOf footer

        applyLockTooltip = UIVanillaTooltip(emptyList()).constrain {
            x = 0.pixels()
            y = 0.pixels()
            width = 100.percent()
            height = 100.percent()
        } childOf applyButton
        UILockIcon(0.8f).constrain {
            x = 9.pixels()
            y = CenterConstraint()
        } childOf applyLockTooltip
        applyLockTooltip.setHidden(true)
    }

    private fun setStatus(message: String, isError: Boolean) {
        statusMessage = message
        statusIsError = isError
        if (!::footerStatusText.isInitialized) return
        footerStatusText.setText(message)
        footerStatusText.setColor((if (isError) UIScheme.errorPopupColor else UIScheme.secondaryTextColor).toConstraint())
        footerStatusText.setHidden(false)
    }

    private fun clearStatus() {
        statusMessage = null
        statusIsError = false
        if (::footerStatusText.isInitialized) {
            footerStatusText.setHidden(true)
        }
    }

    private fun createPartCard(
        parent: UIComponent,
        target: ColorTarget,
        alignRight: Boolean
    ): PartCardUi {
        val frame = UIRoundedRectangle(3f).constrain {
            x = if (alignRight) 0.pixels(alignOpposite = true) else 0.pixels()
            y = 0.pixels()
            width = 50.percent() - 2.pixels()
            height = 100.percent()
            color = UIScheme.cosmeticsSlotBorderIdle.toConstraint()
        }.apply {
            onMouseClick { event ->
                event.stopPropagation()
                if (!canEditCustom()) return@onMouseClick
                if (activeColorTarget != target) {
                    activeColorTarget = target
                    selectedColorIndex = 0
                    syncUiFromDraft(updatePicker = true, rebuildColorStops = true)
                }
            }
        } childOf parent

        val bg = UIRoundedRectangle(2f).constrain {
            x = CenterConstraint()
            y = CenterConstraint()
            width = 100.percent() - 2.pixels()
            height = 100.percent() - 2.pixels()
            color = UIScheme.cosmeticsCardBg.toConstraint()
        } childOf frame

        val isName = target == ColorTarget.NAME
        val checkbox = if (isName) {
            UIText("Name").constrain {
                x = 6.pixels()
                y = CenterConstraint()
                width = TextAspectConstraint()
                height = (9f * 0.8f).pixels()
                color = UIScheme.primaryTextColor.toConstraint()
            } childOf bg
            null
        } else {
            val cb = UICheckbox("", defaultState = isPartEnabled(target)) { checked ->
                if (!canEditCustom()) return@UICheckbox
                draft = draft.copy(
                    mode = CosmeticMode.CUSTOM,
                    presetId = null,
                    flags = setFlag(target.enabledBit, checked)
                )
                syncUiFromDraft(updatePicker = true, rebuildColorStops = true)
            }.apply {
                onMouseClick { event ->
                    event.stopPropagation()
                }
            }.constrain {
                x = 3.pixels()
                y = CenterConstraint()
                width = 12.pixels()
                height = 12.pixels()
            } childOf bg

            UIText(target.label).constrain {
                x = 17.pixels()
                y = CenterConstraint()
                width = TextAspectConstraint()
                height = (9f * 0.78f).pixels()
                color = UIScheme.primaryTextColor.toConstraint()
            } childOf bg
            cb
        }

        val modeBtn = UIRoundedRectangle(2f).constrain {
            x = 3.pixels(alignOpposite = true)
            y = CenterConstraint()
            width = 42.pixels()
            height = 12.pixels()
            color = UIScheme.cosmeticsPreviewBg.toConstraint()
        }.apply {
            onMouseClick { event ->
                event.stopPropagation()
                if (!canEditCustom()) return@onMouseClick
                if (!isName && event.mouseButton == 1 && isPartEnabled(target) && getPartStyle(target) != null) {
                    setPartStyle(target, null)
                    if (activeColorTarget == target) {
                        selectedColorIndex = 0
                    }
                    syncUiFromDraft(updatePicker = true, rebuildColorStops = true)
                    return@onMouseClick
                }
                if (activeColorTarget != target) {
                    activeColorTarget = target
                    selectedColorIndex = 0
                    syncUiFromDraft(updatePicker = true, rebuildColorStops = true)
                }
            }
        } childOf bg

        val modeSwatch = UIRoundedRectangle(1.5f).constrain {
            x = 3.pixels()
            y = CenterConstraint()
            width = 7.pixels()
            height = 7.pixels()
            color = Color(NameStyle.DEFAULT_PRIMARY_RGB).toConstraint()
        } childOf modeBtn

        val modeLabel = UIText(if (isName) "Edit" else "Orig").constrain {
            x = CenterConstraint()
            y = CenterConstraint()
            width = TextAspectConstraint()
            height = (9f * 0.65f).pixels()
            color = UIScheme.secondaryTextColor.toConstraint()
        } childOf modeBtn

        return PartCardUi(target, frame, bg, checkbox, modeBtn, modeSwatch, modeLabel)
    }

    private fun hasFlag(bit: Int): Boolean = CosmeticPartFlags.has(draft.flags, bit)

    private fun setFlag(bit: Int, enabled: Boolean): Int = CosmeticPartFlags.with(draft.flags, bit, enabled)

    private fun isPartEnabled(target: ColorTarget): Boolean =
        target == ColorTarget.NAME || hasFlag(target.enabledBit)

    private fun canEditActiveTarget(): Boolean =
        canEditCustom() && isPartEnabled(activeColorTarget)

    private fun getPartStyle(target: ColorTarget): CosmeticPartStyle? =
        target.key?.let { draft.parts?.get(it) }

    private fun nameStyleSnapshot(): CosmeticPartStyle = CosmeticPartStyle(
        effect = draft.effect,
        colors = draft.colors.ifEmpty { listOf(resolveCurrentNameRgb()) },
        speedPercent = draft.speedPercent,
        spreadPercent = draft.spreadPercent
    )

    private fun activeEffectiveStyle(): CosmeticPartStyle =
        if (activeColorTarget == ColorTarget.NAME) {
            nameStyleSnapshot()
        } else {
            getPartStyle(activeColorTarget) ?: nameStyleSnapshot()
        }

    private fun setPartStyle(target: ColorTarget, style: CosmeticPartStyle?) {
        val key = target.key ?: return
        val updatedParts = draft.parts?.toMutableMap() ?: LinkedHashMap()
        if (style == null) {
            updatedParts.remove(key)
        } else {
            updatedParts[key] = style
        }
        draft = draft.copy(
            mode = CosmeticMode.CUSTOM,
            presetId = null,
            parts = updatedParts.takeIf { it.isNotEmpty() }
        )
    }

    private fun mutateActiveStyle(transform: (CosmeticPartStyle) -> CosmeticPartStyle) {
        if (!canEditActiveTarget()) return
        val target = activeColorTarget
        if (target == ColorTarget.NAME) {
            val next = transform(nameStyleSnapshot())
            draft = draft.copy(
                mode = CosmeticMode.CUSTOM,
                presetId = null,
                effect = next.effect,
                colors = next.colors,
                speedPercent = next.effectiveSpeedPercent,
                spreadPercent = next.effectiveSpreadPercent
            )
        } else {
            val base = getPartStyle(target) ?: nameStyleSnapshot()
            setPartStyle(target, transform(base))
        }
    }

    private fun syncPartCards(isCustomTab: Boolean) {
        val primaryRgb = draft.colors.firstOrNull() ?: resolveCurrentNameRgb()
        for ([target, card] in partCards) {
            val isSelected = activeColorTarget == target
            card.frame.setColor(
                when {
                    !isCustomTab -> UIScheme.cosmeticsSlotBorderDisabled
                    isSelected -> UIScheme.pfWindowSeparator
                    else -> UIScheme.cosmeticsSlotBorderIdle
                }.toConstraint()
            )
            card.bg.setColor(
                (if (isSelected && isCustomTab) UIScheme.cosmeticsActiveBg else UIScheme.cosmeticsCardBg).toConstraint()
            )

            if (target == ColorTarget.NAME) {
                val showSwatch = draft.effect.usesColors
                card.modeSwatch.setHidden(!showSwatch)
                if (showSwatch) {
                    card.modeSwatch.setColor(Color(primaryRgb and NameStyle.RGB_MASK).toConstraint())
                    card.modeLabel.setText(NameStyle.formatHex(primaryRgb))
                    card.modeLabel.constrain { x = SiblingConstraint(2f) }
                } else {
                    card.modeLabel.setText("RGB")
                    card.modeLabel.constrain { x = CenterConstraint() }
                }
                card.modeLabel.setColor((if (isCustomTab) UIScheme.primaryTextColor else UIScheme.disabledTextColor).toConstraint())
                continue
            }

            val enabled = isPartEnabled(target)
            val partStyle = if (enabled) getPartStyle(target) else null
            card.checkbox?.isEnabled = isCustomTab
            card.checkbox?.state = enabled

            if (partStyle != null) {
                val showSwatch = partStyle.effect.usesColors
                card.modeSwatch.setHidden(!showSwatch)
                if (showSwatch) {
                    val rgb = partStyle.colors.firstOrNull() ?: primaryRgb
                    card.modeSwatch.setColor(Color(rgb and NameStyle.RGB_MASK).toConstraint())
                    card.modeLabel.setText(NameStyle.formatHex(rgb))
                    card.modeLabel.constrain { x = SiblingConstraint(2f) }
                } else {
                    card.modeLabel.setText("RGB")
                    card.modeLabel.constrain { x = CenterConstraint() }
                }
                card.modeLabel.setColor((if (isCustomTab) UIScheme.primaryTextColor else UIScheme.disabledTextColor).toConstraint())
            } else {
                card.modeSwatch.setHidden(true)
                card.modeLabel.setText(if (enabled) "Sync" else "Orig")
                card.modeLabel.constrain { x = CenterConstraint() }
                card.modeLabel.setColor(
                    (when {
                        !isCustomTab -> UIScheme.disabledTextColor
                        enabled -> UIScheme.primaryTextColor
                        else -> UIScheme.secondaryTextColor
                    }).toConstraint()
                )
            }
        }
    }

    private fun selectSidebarTab(tab: SidebarTab) {
        emojiPickerOverlay.close()
        clearStatus()
        activeTab = tab
        activeColorTarget = ColorTarget.NAME
        selectedColorIndex = 0
        draft = when (tab) {
            is SidebarTab.Preset -> draft.copy(mode = CosmeticMode.PRESET, presetId = tab.id)
            SidebarTab.Custom -> draft.copy(mode = CosmeticMode.CUSTOM, presetId = null)
        }
        syncUiFromDraft(rebuildColorStops = true)
    }

    private fun selectEffect(effect: CosmeticEffect) {
        if (!canEditActiveTarget()) return
        val current = activeEffectiveStyle()
        val nextColors = if (effect.usesMultipleColors && current.colors.size < NameStyle.MIN_MULTI_COLORS) {
            listOf(current.colors.firstOrNull() ?: NameStyle.DEFAULT_PRIMARY_RGB, NameStyle.DEFAULT_SECONDARY_RGB)
        } else {
            current.colors.ifEmpty { listOf(NameStyle.DEFAULT_PRIMARY_RGB) }
        }
        mutateActiveStyle { it.copy(effect = effect, colors = nextColors) }
        selectedColorIndex = if (!effect.usesMultipleColors) {
            0
        } else {
            selectedColorIndex.coerceIn(0, nextColors.lastIndex)
        }
        syncUiFromDraft(rebuildColorStops = true)
    }

    private fun addColorStop() {
        if (!canEditActiveTarget()) return
        val current = activeEffectiveStyle()
        if (!current.effect.usesMultipleColors || current.colors.size >= NameStyle.MAX_COLORS) return
        val updated = current.colors + 0xFFFFFF
        mutateActiveStyle { it.copy(colors = updated) }
        selectedColorIndex = updated.lastIndex
        syncUiFromDraft(rebuildColorStops = true)
    }

    private fun removeSelectedColorStop() {
        if (!canEditActiveTarget()) return
        val current = activeEffectiveStyle()
        if (!current.effect.usesMultipleColors || current.colors.size <= NameStyle.MIN_MULTI_COLORS) return
        val updated = current.colors.toMutableList()
        val idx = selectedColorIndex.coerceIn(0, updated.lastIndex)
        updated.removeAt(idx)
        mutateActiveStyle { it.copy(colors = updated) }
        selectedColorIndex = idx.coerceAtMost(updated.lastIndex)
        syncUiFromDraft(rebuildColorStops = true)
    }

    private fun rebuildColorStopChips() {
        colorStopsContainer.clearChildren()
        colorStopChips.clear()
        val editable = canEditActiveTarget()
        val currentStyle = activeEffectiveStyle()
        val effect = currentStyle.effect
        val colors = currentStyle.colors
        val multi = effect.usesMultipleColors
        val visibleCount = if (multi) colors.size.coerceAtLeast(1) else 1
        val activeIndex = if (editable) selectedColorIndex.coerceIn(0, visibleCount - 1) else 0
        val gap = 3f

        val colorsEnabled = editable && effect.usesColors
        for (i in 0 until visibleCount) {
            val rgb = colors.getOrElse(i) { NameStyle.DEFAULT_PRIMARY_RGB }
            val isSelected = i == activeIndex

            val frame = UIRoundedRectangle(3f).constrain {
                x = if (i == 0) 0.pixels() else SiblingConstraint(gap)
                y = 0.pixels()
                width = (100f / visibleCount).percent() - ((gap * (visibleCount - 1)) / visibleCount).pixels()
                height = 100.percent()
                color = (when {
                    !colorsEnabled -> UIScheme.cosmeticsSlotBorderDisabled
                    isSelected -> UIScheme.pfWindowSeparator
                    else -> UIScheme.cosmeticsSlotBorderIdle
                }).toConstraint()
            }.apply {
                onMouseClick { event ->
                    event.stopPropagation()
                    if (canEditActiveTarget() && activeEffectiveStyle().effect.usesColors) {
                        selectedColorIndex = i
                        syncUiFromDraft(updatePicker = true, rebuildColorStops = true)
                    }
                }
            } childOf colorStopsContainer

            val inner = UIRoundedRectangle(2f).constrain {
                x = CenterConstraint()
                y = CenterConstraint()
                width = 100.percent() - 2.pixels()
                height = 100.percent() - 2.pixels()
                color = (if (colorsEnabled) UIScheme.cosmeticsCardBg else UIScheme.cosmeticsIconDisabledBg).toConstraint()
            } childOf frame

            val swatch = UIRoundedRectangle(2f).constrain {
                x = if (visibleCount <= 3) 4.pixels() else CenterConstraint()
                y = CenterConstraint()
                width = if (visibleCount <= 3) 10.pixels() else 100.percent() - 4.pixels()
                height = 10.pixels()
                color = (if (colorsEnabled) Color(rgb) else UIScheme.disabledColor).toConstraint()
            } childOf inner

            val hexLabel = if (visibleCount <= 3) {
                UIText(NameStyle.formatHex(rgb)).constrain {
                    x = SiblingConstraint(4f)
                    y = CenterConstraint()
                    width = TextAspectConstraint()
                    height = (9f * 0.72f).pixels()
                    color = (if (colorsEnabled) UIScheme.primaryTextColor else UIScheme.disabledTextColor).toConstraint()
                } childOf inner
            } else {
                null
            }
            colorStopChips.add(ColorStopChip(swatch, hexLabel))
        }
    }

    private fun syncUiFromDraft(updatePicker: Boolean = true, rebuildColorStops: Boolean = false) {
        val defaultRgb = resolveCurrentNameRgb()
        val unlocks = CosmeticsManager.unlocks
        val effectiveDraft = canonicalizeSelection(draft, defaultRgb)
        val previewEffective = effectiveDraft?.resolveEffectiveStyle(unlocks, ignoreLocks = true)
        namePreview.setStyle(previewEffective, buildPreviewCaption(effectiveDraft))
        chatPreview.setStyle(previewEffective)

        for ([tab, btn] in sidebarButtons) {
            val isSelected = activeTab == tab
            val bg = if (isSelected) UIScheme.cosmeticsActiveBg else UIScheme.cosmeticsCardBg
            val hoverBg = if (isSelected) UIScheme.cosmeticsActiveHoverBg else UIScheme.cosmeticsCardHoverBg
            btn.colors {
                primaryColor = bg.toConstraint()
                hoverColor = hoverBg.toConstraint()
                textColor = UIScheme.primaryTextColor.toConstraint()
            }
        }

        val isCustomTab = activeTab is SidebarTab.Custom
        val canManageSavedStyles = isCustomTab && unlocks.canUseCustom
        savedStylesButton.setHidden(!canManageSavedStyles)
        savedStylesButton.disabled = isSaving
        if (canManageSavedStyles) {
            savedStylesModal.refreshDraftPreview()
        } else {
            savedStylesModal.close()
        }

        val selectedPreset = activePreset()
        val presetAllowed = selectedPreset?.style?.flags?.and(CosmeticPartFlags.PRESET_ALLOWED_MASK) ?: 0
        val isPresetTab = activeTab is SidebarTab.Preset

        val editingName = activeColorTarget == ColorTarget.NAME
        val activeTargetEnabled = isPartEnabled(activeColorTarget)
        val canEditTarget = isCustomTab && activeTargetEnabled
        val shownStyle = activeEffectiveStyle()
        val shownEffect = shownStyle.effect
        val shownColors = shownStyle.colors

        customEditorScroll.setHidden(isPresetTab)
        customEditorScrollbar.setHidden(isPresetTab)
        presetEditorPanel.setHidden(!isPresetTab)
        partControlBar.setHidden(editingName)
        partControlBar.constrain {
            y = SiblingConstraint(if (editingName) 0f else 4f)
            height = (if (editingName) 0f else 14f).pixels()
        }
        if (!editingName) {
            val labelText = if (activeTargetEnabled) {
                "Editing: ${activeColorTarget.label}"
            } else {
                "${activeColorTarget.label} (Off)"
            }
            partControlLabel.setText(labelText)
            partControlLabel.setColor((if (canEditTarget) UIScheme.primaryTextColor else UIScheme.disabledTextColor).toConstraint())
            partSyncCheckbox.isEnabled = canEditTarget
            partSyncCheckbox.state = getPartStyle(activeColorTarget) == null
        }

        for ([effect, btn] in effectButtons) {
            val isSelected = isCustomTab && activeTargetEnabled && shownEffect == effect
            btn.disabled = !canEditTarget
            btn.colors {
                primaryColor = (if (isSelected) UIScheme.cosmeticsActiveBg else UIScheme.cosmeticsCardBg).toConstraint()
                hoverColor = (if (isSelected) UIScheme.cosmeticsActiveHoverBg else UIScheme.cosmeticsCardHoverBg).toConstraint()
                disabledColor = (if (isSelected) UIScheme.cosmeticsActiveBg else UIScheme.cosmeticsIconDisabledBg).toConstraint()
                textColor = UIScheme.primaryTextColor.toConstraint()
                secondaryTextColor = (if (isSelected) UIScheme.primaryTextColor else UIScheme.disabledTextColor).toConstraint()
            }
        }

        boldCheckbox.isEnabled = canEditTarget
        italicCheckbox.isEnabled = canEditTarget
        mentionsCheckbox.isEnabled = isCustomTab

        boldCheckbox.state = activeTargetEnabled && hasFlag(activeColorTarget.boldBit)
        italicCheckbox.state = activeTargetEnabled && hasFlag(activeColorTarget.italicBit)
        mentionsCheckbox.state = hasFlag(CosmeticPartFlags.STYLE_MENTIONS)

        syncPartCards(isCustomTab)

        val presetCheckboxes = listOf(
            presetLevelCheckbox to CosmeticPartFlags.STYLE_LEVEL,
            presetLevelBracketsCheckbox to CosmeticPartFlags.STYLE_LEVEL_BRACKETS,
            presetRankCheckbox to CosmeticPartFlags.STYLE_RANK,
            presetRankPlusCheckbox to CosmeticPartFlags.STYLE_RANK_PLUS,
            presetEmblemCheckbox to CosmeticPartFlags.STYLE_EMBLEM,
            presetMentionsCheckbox to CosmeticPartFlags.STYLE_MENTIONS
        )
        for ([checkbox, bit] in presetCheckboxes) {
            val allowed = CosmeticPartFlags.has(presetAllowed, bit)
            checkbox.isEnabled = allowed
            checkbox.state = allowed && hasFlag(bit)
        }

        speedSlider.setValue(shownStyle.effectiveSpeedPercent, notify = false)
        speedSlider.isEnabled = canEditTarget && shownEffect.isAnimated

        spreadSlider.setValue(shownStyle.effectiveSpreadPercent, notify = false)
        spreadSlider.isEnabled = canEditTarget && (shownEffect == CosmeticEffect.WAVE || shownEffect == CosmeticEffect.RAINBOW)

        if (draft.prefixEmojiId != renderedPrefixEmojiId) {
            renderedPrefixEmojiId = draft.prefixEmojiId
            refreshEmojiSlot(prefixEmojiContent, draft.prefixEmojiId)
        }
        if (draft.suffixEmojiId != renderedSuffixEmojiId) {
            renderedSuffixEmojiId = draft.suffixEmojiId
            refreshEmojiSlot(suffixEmojiContent, draft.suffixEmojiId)
        }

        val presetBadges = selectedPreset?.effectiveBadgeEmojiIds.orEmpty()
        presetBadgeSection.setHidden(presetBadges.isEmpty())
        val shownPresetPrefix = selectedPreset?.resolveBadge(draft.prefixEmojiId, draft.presetPrefixBadge)
        if (shownPresetPrefix != renderedPresetPrefixEmojiId) {
            renderedPresetPrefixEmojiId = shownPresetPrefix
            refreshEmojiSlot(presetPrefixEmojiContent, shownPresetPrefix)
        }
        val shownPresetSuffix = selectedPreset?.resolveBadge(draft.suffixEmojiId, draft.presetSuffixBadge)
        if (shownPresetSuffix != renderedPresetSuffixEmojiId) {
            renderedPresetSuffixEmojiId = shownPresetSuffix
            refreshEmojiSlot(presetSuffixEmojiContent, shownPresetSuffix)
        }

        val multi = shownEffect.usesMultipleColors
        addColorButton.setHidden(!multi)
        removeColorButton.setHidden(!multi)
        addColorButton.disabled = !canEditTarget || !multi || shownColors.size >= NameStyle.MAX_COLORS
        removeColorButton.disabled = !canEditTarget || !multi || shownColors.size <= NameStyle.MIN_MULTI_COLORS
        colorStopsContainer.constrain {
            width = if (multi) max(20.pixels(), 100.percent() - 40.pixels()) else 100.percent()
        }
        if (rebuildColorStops) {
            rebuildColorStopChips()
        }
        colorPicker.isEnabled = canEditTarget && shownEffect.usesColors
        if (updatePicker) {
            val idx = selectedColorIndex.coerceIn(0, (shownColors.size - 1).coerceAtLeast(0))
            val slotRgb = shownColors.getOrElse(idx) { defaultRgb }
            colorPicker.setColorRgb(slotRgb, notify = false)
        }

        resetButton.disabled = isSaving || effectiveDraft == null
        val lockMessage = applyLockReason(effectiveDraft)
        applyButton.disabled = isSaving || lockMessage != null || !hasPendingChanges(effectiveDraft, defaultRgb)
        if (applyLockMessage != lockMessage) {
            applyLockMessage = lockMessage
            val tooltipLines = lockMessage?.let(::lockTooltipLines).orEmpty()
            applyLockTooltip.tooltip = { tooltipLines }
            applyLockTooltip.setHidden(lockMessage == null)
        }
    }

    private fun hasPendingChanges(
        effectiveDraft: PlayerCosmeticSelection?,
        defaultRgb: Int
    ): Boolean {
        val effectiveApplied = canonicalizeSelection(CosmeticsManager.localSelection, defaultRgb)
        return effectiveDraft != effectiveApplied
    }

    private fun cleanFlagsForCustom(flags: Int): Int {
        var clean = flags and CosmeticPartFlags.ALL_VALID_MASK
        for (target in ColorTarget.entries) {
            if (target == ColorTarget.NAME) continue
            if (!CosmeticPartFlags.has(clean, target.enabledBit)) {
                clean = clean and target.boldBit.inv() and target.italicBit.inv()
            }
        }
        return clean
    }

    private fun canonicalizePartStyle(style: CosmeticPartStyle, cleanDefault: Int): CosmeticPartStyle {
        val cleanColors = style.colors
            .take(NameStyle.MAX_COLORS)
            .map { it and NameStyle.RGB_MASK }
            .ifEmpty { listOf(cleanDefault) }
        val effectiveColors = when {
            !style.effect.usesColors -> emptyList()
            !style.effect.usesMultipleColors -> listOf(cleanColors[0])
            cleanColors.size < NameStyle.MIN_MULTI_COLORS -> listOf(cleanColors[0], NameStyle.DEFAULT_SECONDARY_RGB)
            else -> cleanColors
        }
        val usesSpread = style.effect == CosmeticEffect.WAVE || style.effect == CosmeticEffect.RAINBOW
        val speed = if (style.effect.isAnimated) {
            style.effectiveSpeedPercent.takeIf { it != NameStyle.DEFAULT_SPEED_PERCENT }
        } else {
            null
        }
        val spread = if (usesSpread) {
            style.effectiveSpreadPercent.takeIf { it != NameStyle.DEFAULT_SPREAD_PERCENT }
        } else {
            null
        }
        return CosmeticPartStyle(
            effect = style.effect,
            colors = effectiveColors,
            speedPercent = speed,
            spreadPercent = spread
        )
    }

    private fun isEffectivelyDefault(selection: PlayerCosmeticSelection, defaultRgb: Int): Boolean {
        if (selection.mode != CosmeticMode.CUSTOM) return false
        val cleanDefault = defaultRgb and NameStyle.RGB_MASK
        val primary = (selection.colors.firstOrNull() ?: cleanDefault) and NameStyle.RGB_MASK
        val cleanFlags = cleanFlagsForCustom(selection.flags)
        val cleanParts = CosmeticPartFlags.filterPartStyles(selection.parts, cleanFlags)
        return selection.effect == CosmeticEffect.SOLID &&
            primary == cleanDefault &&
            cleanFlags == 0 &&
            cleanParts.isNullOrEmpty() &&
            selection.prefixEmojiId.isNullOrBlank() &&
            selection.suffixEmojiId.isNullOrBlank()
    }

    private fun canonicalizeSelection(
        selection: PlayerCosmeticSelection?,
        defaultRgb: Int
    ): PlayerCosmeticSelection? {
        if (selection == null || isEffectivelyDefault(selection, defaultRgb)) {
            return null
        }
        return when (selection.mode) {
            CosmeticMode.PRESET -> {
                // Keep an unavailable preset distinct from Reset, which deletes the selection.
                val preset = CosmeticsManager.unlocks.findPreset(selection.presetId) ?: return selection
                val resolvedPrefix = preset.resolveBadge(selection.prefixEmojiId, selection.presetPrefixBadge)
                val resolvedSuffix = preset.resolveBadge(selection.suffixEmojiId, selection.presetSuffixBadge)
                PlayerCosmeticSelection(
                    mode = CosmeticMode.PRESET,
                    presetId = preset.id,
                    flags = selection.flags and (preset.style.flags and CosmeticPartFlags.PRESET_ALLOWED_MASK),
                    parts = null,
                    prefixEmojiId = resolvedPrefix,
                    suffixEmojiId = resolvedSuffix,
                    presetPrefixBadge = resolvedPrefix != null,
                    presetSuffixBadge = resolvedSuffix != null
                )
            }
            CosmeticMode.CUSTOM -> {
                val cleanDefault = defaultRgb and NameStyle.RGB_MASK
                val cleanColors = selection.colors
                    .take(NameStyle.MAX_COLORS)
                    .map { it and NameStyle.RGB_MASK }
                    .ifEmpty { listOf(cleanDefault) }
                val effectiveColors = when {
                    !selection.effect.usesColors -> emptyList()
                    !selection.effect.usesMultipleColors -> listOf(cleanColors[0])
                    cleanColors.size < NameStyle.MIN_MULTI_COLORS -> listOf(cleanColors[0], NameStyle.DEFAULT_SECONDARY_RGB)
                    else -> cleanColors
                }
                val usesSpread = selection.effect == CosmeticEffect.WAVE || selection.effect == CosmeticEffect.RAINBOW
                val cleanFlags = cleanFlagsForCustom(selection.flags)
                val cleanParts = CosmeticPartFlags.filterPartStyles(selection.parts, cleanFlags)
                    ?.mapValues { [_, partStyle] -> canonicalizePartStyle(partStyle, cleanDefault) }
                    ?.takeIf { it.isNotEmpty() }
                PlayerCosmeticSelection(
                    mode = CosmeticMode.CUSTOM,
                    presetId = null,
                    effect = selection.effect,
                    colors = effectiveColors,
                    flags = cleanFlags,
                    parts = cleanParts,
                    speedPercent = if (selection.effect.isAnimated) {
                        selection.speedPercent.coerceIn(NameStyle.MIN_SPEED_PERCENT, NameStyle.MAX_SPEED_PERCENT)
                    } else {
                        NameStyle.DEFAULT_SPEED_PERCENT
                    },
                    spreadPercent = if (usesSpread) {
                        selection.spreadPercent.coerceIn(NameStyle.MIN_SPREAD_PERCENT, NameStyle.MAX_SPREAD_PERCENT)
                    } else {
                        NameStyle.DEFAULT_SPREAD_PERCENT
                    },
                    prefixEmojiId = selection.prefixEmojiId?.takeIf { it.isNotBlank() },
                    suffixEmojiId = selection.suffixEmojiId?.takeIf { it.isNotBlank() }
                )
            }
        }
    }

    private fun defaultDraftForCurrentPlayer(): PlayerCosmeticSelection =
        PlayerCosmeticSelection(
            mode = CosmeticMode.CUSTOM,
            effect = CosmeticEffect.SOLID,
            colors = listOf(resolveCurrentNameRgb())
        )

    private fun resolveCurrentNameRgb(): Int {
        val rawName = runCatching { User.getUsername() }.getOrNull().orEmpty()
        val liveDisplay = runCatching { mc.player?.displayName }.getOrNull()
        val parts = NameStyleFormatter.extractPreviewParts(liveDisplay, rawName)
        if (parts != null) {
            var foundRgb: Int? = null
            parts.nameOriginal.visualOrderText.accept { _, style, _ ->
                val rgb = style.color?.value
                if (rgb != null && foundRgb == null) {
                    foundRgb = rgb
                    return@accept false
                }
                true
            }
            foundRgb?.let { return it and NameStyle.RGB_MASK }
        }

        val info = User.hypixelPlayerInfo
        if (info != null) {
            @Suppress("DEPRECATION")
            return when {
                info.playerRank == PlayerRank.ADMIN || info.playerRank == PlayerRank.YOUTUBER -> 0xFF5555
                info.playerRank == PlayerRank.STAFF -> 0x00AA00
                info.monthlyPackageRank == MonthlyPackageRank.SUPERSTAR -> 0xFFAA00
                info.packageRank == PackageRank.MVP_PLUS || info.packageRank == PackageRank.MVP -> 0x55FFFF
                info.packageRank == PackageRank.VIP_PLUS || info.packageRank == PackageRank.VIP -> 0x55FF55
                else -> 0xAAAAAA
            }
        }
        return 0xFFFFFF
    }

    private fun activePreset(): CosmeticPreset? {
        val tab = activeTab as? SidebarTab.Preset ?: return null
        return CosmeticsManager.unlocks.findPreset(tab.id)
    }

    private fun canEditCustom(): Boolean = activeTab is SidebarTab.Custom

    private fun applyLockReason(selection: PlayerCosmeticSelection?): String? {
        if (selection == null && CosmeticsManager.localSelection != null) return null
        if (!hasSyncedFromServer) return "Waiting for cosmetics from RFU Backend..."

        val unlocks = CosmeticsManager.unlocks
        if (selection?.mode == CosmeticMode.PRESET) {
            val preset = unlocks.findPreset(selection.presetId)
            return if (preset?.unlocked == true) null
            else preset?.unlockMessage?.takeIf { it.isNotBlank() } ?: "Unlock this preset to apply it."
        }
        if (!unlocks.canUseCustom) {
            return unlocks.customUnlockMessage?.takeIf { it.isNotBlank() } ?: "Unlock Custom cosmetics to apply this style."
        }

        val lockedBadges = customBadgeLocks()
        val badgeMessage = sequenceOf(selection?.prefixEmojiId, selection?.suffixEmojiId)
            .mapNotNull { id ->
                val normalized = CosmeticEmojis.findById(id)?.id?.lowercase() ?: id?.trim()?.lowercase()
                normalized?.let { lockedBadges[it] }
            }
            .firstOrNull() ?: return null
        return badgeMessage.ifBlank { "Remove or unlock the selected emoji to apply this style." }
    }

    private fun presetEmojiCatalog(preset: CosmeticPreset): List<EmojiData> =
        preset.effectiveBadgeEmojiIds
            .mapNotNull { CosmeticEmojis.findById(it) }
            .distinctBy { it.id.lowercase() }

    private fun customEmojiCatalog(): List<EmojiData> {
        val unlocks = CosmeticsManager.unlocks
        val unlocked = unlocks.unlockedBadges
            .mapNotNull { CosmeticEmojis.findById(it) }
            .distinctBy { it.id.lowercase() }
        val unlockedIds = unlocked.mapTo(HashSet()) { it.id.lowercase() }

        val lockedBadges = customBadgeLocks()
        val lockedPresetExtras = unlocks.presets
            .asSequence()
            .flatMap { it.effectiveBadgeEmojiIds.asSequence() }
            .mapNotNull { CosmeticEmojis.findById(it) }
            .filter { emoji ->
                val id = emoji.id.lowercase()
                id !in unlockedIds && id in lockedBadges
            }
            .distinctBy { it.id.lowercase() }
            .toList()

        val catalogIds = HashSet<String>(CosmeticEmojis.catalog.size)
        val listedRest = CosmeticEmojis.catalog.filter { emoji ->
            val id = emoji.id.lowercase()
            catalogIds.add(id)
            id !in unlockedIds
        }
        val extraUnlisted = lockedPresetExtras.filterNot { it.id.lowercase() in catalogIds }
        val rest = if (extraUnlisted.isEmpty()) {
            listedRest
        } else {
            (listedRest + extraUnlisted).sortedBy { it.displayName.lowercase() }
        }
        return if (unlocked.isEmpty()) rest else unlocked + rest
    }

    private fun customBadgeLocks(): Map<String, String> = CosmeticsManager.unlocks.lockedBadges.mapKeys { (id, _) ->
        CosmeticEmojis.findById(id)?.id?.lowercase() ?: id.trim().lowercase()
    }

    private fun buildPreviewCaption(selection: PlayerCosmeticSelection?): String = when (selection?.mode) {
        null -> "Default"
        CosmeticMode.PRESET -> CosmeticsManager.unlocks.findPreset(selection.presetId)?.displayName
            ?: "Preset"
        CosmeticMode.CUSTOM -> "Custom"
    }
}
