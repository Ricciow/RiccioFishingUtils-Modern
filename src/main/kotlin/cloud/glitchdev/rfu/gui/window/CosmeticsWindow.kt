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
import cloud.glitchdev.rfu.gui.components.cosmetics.UIEmojiSlot
import cloud.glitchdev.rfu.gui.components.cosmetics.UILockIcon
import cloud.glitchdev.rfu.gui.components.cosmetics.UINamePreview
import cloud.glitchdev.rfu.gui.components.cosmetics.UIPartSelector
import cloud.glitchdev.rfu.gui.components.cosmetics.UIPresetEditorPanel
import cloud.glitchdev.rfu.gui.components.cosmetics.UISavedStylesModal
import cloud.glitchdev.rfu.gui.components.cosmetics.UISlider
import cloud.glitchdev.rfu.gui.components.cosmetics.lockTooltipLines
import cloud.glitchdev.rfu.gui.components.elementa.BoundingBoxConstraint
import cloud.glitchdev.rfu.gui.components.elementa.UIVanillaTooltip
import cloud.glitchdev.rfu.model.cosmetics.CosmeticColorTarget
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

object CosmeticsWindow : BaseWindow() {

    private sealed interface SidebarTab {
        data object Custom : SidebarTab
        data class Preset(val id: String) : SidebarTab
    }

    private var draft: PlayerCosmeticSelection = CosmeticsManager.localSelection ?: PlayerCosmeticSelection()
    private var hasSyncedDefaultColor: Boolean = CosmeticsManager.localSelection != null
    private var hasSyncedFromServer: Boolean = CosmeticsManager.hasSyncedPersonalState
    var isOpen: Boolean = false
        private set
    private var isSaving: Boolean = false
    private var statusMessage: String? = null
    private var statusIsError: Boolean = false
    private var activeTab: SidebarTab = initialTabFromSelection(CosmeticsManager.localSelection)
    private var activeColorTarget: CosmeticColorTarget = CosmeticColorTarget.NAME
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
    private lateinit var presetEditorPanel: UIPresetEditorPanel
    private lateinit var emojiPickerOverlay: UIEmojiPickerOverlay
    private lateinit var savedStylesButton: UIButton
    private lateinit var savedStylesModal: UISavedStylesModal

    private val sidebarButtons = LinkedHashMap<SidebarTab, UIButton>()
    private var renderedPresetSignature: List<String> = emptyList()
    private val effectButtons = LinkedHashMap<CosmeticEffect, UIButton>()

    private lateinit var prefixEmojiSlot: UIEmojiSlot
    private lateinit var suffixEmojiSlot: UIEmojiSlot
    private lateinit var partSelector: UIPartSelector
    private lateinit var boldCheckbox: UICheckbox
    private lateinit var italicCheckbox: UICheckbox
    private lateinit var mentionsCheckbox: UICheckbox
    private lateinit var speedSlider: UISlider
    private lateinit var spreadSlider: UISlider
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
        isOpen = true
        CosmeticsWebSocket.requestPersonalState()
        emojiPickerOverlay.close()
        savedStylesModal.close()
        namePreview.refreshPlayerContext()
        chatPreview.refreshPlayerContext()
        if (!hasSyncedDefaultColor && CosmeticsManager.localSelection == null) {
            draft = defaultDraftForCurrentPlayer()
            colorPicker.resetSelection()
            hasSyncedDefaultColor = true
        }
        rebuildSidebarButtonsIfNeeded()
        syncUiFromDraft(rebuildColorStops = true)
    }

    override fun onWindowClose() {
        isOpen = false
        if (::colorPicker.isInitialized) {
            colorPicker.cancelDrag()
        }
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
            if (::colorPicker.isInitialized) {
                colorPicker.resetSelection()
            }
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
        return isOpen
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
            activeColorTarget = CosmeticColorTarget.NAME
            colorPicker.resetSelection()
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

        prefixEmojiSlot = UIEmojiSlot(
            label = "Before:",
            onClear = {
                if (!canEditCustom() || draft.prefixEmojiId == null) return@UIEmojiSlot
                draft = draft.copy(mode = CosmeticMode.CUSTOM, presetId = null, prefixEmojiId = null)
                syncUiFromDraft(updatePicker = false)
            },
            onOpen = {
                if (!canEditCustom()) return@UIEmojiSlot
                emojiPickerOverlay.open("Before Name Emoji", draft.prefixEmojiId, customEmojiCatalog(), customBadgeLocks()) { selectedId ->
                    draft = draft.copy(mode = CosmeticMode.CUSTOM, presetId = null, prefixEmojiId = selectedId)
                    syncUiFromDraft(updatePicker = false)
                }
            }
        ).constrain {
            x = 0.pixels()
            y = 0.pixels()
            width = 50.percent() - 3.pixels()
            height = 100.percent()
        } childOf emojisRow

        suffixEmojiSlot = UIEmojiSlot(
            label = "After:",
            onClear = {
                if (!canEditCustom() || draft.suffixEmojiId == null) return@UIEmojiSlot
                draft = draft.copy(mode = CosmeticMode.CUSTOM, presetId = null, suffixEmojiId = null)
                syncUiFromDraft(updatePicker = false)
            },
            onOpen = {
                if (!canEditCustom()) return@UIEmojiSlot
                emojiPickerOverlay.open("After Name Emoji", draft.suffixEmojiId, customEmojiCatalog(), customBadgeLocks()) { selectedId ->
                    draft = draft.copy(mode = CosmeticMode.CUSTOM, presetId = null, suffixEmojiId = selectedId)
                    syncUiFromDraft(updatePicker = false)
                }
            }
        ).constrain {
            x = 0.pixels(alignOpposite = true)
            y = 0.pixels()
            width = 50.percent() - 3.pixels()
            height = 100.percent()
        } childOf emojisRow

        UIText("Parts").constrain {
            x = 0.pixels()
            y = SiblingConstraint(5f)
            width = TextAspectConstraint()
            height = (9f * 0.85f).pixels()
            color = UIScheme.secondaryTextColor.toConstraint()
        } childOf content

        partSelector = UIPartSelector(
            onSelectTarget = { target ->
                if (!canEditCustom() || activeColorTarget == target) return@UIPartSelector
                activeColorTarget = target
                colorPicker.resetSelection()
                syncUiFromDraft(updatePicker = true, rebuildColorStops = true)
            },
            onTogglePart = { target, checked ->
                if (!canEditCustom()) return@UIPartSelector
                draft = draft.copy(
                    mode = CosmeticMode.CUSTOM,
                    presetId = null,
                    flags = setFlag(target.enabledBit, checked)
                )
                syncUiFromDraft(updatePicker = true, rebuildColorStops = true)
            },
            onResetPartStyle = { target ->
                if (!canEditCustom() || !isPartEnabled(target) || getPartStyle(target) == null) {
                    false
                } else {
                    setPartStyle(target, null)
                    if (activeColorTarget == target) {
                        colorPicker.resetSelection()
                    }
                    syncUiFromDraft(updatePicker = true, rebuildColorStops = true)
                    true
                }
            },
            onToggleSyncColor = { checked ->
                val target = activeColorTarget
                if (!canEditCustom() || target == CosmeticColorTarget.NAME || !isPartEnabled(target)) return@UIPartSelector
                if (checked) {
                    setPartStyle(target, null)
                } else {
                    setPartStyle(target, nameStyleSnapshot())
                }
                colorPicker.resetSelection()
                syncUiFromDraft(updatePicker = true, rebuildColorStops = true)
            }
        ).constrain {
            x = 0.pixels()
            y = SiblingConstraint(3f)
            width = 100.percent()
        } childOf content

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

        colorPicker = UIColorPicker(draft.colors.ifEmpty { listOf(NameStyle.DEFAULT_PRIMARY_RGB) }) { updatedColors ->
            if (!canEditActiveTarget()) return@UIColorPicker
            val currentStyle = activeEffectiveStyle()
            if (!currentStyle.effect.usesColors) return@UIColorPicker
            mutateActiveStyle { it.copy(colors = updatedColors) }
            syncUiFromDraft(updatePicker = false, rebuildColorStops = false)
        }.constrain {
            x = 0.pixels()
            y = SiblingConstraint(5f)
            width = 100.percent()
            height = 104.pixels()
        } childOf content

        presetEditorPanel = UIPresetEditorPanel(
            onToggleFlag = { bit, checked ->
                val preset = activePreset() ?: return@UIPresetEditorPanel
                if (!CosmeticPartFlags.has(preset.style.flags, bit)) return@UIPresetEditorPanel
                draft = draft.copy(mode = CosmeticMode.PRESET, presetId = preset.id, flags = setFlag(bit, checked))
                syncUiFromDraft(updatePicker = false)
            },
            onOpenPrefixEmoji = {
                val preset = activePreset() ?: return@UIPresetEditorPanel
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
            },
            onClearPrefixEmoji = {
                val preset = activePreset() ?: return@UIPresetEditorPanel
                if (preset.resolveBadge(draft.prefixEmojiId, draft.presetPrefixBadge) == null) return@UIPresetEditorPanel
                draft = draft.copy(mode = CosmeticMode.PRESET, presetId = preset.id, prefixEmojiId = null, presetPrefixBadge = false)
                syncUiFromDraft(updatePicker = false)
            },
            onOpenSuffixEmoji = {
                val preset = activePreset() ?: return@UIPresetEditorPanel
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
            },
            onClearSuffixEmoji = {
                val preset = activePreset() ?: return@UIPresetEditorPanel
                if (preset.resolveBadge(draft.suffixEmojiId, draft.presetSuffixBadge) == null) return@UIPresetEditorPanel
                draft = draft.copy(mode = CosmeticMode.PRESET, presetId = preset.id, suffixEmojiId = null, presetSuffixBadge = false)
                syncUiFromDraft(updatePicker = false)
            }
        ).constrain {
            x = 7.pixels()
            y = 7.pixels()
            width = 100.percent() - 14.pixels()
            height = 100.percent() - 14.pixels()
        } childOf editorContentLayer
        emojiPickerOverlay = UIEmojiPickerOverlay() childOf editorBg
        emojiPickerOverlay.setHidden(true)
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
            activeColorTarget = CosmeticColorTarget.NAME
            colorPicker.resetSelection()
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

    private fun hasFlag(bit: Int): Boolean = CosmeticPartFlags.has(draft.flags, bit)

    private fun setFlag(bit: Int, enabled: Boolean): Int = CosmeticPartFlags.with(draft.flags, bit, enabled)

    private fun isPartEnabled(target: CosmeticColorTarget): Boolean =
        target == CosmeticColorTarget.NAME || hasFlag(target.enabledBit)

    private fun canEditActiveTarget(): Boolean =
        canEditCustom() && isPartEnabled(activeColorTarget)

    private fun getPartStyle(target: CosmeticColorTarget): CosmeticPartStyle? =
        target.key?.let { draft.parts?.get(it) }

    private fun nameStyleSnapshot(): CosmeticPartStyle = CosmeticPartStyle(
        effect = draft.effect,
        colors = draft.colors.ifEmpty { listOf(resolveCurrentNameRgb()) },
        speedPercent = draft.speedPercent,
        spreadPercent = draft.spreadPercent
    )

    private fun activeEffectiveStyle(): CosmeticPartStyle =
        if (activeColorTarget == CosmeticColorTarget.NAME) {
            nameStyleSnapshot()
        } else {
            getPartStyle(activeColorTarget) ?: nameStyleSnapshot()
        }

    private fun setPartStyle(target: CosmeticColorTarget, style: CosmeticPartStyle?) {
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
        if (target == CosmeticColorTarget.NAME) {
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

    private fun selectSidebarTab(tab: SidebarTab) {
        emojiPickerOverlay.close()
        clearStatus()
        activeTab = tab
        activeColorTarget = CosmeticColorTarget.NAME
        colorPicker.resetSelection()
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
        syncUiFromDraft(rebuildColorStops = true)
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
        val isPresetTab = activeTab is SidebarTab.Preset

        val activeTargetEnabled = isPartEnabled(activeColorTarget)
        val canEditTarget = isCustomTab && activeTargetEnabled
        val shownStyle = activeEffectiveStyle()
        val shownEffect = shownStyle.effect
        val shownColors = shownStyle.colors

        customEditorScroll.setHidden(isPresetTab)
        customEditorScrollbar.setHidden(isPresetTab)
        presetEditorPanel.setHidden(!isPresetTab)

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

        partSelector.sync(draft, activeColorTarget, isCustomTab, defaultRgb)
        presetEditorPanel.sync(selectedPreset, draft)

        speedSlider.setValue(shownStyle.effectiveSpeedPercent, notify = false)
        speedSlider.isEnabled = canEditTarget && shownEffect.isAnimated

        spreadSlider.setValue(shownStyle.effectiveSpreadPercent, notify = false)
        spreadSlider.isEnabled = canEditTarget && (shownEffect == CosmeticEffect.WAVE || shownEffect == CosmeticEffect.RAINBOW)

        prefixEmojiSlot.setEmoji(draft.prefixEmojiId)
        suffixEmojiSlot.setEmoji(draft.suffixEmojiId)

        colorPicker.setState(
            colors = shownColors.ifEmpty { listOf(defaultRgb) },
            multiColor = shownEffect.usesMultipleColors,
            enabled = canEditTarget && shownEffect.usesColors,
            updatePicker = updatePicker,
            rebuildStops = rebuildColorStops
        )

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
        for (target in CosmeticColorTarget.entries) {
            if (target == CosmeticColorTarget.NAME) continue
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
