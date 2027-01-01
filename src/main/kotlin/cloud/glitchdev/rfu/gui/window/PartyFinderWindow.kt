package cloud.glitchdev.rfu.gui.window

import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.config.categories.BackendSettings
import cloud.glitchdev.rfu.config.categories.PartySettings
import cloud.glitchdev.rfu.constants.skyblock.SkillType
import cloud.glitchdev.rfu.constants.text.TextColor
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.lifecycle.registerCloseConfigEvent
import cloud.glitchdev.rfu.events.managers.render.registerHudRenderEvent
import cloud.glitchdev.rfu.events.managers.input.registerKeybind
import cloud.glitchdev.rfu.gui.UIScheme
import cloud.glitchdev.rfu.gui.components.UIPopup
import cloud.glitchdev.rfu.events.managers.party.registerPartyListChangedEvent
import cloud.glitchdev.rfu.events.managers.party.registerPartyCreatedEvent
import cloud.glitchdev.rfu.events.managers.party.registerPartyUpdatedEvent
import cloud.glitchdev.rfu.events.managers.party.registerInfoMessageEvent
import cloud.glitchdev.rfu.events.managers.ui.registerErrorMessageEvent
import cloud.glitchdev.rfu.events.managers.progress.registerSkillXpUpdateEvent
import cloud.glitchdev.rfu.feature.Feature
import cloud.glitchdev.rfu.feature.RFUFeature
import cloud.glitchdev.rfu.feature.partyfinder.BrainFoodGuide
import cloud.glitchdev.rfu.gui.components.UIButton
import cloud.glitchdev.rfu.gui.components.UIChristmasComponent
import cloud.glitchdev.rfu.gui.components.UIHalloweenComponent
import cloud.glitchdev.rfu.gui.components.colors
import cloud.glitchdev.rfu.gui.components.elementa.JustifiedCramSiblingConstraint
import cloud.glitchdev.rfu.gui.components.elementa.RFUWrappedText
import cloud.glitchdev.rfu.gui.components.elementa.UIVanillaTooltip
import cloud.glitchdev.rfu.gui.components.elementa.group.GroupManager
import cloud.glitchdev.rfu.gui.components.partyfinder.UICreateParty
import cloud.glitchdev.rfu.gui.components.partyfinder.UIFilterArea
import cloud.glitchdev.rfu.gui.components.partyfinder.UIPartyCard
import cloud.glitchdev.rfu.gui.components.partyfinder.UIPartyPresetsModal
import cloud.glitchdev.rfu.model.party.FishingParty
import cloud.glitchdev.rfu.party.PartyFinderManager
import cloud.glitchdev.rfu.party.PartyRequirementsManager
import cloud.glitchdev.rfu.utils.Chat
import cloud.glitchdev.rfu.utils.Coroutines
import cloud.glitchdev.rfu.utils.TextUtils
import cloud.glitchdev.rfu.utils.World
import cloud.glitchdev.rfu.utils.User
import cloud.glitchdev.rfu.utils.gui.UIImages
import cloud.glitchdev.rfu.utils.gui.setHidden
import cloud.glitchdev.rfu.utils.gui.isHidden
import cloud.glitchdev.rfu.utils.network.PartyWebSocket
import gg.essential.elementa.UIComponent
import gg.essential.elementa.components.ScrollComponent
import gg.essential.elementa.components.UIBlock
import gg.essential.elementa.components.UIContainer
import gg.essential.elementa.components.UIRoundedRectangle
import gg.essential.elementa.components.UIText
import gg.essential.elementa.constraints.AspectConstraint
import gg.essential.elementa.constraints.CenterConstraint
import gg.essential.elementa.constraints.ChildBasedSizeConstraint
import gg.essential.elementa.constraints.FillConstraint
import gg.essential.elementa.constraints.ScaledTextConstraint
import gg.essential.elementa.constraints.SiblingConstraint
import gg.essential.elementa.constraints.TextAspectConstraint
import gg.essential.elementa.constraints.animation.Animations
import gg.essential.elementa.dsl.animate
import gg.essential.elementa.dsl.basicWidthConstraint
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
import kotlinx.coroutines.delay
import net.minecraft.network.chat.Component
import java.awt.Color
import kotlin.time.Duration.Companion.milliseconds

@RFUFeature
object PartyFinderWindow : BaseWindow(false), Feature {
    private val primaryColor = UIScheme.pfWindowBackground.toConstraint()
    private val headerHeight = 30.pixels
    private val filterHeight = 50.pixels
    private val spacing = UIScheme.pfSpacing
    private val smallSpacing = UIScheme.pfSmallSpacing
    private var filtersOpen = false
    private var wasFilterOpen = false
    private var creationOpen = false
    private var reloadOnCooldown = false
    private var parties : List<FishingParty> = PartyFinderManager.parties
    private var partyListItems = emptyList<UIComponent>()
    private var fullPartiesExpanded = false
    private lateinit var fullPartiesDivider: UIButton
    private var isPeeking = false
    private var filteringDirty = false
    private var pendingInfoMessage: Pair<String, Boolean>? = null
    private lateinit var peekHoverBlocker: UIContainer

    lateinit var halloweenComponent : UIHalloweenComponent
    lateinit var christmasComponent : UIChristmasComponent
    lateinit var popup: UIPopup
    private lateinit var rulesPopup: UIPopup
    lateinit var presetsModal: UIPartyPresetsModal
    lateinit var filterButton : UIButton
    private lateinit var filterActiveDot : UIRoundedRectangle
    private lateinit var filterActiveCountText : UIText
    lateinit var refreshButton : UIButton
    lateinit var filterArea : UIContainer
    lateinit var filterContainer : UIFilterArea
    lateinit var contentWrapper : UIContainer
    lateinit var creationArea : UICreateParty
    lateinit var scrollArea : ScrollComponent
    lateinit var partiesContainer : UIContainer
    private lateinit var emptyFilteredContainer : UIContainer
    private lateinit var emptyFilteredSubtext : RFUWrappedText

    private fun isWindowVisible(): Boolean = isPeeking || mc.gui.screen() === this

    private fun requestFiltering() {
        if (isWindowVisible()) {
            updateFiltering()
        } else {
            filteringDirty = true
        }
    }

    override fun onOpenWindow() {
        super.onOpenWindow()
        updateSeasonalComponents()
        newGuiScale = PartySettings.partyFinderGuiScale.scaleValue
        if (filteringDirty) {
            updateFiltering()
        }
        PartyWebSocket.requestPlayerRequisites()
        pendingInfoMessage?.let { [message, isWarning] ->
            showInfoMessage(message, isWarning)
            pendingInfoMessage = null
        }
    }

    fun updateSeasonalComponents() {
        if (::halloweenComponent.isInitialized) halloweenComponent.update()
        if (::christmasComponent.isInitialized) christmasComponent.update()
    }

    private fun showInfoMessage(message: String, isWarning: Boolean) {
        if (isWarning) popup.showWarning(message) else popup.show(message)
    }

    fun showValidationWarning(validation: PartyRequirementsManager.PartyValidationResult) {
        if (validation.containsMissingBrainFood()) {
            popup.showWarning(
                validation.getErrorMessage(),
                confirmText = "Guide me",
                cancelText = "Ok"
            ) {
                closeScreen()
                BrainFoodGuide.start()
            }
        } else {
            popup.showWarning(validation.getErrorMessage())
        }
    }

    fun showRules() {
        rulesPopup.show("Loading Party Finder rules...")
        PartyWebSocket.requestRules { rules ->
            if (!rulesPopup.isHidden()) {
                if (rules == null) {
                    rulesPopup.showWarning("Couldn't load the rules. Please try again later.")
                } else {
                    rulesPopup.show(rules.ifBlank { "No Party Finder rules have been published yet." })
                }
            }
        }
    }

    init {
        create()
        onUpdate()
    }

    override fun initializeWindow(scope: EventScope) {
        creationArea.initialize(scope)
        scope.registerErrorMessageEvent { message, origin ->
            if (origin == "/app/party/join" || origin == "/app/party/report" || origin == "/app/party/delete") {
                popup.showWarning(PartyRequirementsManager.formatServerErrorMessage(message))
            }
        }
    }

    override fun onInitialize(scope: EventScope) {
        scope.registerCloseConfigEvent {
            updateSeasonalComponents()
        }

        scope.registerPartyListChangedEvent { parties ->
            this.parties = parties
            requestFiltering()
        }

        scope.registerSkillXpUpdateEvent(SkillType.FISHING) { _, _ -> requestFiltering() }

        scope.registerPartyCreatedEvent { party ->
            if (party.user == User.getUsername()) {
                creationOpen = false
                onUpdate()
            }
        }

        scope.registerPartyUpdatedEvent { party ->
            if (party.user == User.getUsername()) {
                creationOpen = false
                onUpdate()
            }
        }

        scope.registerInfoMessageEvent { message, isWarning ->
            if (mc.gui.screen() == this) {
                showInfoMessage(message, isWarning)
            } else {
                pendingInfoMessage = message to isWarning
            }
        }

        scope.registerKeybind {
            key = { PartySettings.peekPartyFinderKeybind }
            onPress {
                if (!BackendSettings.backendAccepted) {
                    Chat.sendMessage(TextUtils.backendAcceptMessage())
                    return@onPress
                }

                if (!World.isOnAlpha) {
                    isPeeking = true
                    if (filteringDirty) {
                        updateFiltering()
                    }
                    peekHoverBlocker.unhide()
                }
                if(creationOpen) {
                    creationOpen = false
                    onUpdate()
                }
                presetsModal.setHidden(true)
                popup.setHidden(true)
                rulesPopup.setHidden(true)
                if (isPeeking) {
                    window.hoveredFloatingComponent = peekHoverBlocker
                    window.mouseMove(window)
                    clearPeekHover(window)
                }
            }
            onRelease = {
                if (isPeeking) {
                    isPeeking = false
                    peekHoverBlocker.hide(true)
                }
            }
        }

        //~ if >=26.4 'context, ticks' -> 'context, _' {
        scope.registerHudRenderEvent(50) { context, _ ->
        //~}
            if (isPeeking) {
                //~ if >=26.4 'extractRenderState(context, 0, 0, ticks)' -> 'context.extractWithoutMouse { extractRenderState(context) }' {
                context.extractWithoutMouse { extractRenderState(context) }
                //~}
            }
        }
    }

    private fun clearPeekHover(component: UIComponent) {
        component.children.toList().forEach { clearPeekHover(it) }
        component.mouseLeaveListeners.forEach { it(component) }
    }

    fun create() {
        val radius = 5f

        val background = UIRoundedRectangle(radius).constrain {
            x = CenterConstraint()
            y = CenterConstraint()
            width = 80.percent
            height = 80.percent
            color = primaryColor
        } childOf window

        halloweenComponent = UIHalloweenComponent() childOf background
        christmasComponent = UIChristmasComponent() childOf background
        updateSeasonalComponents()

        val useableArea = UIContainer().constrain {
            x = CenterConstraint()
            y = (radius/2).pixels
            width = 100.percent
            height = 100.percent - radius.pixels
        } childOf background

        createHeader(useableArea)
        createFilterArea(useableArea)

        contentWrapper = UIContainer().constrain {
            x = spacing.pixels
            y = SiblingConstraint()
            width = 100.percent - (2 * spacing - smallSpacing).pixels
            height = FillConstraint()
        } childOf useableArea effect ScissorEffect()

        createPartyCreationArea(contentWrapper)
        createPartyArea(contentWrapper)

        presetsModal = UIPartyPresetsModal(5f).childOf(window)
        presetsModal.hideModal()

        popup = UIPopup(5f, "", isBordered = true, scrollableText = true).childOf(window).colors {
            primaryColor = UIScheme.pfCardBorder.toConstraint()
            innerColor = UIScheme.pfCardBg.toConstraint()
            buttonPrimaryColor = UIScheme.pfCardBorder.toConstraint()
            buttonHoverColor = UIScheme.pfCardBorderHovered.toConstraint()
            buttonHoverTextColor = UIScheme.pfCardTitleHoverColor.toConstraint()
        }
        popup.hide(instantly = true)

        rulesPopup = UIPopup(5f, "", isBordered = true, scrollableText = true).childOf(window).colors {
            primaryColor = UIScheme.pfCardBorder.toConstraint()
            innerColor = UIScheme.pfCardBg.toConstraint()
            buttonPrimaryColor = UIScheme.pfCardBorder.toConstraint()
            buttonHoverColor = UIScheme.pfCardBorderHovered.toConstraint()
            buttonHoverTextColor = UIScheme.pfCardTitleHoverColor.toConstraint()
        }
        rulesPopup.hide(instantly = true)

        peekHoverBlocker = UIContainer().constrain {
            x = 0.pixels
            y = 0.pixels
            width = 100.percent
            height = 100.percent
        } childOf window
        peekHoverBlocker.isFloating = true
        peekHoverBlocker.hide(true)
    }

    fun createHeader(background: UIComponent) {
        val header = UIContainer().constrain {
            x = CenterConstraint()
            y = SiblingConstraint()
            width = 100.percent
            height = headerHeight
        } childOf background effect ScissorEffect()

        val textScale = 1.5f

        UIText("RFU Party Finder").constrain {
            x = spacing.pixels
            y = CenterConstraint()
            width = ScaledTextConstraint(textScale)
            height = TextAspectConstraint()
            color = UIScheme.pfTitleText.toConstraint()
        } childOf header

        val rightArea = UIContainer().constrain {
            x = spacing.pixels(true)
            y = CenterConstraint()
            width = 30.percent
            height = 100.percent - 5.pixels
        } childOf header

        val createImage = UIImages.ofResource("/assets/rfu/ui/edit.png")
        UIButton.withImage(createImage, 5f) {
            if (creationOpen && ::creationArea.isInitialized) {
                creationArea.saveSessionState()
            }
            creationOpen = !creationOpen
            onUpdate()
        }.constrain {
            x = SiblingConstraint(5f, alignOpposite = true)
            y = CenterConstraint()
            height = 100.percent
            width = AspectConstraint(1f)
        }.colors {
            primaryColor = UIScheme.pfInputBg.toConstraint()
            hoverColor = UIScheme.pfInputBgHovered.toConstraint()
        } childOf rightArea

        val filterButtonSlot = UIVanillaTooltip(tooltip = {
            val activeCount = if (::filterContainer.isInitialized) filterContainer.activeFilterCount() else 0
            if (activeCount == 0) {
                listOf(Component.literal("${TextColor.DARK_GRAY}Filters"))
            } else {
                listOf(Component.literal("${TextColor.DARK_GRAY}Filters ($activeCount active)"))
            }
        }).constrain {
            x = SiblingConstraint(2f, alignOpposite = true)
            y = CenterConstraint()
            height = 100.percent
            width = AspectConstraint(1f)
        } childOf rightArea

        val filterImage = UIImages.ofResource("/assets/rfu/ui/filter.png")
        filterButton = UIButton.withImage(filterImage, 5f) {
            filtersOpen = !filtersOpen
            onUpdate()
        }.constrain {
            x = 0.pixels
            y = 0.pixels
            height = 100.percent
            width = 100.percent
        }.colors {
            primaryColor = UIScheme.pfInputBg.toConstraint()
            hoverColor = UIScheme.pfInputBgHovered.toConstraint()
        } childOf filterButtonSlot

        filterActiveDot = UIRoundedRectangle(5.5f).constrain {
            x = (-1.5f).pixels(alignOpposite = true)
            y = (-1.5f).pixels(alignOpposite = true)
            width = ChildBasedSizeConstraint() + 2.pixels
            height = ChildBasedSizeConstraint() + 2.pixels
            color = Color(UIScheme.pfWindowBackground.red, UIScheme.pfWindowBackground.green, UIScheme.pfWindowBackground.blue).toConstraint()
        } childOf filterButton

        val filterActiveDotInner = UIRoundedRectangle(4.5f).constrain {
            x = CenterConstraint()
            y = CenterConstraint()
            width = max(9.pixels, ChildBasedSizeConstraint() + 4.pixels)
            height = 9.pixels
            color = UIScheme.pfWindowSeparator.toConstraint()
        } childOf filterActiveDot

        filterActiveCountText = UIText("", shadow = false).constrain {
            x = CenterConstraint() + 0.45f.pixels
            y = CenterConstraint() + 0.5f.pixels
            width = TextAspectConstraint()
            height = ScaledTextConstraint(0.6f)
            color = UIScheme.primaryTextColor.toConstraint()
        } childOf filterActiveDotInner
        filterActiveDot.hide(true)

        val refreshImage = UIImages.ofResource("/assets/rfu/ui/refresh.png")
        refreshButton = UIButton.withImage(refreshImage, 5f) {
            PartyWebSocket.syncParties()
            refreshButton.disabled = true
            reloadOnCooldown = true
            Coroutines.launch {
                delay(1000.milliseconds)
                reloadOnCooldown = false
                if(!creationOpen) {
                    refreshButton.disabled = false
                }
            }
        }.constrain {
            x = SiblingConstraint(2f, alignOpposite = true)
            y = CenterConstraint()
            height = 100.percent
            width = AspectConstraint(1f)
        }.colors {
            primaryColor = UIScheme.pfInputBg.toConstraint()
            hoverColor = UIScheme.pfInputBgHovered.toConstraint()
        } childOf rightArea
    }

    fun createFilterArea(background: UIComponent) {
        filterArea = UIContainer().constrain {
            x = CenterConstraint()
            y = SiblingConstraint()
            width = 100.percent
            height = 1.pixels
        } childOf background effect ScissorEffect()

        filterContainer = UIFilterArea(filterHeight) {
            onUpdate()
        }.constrain {
            x = CenterConstraint()
            y = 0.pixels
            width = 100.percent
            height = ChildBasedSizeConstraint() + smallSpacing.pixels
        } childOf filterArea

        //Separator
        UIBlock().constrain {
            x = CenterConstraint()
            y = 0.pixels(true)
            width = 100.percent - spacing.pixels
            height = 1.pixels
            color = UIScheme.pfWindowSeparator.toConstraint()
        } childOf filterArea
    }

    fun createPartyArea(background: UIComponent) {
        partiesContainer = UIContainer().constrain {
            x = CenterConstraint()
            y = SiblingConstraint()
            width = 100.percent
            height = 100.percent
        } childOf background

        scrollArea = ScrollComponent().constrain {
            x = 0.pixels
            y = smallSpacing.pixels
            width = 100.percent - smallSpacing.pixels
            height = 100.percent - smallSpacing.pixels
        } childOf partiesContainer

        val scrollBarContainer = UIContainer().constrain {
            x = 0.pixels(true)
            y = smallSpacing.pixels
            width = 3.pixels
            height = 100.percent - smallSpacing.pixels
        } childOf partiesContainer

        val scrollBar = UIRoundedRectangle(1.5f).constrain {
            x = 0.pixels
            width = 100.percent
            color = UIScheme.pfScrollBar.toConstraint()
        } childOf scrollBarContainer

        scrollArea.setScrollBarComponent(scrollBar, hideWhenUseless = true, isHorizontal = false)

        fullPartiesDivider = UIButton("", baseTextScale = 0.85f) {
            fullPartiesExpanded = !fullPartiesExpanded
            updateFiltering()
        }.constrain {
            x = JustifiedCramSiblingConstraint(2f)
            y = JustifiedCramSiblingConstraint(2f)
            width = 100.percent
            height = UIScheme.pfInputHeight.pixels
        }.colors {
            primaryColor = UIScheme.transparent.toConstraint()
            hoverColor = UIScheme.transparent.toConstraint()
            textColor = UIScheme.secondaryTextColor.toConstraint()
            hoverTextColor = UIScheme.pfCardTitleHoverColor.toConstraint()
        }

        for (right in listOf(false, true)) {
            UIBlock(UIScheme.pfCardBorder).constrain {
                x = 0.pixels(right)
                y = CenterConstraint()
                width = basicWidthConstraint {
                    val remaining = fullPartiesDivider.getWidth() - fullPartiesDivider.textArea.getWidth()
                    (remaining / 2f - smallSpacing).coerceAtLeast(0f)
                }
                height = 1.pixels
            } childOf fullPartiesDivider
        }

        emptyFilteredContainer = UIContainer().constrain {
            x = CenterConstraint()
            y = CenterConstraint()
            width = 100.percent
            height = ChildBasedSizeConstraint()
        } childOf partiesContainer

        RFUWrappedText("No parties match your filters", centered = true).constrain {
            x = CenterConstraint()
            y = 0.pixels
            width = 100.percent
            textScale = 1.1f.pixels
            color = UIScheme.pfCardTitleColor.toConstraint()
        } childOf emptyFilteredContainer

        emptyFilteredSubtext = RFUWrappedText("", centered = true).constrain {
            x = CenterConstraint()
            y = SiblingConstraint(4f)
            width = 100.percent
            textScale = 0.8f.pixels
            color = UIScheme.pfCardDescriptionColor.toConstraint()
        } childOf emptyFilteredContainer

        UIButton("Clear Filters", 4f, baseTextScale = 0.85f) {
            filterContainer.clearFilters()
        }.constrain {
            x = CenterConstraint()
            y = SiblingConstraint(8f)
            width = 80.pixels
            height = 18.pixels
        }.colors {
            primaryColor = UIScheme.pfInputBg.toConstraint()
            hoverColor = UIScheme.pfInputBgHovered.toConstraint()
            textColor = UIScheme.primaryTextColor.toConstraint()
            hoverTextColor = UIScheme.primaryTextColor.toConstraint()
        } childOf emptyFilteredContainer

        emptyFilteredContainer.hide(true)

        updateFiltering()
    }

    fun createPartyCreationArea(background: UIComponent) {
        creationArea = UICreateParty().constrain {
            x = 0.pixels
            y = SiblingConstraint()
            width = 100.percent - smallSpacing.pixels
            height = 0.pixels
        } childOf background
        creationArea.hide(instantly = true)
    }

    fun updateFiltering() {
        if (!::scrollArea.isInitialized) return
        filteringDirty = false

        val filteredParties = filterContainer.applyFilter(parties)
        val [fullParties, openParties] = filteredParties.partition { it.isFull }
        val visibleParties = if (fullPartiesExpanded) openParties + fullParties else openParties
        val showNoRequirements = visibleParties.any { party ->
            party.requisites.any { it.value && it.id != "has_killer" }
        }
        val existingCardsMap = partyListItems.filterIsInstance<UIPartyCard>().associateBy { it.party.user }
        val canPreserveHover = !isPeeking && !partiesContainer.isHidden()

        val newItems = visibleParties.mapTo(mutableListOf<UIComponent>()) { party ->
            val existingCard = existingCardsMap[party.user]
            if (existingCard?.party == party && existingCard.showNoRequirements == showNoRequirements) {
                existingCard
            } else {
                val wasHovered = canPreserveHover && existingCard?.isHovered() == true
                UIPartyCard(party, 5f, wasHovered = wasHovered, showNoRequirements = showNoRequirements).constrain {
                    x = JustifiedCramSiblingConstraint(2f)
                    y = JustifiedCramSiblingConstraint(2f)
                    width = 33.percent
                }
            }
        }

        if (fullParties.isNotEmpty()) {
            newItems.add(openParties.size, fullPartiesDivider)
        }

        if (newItems != partyListItems) {
            scrollArea.clearChildren()
            GroupManager.clearGroup("PartyCardDescription")
            GroupManager.clearGroup("PartyCardTags")
            newItems.forEach { it childOf scrollArea }
            partyListItems = newItems
        }

        if (fullParties.isNotEmpty()) {
            val arrow = if (fullPartiesExpanded) "▼" else "▶"
            val label = "$arrow Full Parties (${fullParties.size})"
            if (fullPartiesDivider.text != label) fullPartiesDivider.updateText(label)
        }

        if (::emptyFilteredContainer.isInitialized) {
            val showEmptyFiltered = parties.isNotEmpty() && filteredParties.isEmpty() && filterContainer.hasActiveFilters()
            if (showEmptyFiltered) {
                val hiddenCount = parties.size
                emptyFilteredSubtext.setText("$hiddenCount ${if (hiddenCount == 1) "party" else "parties"} hidden")
                emptyFilteredContainer.unhide(true)
            } else {
                emptyFilteredContainer.hide(true)
            }
        }
    }

    fun onUpdate() {
        if(creationOpen) {
            if(filtersOpen) {
                filtersOpen = false
                wasFilterOpen = true
            }
            creationArea.unhide()
            creationArea.setFormVisible(true)
            creationArea.animate {
                setHeightAnimation(Animations.OUT_EXP, 0.5f, 100.percent)
                onComplete {
                    partiesContainer.hide()
                }
            }
        } else {
            if(wasFilterOpen) {
                filtersOpen = true
                wasFilterOpen = false
            }
            creationArea.setFormVisible(false)
            partiesContainer.unhide()
            creationArea.animate {
                setHeightAnimation(Animations.OUT_EXP, 0.5f, 0.pixels)
                onComplete {
                    creationArea.hide()
                }
            }
        }

        filterButton.disabled = creationOpen
        if(!reloadOnCooldown) {
            refreshButton.disabled = creationOpen
        }

        val activeFilterCount = if (::filterContainer.isInitialized) filterContainer.activeFilterCount() else 0

        if (::filterActiveDot.isInitialized) {
            if (activeFilterCount > 0 && !creationOpen) {
                filterActiveCountText.setText(activeFilterCount.toString())
                filterActiveDot.unhide(true)
            } else {
                filterActiveDot.hide(true)
            }
        }

        if(filtersOpen) {
            filterButton.colors {
                textColor = UIScheme.pfFilterButtonSelected.toConstraint()
                hoverTextColor = UIScheme.pfFilterButtonSelected.toConstraint()
                primaryColor = UIScheme.pfFilterButtonSelectedBg.toConstraint()
                hoverColor = UIScheme.pfInputBgHovered.toConstraint()
            }
            filterArea.animate {
                setHeightAnimation(Animations.OUT_EXP, 0.5f, ChildBasedSizeConstraint())
            }
        } else {
            filterButton.colors {
                textColor = UIScheme.primaryTextColor.toConstraint()
                hoverTextColor = UIScheme.primaryTextColor.toConstraint()
                primaryColor = UIScheme.pfInputBg.toConstraint()
                hoverColor = UIScheme.pfInputBgHovered.toConstraint()
            }
            filterArea.animate {
                setHeightAnimation(Animations.OUT_EXP, 0.5f, 1.pixels)
            }
        }
        updateFiltering()
    }

    override fun onWindowClose() {
        if (::creationArea.isInitialized) {
            creationArea.saveSessionState()
        }
    }
}
