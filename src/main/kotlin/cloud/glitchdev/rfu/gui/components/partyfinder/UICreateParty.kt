package cloud.glitchdev.rfu.gui.components.partyfinder

import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.constants.fishing.FishingIslands
import cloud.glitchdev.rfu.constants.skyblock.Skills
import cloud.glitchdev.rfu.constants.text.TextColor
import cloud.glitchdev.rfu.data.party.PartyPresetsManager
import cloud.glitchdev.rfu.data.other.data.PartyPresetData
import cloud.glitchdev.rfu.gui.components.UIButton
import cloud.glitchdev.rfu.gui.components.UIPopup
import cloud.glitchdev.rfu.gui.components.UISuggestionBanner
import cloud.glitchdev.rfu.gui.components.textinput.UIDecoratedTextInput
import cloud.glitchdev.rfu.gui.components.textinput.ColorCodeText
import cloud.glitchdev.rfu.gui.components.dropdown.UIDropdown
import cloud.glitchdev.rfu.gui.components.dropdown.UIDropdownCard
import cloud.glitchdev.rfu.gui.components.textinput.UIWrappedDecoratedTextInput
import cloud.glitchdev.rfu.model.data.DataOption
import cloud.glitchdev.rfu.model.party.FishingParty
import cloud.glitchdev.rfu.model.party.PartyTypeOption
import cloud.glitchdev.rfu.party.PartyRequirementsManager
import cloud.glitchdev.rfu.utils.Party
import cloud.glitchdev.rfu.utils.User
import cloud.glitchdev.rfu.utils.dsl.compact
import cloud.glitchdev.rfu.utils.dsl.removeFormatting
import cloud.glitchdev.rfu.utils.network.PartyWebSocket
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.connection.registerLocationEvent
import cloud.glitchdev.rfu.events.managers.party.registerMyPartyChangedEvent
import cloud.glitchdev.rfu.events.managers.ui.registerErrorMessageEvent
import cloud.glitchdev.rfu.utils.Coroutines
import cloud.glitchdev.rfu.utils.World
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlin.jvm.optionals.getOrNull
import cloud.glitchdev.rfu.gui.UIScheme
import cloud.glitchdev.rfu.gui.components.colors
import cloud.glitchdev.rfu.gui.components.elementa.BoundingBoxConstraint
import cloud.glitchdev.rfu.gui.components.elementa.CopyComponentSizeConstraint
import cloud.glitchdev.rfu.gui.components.elementa.CramAwareMaxSizeConstraint
import cloud.glitchdev.rfu.gui.window.PartyFinderWindow
import cloud.glitchdev.rfu.utils.gui.isHidden
import cloud.glitchdev.rfu.utils.gui.setHidden
import cloud.glitchdev.rfu.utils.network.WebSocketClient
import gg.essential.elementa.UIComponent
import gg.essential.elementa.components.ScrollComponent
import gg.essential.elementa.components.UIContainer
import gg.essential.elementa.components.UIRoundedRectangle
import gg.essential.elementa.components.UIText
import gg.essential.elementa.constraints.CenterConstraint
import gg.essential.elementa.constraints.ChildBasedSizeConstraint
import gg.essential.elementa.constraints.CramSiblingConstraint
import gg.essential.elementa.constraints.ScaledTextConstraint
import gg.essential.elementa.constraints.SiblingConstraint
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
import net.minecraft.network.chat.Component
import java.awt.Color
import kotlin.time.Duration.Companion.milliseconds

class UICreateParty : UIContainer() {
    private val popup: UIPopup get() = PartyFinderWindow.popup
    private var party: FishingParty = PartyWebSocket.myParty ?: loadInitialParty()
    private var lastKnownIsland: FishingIslands? = null

    private fun loadInitialParty(): FishingParty {
        val blank = FishingParty.blankParty()
        val entry = PartyPresetsManager.getEntry()
        entry.lastPartyState?.applyTo(blank)
        return blank
    }

    fun saveSessionState() {
        if (!::titleField.isInitialized) return
        updatePartyModel()
        val entry = PartyPresetsManager.getEntry()
        val state = entry.lastPartyState ?: PartyPresetData()
        state.copyFrom(party, "last_session")
        entry.lastPartyState = state
        PartyPresetsManager.saveEntry(entry)
    }

    private lateinit var titleField: UIDecoratedTextInput
    private lateinit var descriptionField: UIWrappedDecoratedTextInput
    private lateinit var islandField: UIDropdown
    private lateinit var levelField: UIDecoratedTextInput
    private lateinit var overflowField: UIDecoratedTextInput
    private lateinit var maxPlayersField: UIDecoratedTextInput
    private val partyTypeToggles = linkedMapOf<PartyTypeOption, UIToggleCard>()
    private val partyTypeSlots = linkedMapOf<PartyTypeOption, UIComponent>()
    private val suggestionBanners = linkedMapOf<PartyTypeOption, UISuggestionBanner>()
    private val dismissedSuggestions = mutableSetOf<PartyTypeOption>()
    private var eventScope: EventScope? = null
    private var suggestionDebounceJob: Job? = null
    private var isFormVisible = false
    private lateinit var killerToggle: UIToggleCard
    private lateinit var endermanToggle: UIToggleCard
    private lateinit var brainFoodToggle: UIToggleCard
    private lateinit var bloodshotToggle: UIToggleCard
    private lateinit var witherImpactToggle: UIToggleCard
    private lateinit var frozenBlazeToggle: UIToggleCard
    private lateinit var bobbinTimeSelector: UIDropdownCard
    private lateinit var buttonWrapper: UIContainer
    private lateinit var presetsButton: UIButton
    private lateinit var submitButton: UIButton
    private lateinit var deleteButton: UIButton
    private var lastSubmitTime = 0L

    init {
        create()
    }

    fun initialize(scope: EventScope) {
        eventScope = scope
        scope.onClose {
            suggestionDebounceJob?.cancel()
            suggestionDebounceJob = null
            eventScope = null
        }

        val currentParty = PartyWebSocket.myParty
        if (currentParty != null && currentParty !== party) {
            party = currentParty
            updateFields()
        } else {
            updateButtonLabel()
        }
        if (World.island != lastKnownIsland) updateIsland(World.island)

        scope.registerErrorMessageEvent { message, origin ->
            if (!this.isHidden() && (origin == "/app/party/publish" || origin == "/app/party/edit")) {
                popup.showWarning(PartyRequirementsManager.formatServerErrorMessage(message))
                submitButton.disabled = false
            }
        }

        scope.registerMyPartyChangedEvent { updatedParty ->
            if (updatedParty != null) {
                party = updatedParty
                updateFields()
            } else {
                updateButtonLabel()
            }
        }

        scope.registerLocationEvent { event ->
            updateIsland(event.map.getOrNull()?.let(FishingIslands::findIslandObject))
        }
    }

    private fun updateIsland(island: FishingIslands?) {
        lastKnownIsland = island
        if (PartyWebSocket.myParty != null || island == null || island == FishingIslands.OTHER ||
            island == FishingIslands.NOT_SB || island == FishingIslands.UNKNOWN || party.island == island
        ) return

        party.island = island
        islandField.setSelected(island.toDataOption())
        updatePartyTypeVisibility(island)
    }

    private fun create() {
        val border = UIRoundedRectangle(5f).constrain {
            x = CenterConstraint()
            y = UIScheme.pfSmallSpacing.pixels
            width = 100.percent()
            height = max(0.pixels, 100.percent() - UIScheme.pfSmallSpacing.pixels)
            color = UIScheme.pfCardBorder.toConstraint()
        } childOf this

        val innerContainer = UIRoundedRectangle(5f).constrain {
            x = CenterConstraint()
            y = CenterConstraint()
            width = max(0.pixels, 100.percent() - (UIScheme.pfCardBorderWidth * 2).pixels())
            height = max(0.pixels, 100.percent() - (UIScheme.pfCardBorderWidth * 2).pixels())
            color = UIScheme.pfCardBg.toConstraint()
        } childOf border effect ScissorEffect()

        val formContainer = ScrollComponent().constrain {
            x = CenterConstraint()
            y = CenterConstraint()
            width = 96.percent()
            height = 96.percent()
        } childOf innerContainer

        createRow1(formContainer)
        createRow2(formContainer)
        createRow3(formContainer)
        createPartyTypeSection(formContainer)
        createRequirementsSection(formContainer)
        createSubmitButton(formContainer)

        updateButtonLabel()
        setupInteractions()

        updatePartyTypeVisibility(party.island)
    }

    private fun createRow1(parent: UIContainer) {
        val row1 = UIContainer().constrain {
            x = 0.pixels()
            y = SiblingConstraint(5f)
            width = 100.percent()
            height = BoundingBoxConstraint()
        } childOf parent

        val titleGroup = UIContainer().constrain {
            x = 0.pixels()
            y = 0.pixels()
            width = 65.percent() - 2.pixels()
            height = ChildBasedSizeConstraint()
        } childOf row1

        createLabel("TITLE", titleGroup, 0f)
        titleField = UIDecoratedTextInput("Party Title", 2f, allowColors = true).constrain {
            x = 0.pixels()
            y = SiblingConstraint(UIScheme.pfLabelSpacing)
            width = 100.percent()
            height = UIScheme.pfInputHeight.pixels()
        }.colors {
            primaryColor = UIScheme.pfInputBg.toConstraint()
            hoverColor = UIScheme.pfInputBgHovered.toConstraint()
        } childOf titleGroup
        titleField.setText(party.title)

        val islandGroup = UIContainer().constrain {
            x = SiblingConstraint(5f)
            y = 0.pixels()
            width = 35.percent() - 3.pixels()
            height = ChildBasedSizeConstraint()
        } childOf row1

        createLabel("ISLAND", islandGroup, 0f)
        islandField = UIDropdown(FishingIslands.toDataOptions(), 0, 2f).constrain {
            x = 0.pixels()
            y = SiblingConstraint(UIScheme.pfLabelSpacing)
            width = 100.percent()
            height = UIScheme.pfInputHeight.pixels()
        }.colors {
            primaryColor = UIScheme.pfInputBg.toConstraint()
            hoverColor = UIScheme.pfInputBgHovered.toConstraint()
            selectedColor = UIScheme.pfDropdownSelected.toConstraint()
            optionColor = UIScheme.pfDropdownOptionBg.toConstraint()
        } childOf islandGroup
        islandField.setSelected(party.island.toDataOption())
    }

    private fun createRow2(parent: UIContainer) {
        createLabel("DESCRIPTION", parent, UIScheme.pfSectionSpacing)
        descriptionField = UIWrappedDecoratedTextInput("Party Description", 2f, allowColors = true).constrain {
            x = 0.pixels()
            y = SiblingConstraint(UIScheme.pfLabelSpacing)
            width = 100.percent()
            height = UIScheme.pfDescriptionHeight.pixels()
        }.colors {
            primaryColor = UIScheme.pfInputBg.toConstraint()
            hoverColor = UIScheme.pfInputBgHovered.toConstraint()
        } childOf parent

        val descriptionCount = UIText("", shadow = false).constrain {
            x = UIScheme.pfCardSmallPadding.pixels(alignOpposite = true)
            y = UIScheme.pfLabelSpacing.pixels(alignOpposite = true)
            width = TextAspectConstraint()
            height = ScaledTextConstraint(UIScheme.pfLabelScale)
            color = UIScheme.secondaryTextColor.toConstraint()
        } childOf descriptionField

        descriptionField.textInput.constrain {
            y = UIScheme.pfLabelSpacing.pixels()
            height = max(0.pixels(), 100.percent() - CopyComponentSizeConstraint(descriptionCount) - (2 * UIScheme.pfLabelSpacing + UIScheme.pfCardTinyPadding).pixels())
        }

        descriptionField.onChange = { text ->
            descriptionCount.setText(ColorCodeText.toFormatted(text).length.toString())
            schedulePartyTypeSuggestionUpdate()
        }
        descriptionField.setText(party.description, triggerOnChange = true)

        UIText("Use &0-9 or &a-f for colors in the title and description.").constrain {
            x = 0.pixels()
            y = SiblingConstraint(UIScheme.pfLabelSpacing)
            width = TextAspectConstraint()
            height = ScaledTextConstraint(0.75f)
            color = UIScheme.pfCardUserColor.toConstraint()
        } childOf parent
    }

    private fun createRow3(parent: UIContainer) {
        val row3 = UIContainer().constrain {
            x = 0.pixels()
            y = SiblingConstraint(UIScheme.pfSectionSpacing)
            width = 100.percent()
            height = BoundingBoxConstraint()
        } childOf parent

        val levelGroup = UIContainer().constrain {
            x = 0.pixels()
            y = 0.pixels()
            width = 20.percent()
            height = ChildBasedSizeConstraint()
        } childOf row3

        createLabel("FISHING LVL", levelGroup, 0f)
        levelField = UIDecoratedTextInput("Fishing Level", 2f, true, 3).constrain {
            x = 0.pixels()
            y = SiblingConstraint(UIScheme.pfLabelSpacing)
            width = 100.percent()
            height = UIScheme.pfInputHeight.pixels()
        }.colors {
            primaryColor = UIScheme.pfInputBg.toConstraint()
            hoverColor = UIScheme.pfInputBgHovered.toConstraint()
        } childOf levelGroup
        levelField.setText(party.level.coerceIn(0, 50).toString())

        val overflowGroup = UIContainer().constrain {
            x = SiblingConstraint(10f)
            y = 0.pixels()
            width = 20.percent()
            height = ChildBasedSizeConstraint()
        } childOf row3

        createLabel("OVERFLOW", overflowGroup, 0f)
        overflowField = UIDecoratedTextInput("e.g. 1.5b, 500m", 2f, maxChars = 32).constrain {
            x = 0.pixels()
            y = SiblingConstraint(UIScheme.pfLabelSpacing)
            width = 100.percent()
            height = UIScheme.pfInputHeight.pixels()
        }.colors {
            primaryColor = UIScheme.pfInputBg.toConstraint()
            hoverColor = UIScheme.pfInputBgHovered.toConstraint()
        } childOf overflowGroup
        overflowField.setText(party.requiredOverflow().compact(precision = 0))
        overflowField.isEnabled = party.level >= 50

        val playersGroup = UIContainer().constrain {
            x = SiblingConstraint(10f)
            y = 0.pixels()
            width = 20.percent()
            height = ChildBasedSizeConstraint()
        } childOf row3

        createLabel("MAX PLAYERS", playersGroup, 0f)
        maxPlayersField = UIDecoratedTextInput("Max Players", 2f, true, 2).constrain {
            x = 0.pixels()
            y = SiblingConstraint(UIScheme.pfLabelSpacing)
            width = 100.percent()
            height = UIScheme.pfInputHeight.pixels()
        }.colors {
            primaryColor = UIScheme.pfInputBg.toConstraint()
            hoverColor = UIScheme.pfInputBgHovered.toConstraint()
        } childOf playersGroup
        maxPlayersField.setText(party.players.max.toString())
    }

    private fun createPartyTypeSection(parent: UIContainer) {
        val section = UIContainer().constrain {
            x = 0.pixels()
            y = SiblingConstraint(UIScheme.pfSectionSpacing)
            width = 100.percent()
            height = ChildBasedSizeConstraint()
        } childOf parent

        createLabel("PARTY TYPE", section, 0f)

        val envContainer = UIContainer().constrain {
            x = 0.pixels()
            y = SiblingConstraint(3f)
            width = 100.percent()
            height = CramAwareMaxSizeConstraint()
        } childOf section

        val currentType = PartyTypeOption.from(party.fishingType, party.liquid)
        val suggestionsByOption = PARTY_TYPE_SUGGESTIONS.associateBy { it.option }
        for (type in PartyTypeOption.entries) {
            val toggle = UIToggleCard(
                option = DataOption(type.name.lowercase(), type.creationLabel),
                initialState = currentType == type,
                tooltipProvider = { listOf(Component.literal("${TextColor.DARK_GRAY}${type.description}")) }
            ) { selectPartyType(type) }

            val suggestion = suggestionsByOption[type]
            val slot: UIComponent = if (suggestion != null) {
                val banner = UISuggestionBanner(
                    text = suggestion.text,
                    iconResource = suggestion.iconResource,
                    onClick = { selectPartyType(suggestion.option) },
                    onDismiss = {
                        dismissedSuggestions.add(suggestion.option)
                        updatePartyTypeSuggestion()
                    }
                ).constrain {
                    x = CramSiblingConstraint(4f)
                    y = CramSiblingConstraint(3f)
                }.colors {
                    borderColor = suggestion.borderColor.toConstraint()
                    primaryColor = suggestion.bgColor.toConstraint()
                    hoverColor = suggestion.hoverBgColor.toConstraint()
                    textColor = UIScheme.primaryTextColor.toConstraint()
                    iconColor = suggestion.borderColor.toConstraint()
                } childOf envContainer

                toggle.constrain {
                    x = 0.pixels()
                    y = 0.pixels()
                } childOf banner

                suggestionBanners[type] = banner
                banner
            } else {
                toggle.constrain {
                    x = CramSiblingConstraint(4f)
                    y = CramSiblingConstraint(3f)
                } childOf envContainer
            }

            partyTypeToggles[type] = toggle
            partyTypeSlots[type] = slot
        }
    }

    private fun createRequirementsSection(parent: UIContainer) {
        createLabel("REQUIREMENTS", parent, UIScheme.pfSectionSpacing)

        val reqContainer = UIContainer().constrain {
            x = 0.pixels()
            y = SiblingConstraint(3f)
            width = 100.percent()
            height = CramAwareMaxSizeConstraint()
        } childOf parent

        killerToggle = UIToggleCard(party.getRequisite("has_killer", "Has Killer").toDataOption(), party.getRequisite("has_killer", "Has Killer").value) {
            updatePartyModel()
        }.constrain {
            x = CramSiblingConstraint(5f)
            y = CramSiblingConstraint(3f)
        } childOf reqContainer

        endermanToggle = UIToggleCard(party.getRequisite("enderman_9", "Enderman 9").toDataOption(), party.getRequisite("enderman_9", "Enderman 9").value) { selected ->
            if (selected && !PartyRequirementsManager.hasEnderman9() && !PartyRequirementsManager.canRefreshFromServer()) {
                endermanToggle.selected = false
                val result = PartyRequirementsManager.PartyValidationResult.MissingRequisite("enderman_9", "Enderman 9")
                popup.showWarning(result.getErrorMessage())
            } else {
                updatePartyModel()
            }
        }.constrain {
            x = CramSiblingConstraint(5f)
            y = CramSiblingConstraint(3f)
        } childOf reqContainer

        brainFoodToggle = UIToggleCard(party.getRequisite("brain_food", "Brain Food").toDataOption(), party.getRequisite("brain_food", "Brain Food").value) { selected ->
            if (selected && !PartyRequirementsManager.hasBrainFood()) {
                brainFoodToggle.selected = false
                val result = PartyRequirementsManager.PartyValidationResult.MissingBrainFood
                PartyFinderWindow.showValidationWarning(result)
            } else {
                updatePartyModel()
            }
        }.constrain {
            x = CramSiblingConstraint(5f)
            y = CramSiblingConstraint(3f)
        } childOf reqContainer

        bloodshotToggle = UIToggleCard(party.getRequisite("bloodshot", "Bloodshot").toDataOption(), party.getRequisite("bloodshot", "Bloodshot").value) { selected ->
            if (selected && !PartyRequirementsManager.hasBloodshotBelt() && !PartyRequirementsManager.canRefreshFromServer()) {
                bloodshotToggle.selected = false
                val result = PartyRequirementsManager.PartyValidationResult.MissingRequisite("bloodshot", "Bloodshot")
                popup.showWarning(result.getErrorMessage())
            } else {
                updatePartyModel()
            }
        }.constrain {
            x = CramSiblingConstraint(5f)
            y = CramSiblingConstraint(3f)
        } childOf reqContainer

        witherImpactToggle = UIToggleCard(party.getRequisite("wither_impact", "Wither Impact").toDataOption(), party.getRequisite("wither_impact", "Wither Impact").value) { selected ->
            if (selected && !PartyRequirementsManager.hasWitherImpact() && !PartyRequirementsManager.canRefreshFromServer()) {
                witherImpactToggle.selected = false
                val result = PartyRequirementsManager.PartyValidationResult.MissingRequisite("wither_impact", "Wither Impact")
                popup.showWarning(result.getErrorMessage())
            } else {
                updatePartyModel()
            }
        }.constrain {
            x = CramSiblingConstraint(5f)
            y = CramSiblingConstraint(3f)
        } childOf reqContainer

        frozenBlazeToggle = UIToggleCard(party.getRequisite("frozen_blaze", "Frozen Blaze").toDataOption(), party.getRequisite("frozen_blaze", "Frozen Blaze").value) { selected ->
            if (selected && !PartyRequirementsManager.hasFrozenBlaze() && !PartyRequirementsManager.canRefreshFromServer()) {
                frozenBlazeToggle.selected = false
                val result = PartyRequirementsManager.PartyValidationResult.MissingRequisite("frozen_blaze", "Frozen Blaze")
                popup.showWarning(result.getErrorMessage())
            } else {
                updatePartyModel()
            }
        }.constrain {
            x = CramSiblingConstraint(5f)
            y = CramSiblingConstraint(3f)
        } childOf reqContainer

        bobbinTimeSelector = UIDropdownCard(
            arrayListOf(
                DataOption(0, "DISABLED"),
                DataOption(3, "BOBBIN' TIME III"),
                DataOption(4, "BOBBIN' TIME IV"),
                DataOption(5, "BOBBIN' TIME V")
            ),
            inactiveLabel = "BOBBIN' TIME",
            iconResource = "/assets/rfu/ui/bobbin_time.png",
            activeBackgroundColor = UIScheme.pfConditionCardBobbinTime,
            activeBorderColor = UIScheme.pfConditionCardBobbinTimeBorder,
            initialIndex = bobbinTimeIndex(),
            onSelect = { option ->
                val minimum = option.value as Int
                if (minimum > 0 && !PartyRequirementsManager.hasBobbinTime(minimum) && !PartyRequirementsManager.canRefreshFromServer()) {
                    bobbinTimeSelector.setSelected(bobbinTimeSelector.values[bobbinTimeIndex()])
                    popup.showWarning(PartyRequirementsManager.PartyValidationResult.MissingRequisite(
                        "bobbin_time", option.label + " on all four armor pieces"
                    ).getErrorMessage())
                } else {
                    updatePartyModel()
                }
            }
        ).constrain {
            x = CramSiblingConstraint(5f)
            y = CramSiblingConstraint(3f)
        } childOf reqContainer
    }

    private fun createSubmitButton(parent: UIContainer) {
        val footer = UIContainer().constrain {
            x = CenterConstraint()
            y = max(SiblingConstraint(12f), 0.pixels(alignOpposite = true))
            width = 100.percent()
            height = UIScheme.pfInputHeight.pixels()
        } childOf parent

        UIButton("Rules", baseTextScale = 0.85f) {
            PartyFinderWindow.showRules()
        }.constrain {
            x = 0.pixels
            y = CenterConstraint()
            width = 30.pixels
            height = 100.percent()
        }.colors {
            primaryColor = UIScheme.transparent.toConstraint()
            hoverColor = UIScheme.transparent.toConstraint()
            textColor = UIScheme.secondaryTextColor.toConstraint()
            hoverTextColor = UIScheme.primaryTextColor.toConstraint()
        } childOf footer

        buttonWrapper = UIContainer().constrain {
            x = CenterConstraint()
            y = CenterConstraint()
            width = 50.percent()
            height = UIScheme.pfInputHeight.pixels()
        } childOf footer

        presetsButton = UIButton("Presets", 5f) {
            saveSessionState()
            PartyFinderWindow.presetsModal.show(party) { selectedPreset ->
                selectedPreset.applyTo(party)
                updateFields()
                saveSessionState()
            }
        }.constrain {
            x = SiblingConstraint(6f)
            y = CenterConstraint()
            width = 28.percent()
            height = 100.percent()
        }.colors {
            primaryColor = UIScheme.pfCardBorder.toConstraint()
            hoverColor = UIScheme.pfCardBorderHovered.toConstraint()
            hoverTextColor = UIScheme.pfCardTitleHoverColor.toConstraint()
        } childOf buttonWrapper

        submitButton = UIButton("Publish Party", 5f) {
            val now = System.currentTimeMillis()
            val elapsed = now - lastSubmitTime
            if (elapsed < 5000L) {
                val secondsLeft = ((5000L - elapsed) / 1000L) + 1
                popup.showWarning("Please wait ${secondsLeft}s before trying again!")
                return@UIButton
            }

            if (!WebSocketClient.isConnected) {
                popup.showWarning("Not connected to RFU Backend!")
                return@UIButton
            }

            if (overflowField.isEnabled && parseOverflow() == null) {
                popup.showWarning("Enter a valid overflow XP amount, such as 1.5b or 500m.")
                return@UIButton
            }

            updatePartyModel()
            saveSessionState()
            val validation = PartyRequirementsManager.canCreateParty(party)
            if (!validation.isSuccess && !PartyRequirementsManager.shouldDeferValidationToServer(validation)) {
                PartyFinderWindow.showValidationWarning(validation)
                return@UIButton
            }

            lastSubmitTime = now
            submitButton.disabled = true

            Coroutines.launch {
                delay(5000.milliseconds)
                submitButton.disabled = false
            }

            PartyWebSocket.submitParty(party, onError = { message ->
                popup.showWarning(message)
                submitButton.disabled = false
            })

        }.constrain {
            x = SiblingConstraint(6f)
            y = CenterConstraint()
            width = 100.percent() - 28.percent() - 6.pixels()
            height = 100.percent()
        }.colors {
            primaryColor = UIScheme.pfCardBorder.toConstraint()
            hoverColor = UIScheme.pfCardBorderHovered.toConstraint()
            hoverTextColor = UIScheme.pfCardTitleHoverColor.toConstraint()
        } childOf buttonWrapper

        deleteButton = UIButton("Delete Party", 5f) {
            if (!WebSocketClient.isConnected) {
                popup.showWarning("Not connected to RFU Backend!")
                return@UIButton
            }

            if (PartyWebSocket.myParty == null) return@UIButton

            popup.showWarning("Are you sure you want to delete your party?") {
                if (!WebSocketClient.isConnected) {
                    popup.showWarning("Not connected to RFU Backend!")
                    return@showWarning
                }
                val activeParty = PartyWebSocket.myParty ?: return@showWarning
                PartyWebSocket.deleteParty(activeParty.user)
            }
        }.constrain {
            x = SiblingConstraint(6f)
            y = CenterConstraint()
            width = 39.percent() - 6.pixels()
            height = 100.percent()
        }.colors {
            primaryColor = UIScheme.pfCardBorder.toConstraint()
            hoverColor = UIScheme.pfCardPresetsDeleteHoverColor.toConstraint()
            hoverTextColor = UIScheme.pfCardPresetsDeleteTextHoverColor.toConstraint()
        } childOf buttonWrapper
    }

    private fun createLabel(text: String, parent: UIContainer, topPadding: Float): UIText {
        return UIText(text).constrain {
            x = 0.pixels()
            y = SiblingConstraint(topPadding)
            width = TextAspectConstraint()
            height = ScaledTextConstraint(UIScheme.pfLabelScale)
            color = UIScheme.pfCardUserColor.toConstraint()
        } childOf parent
    }

    private fun setupInteractions() {
        titleField.onChange = {
            schedulePartyTypeSuggestionUpdate()
        }
        levelField.onChange = { text ->
            val level = (text.toIntOrNull() ?: 0).coerceIn(0, 50)
            if (text.toIntOrNull() != null && text.toInt() != level) levelField.setText(level.toString())
            overflowField.isEnabled = level == 50
        }
        islandField.onSelect = { option ->
            val island = option.value as FishingIslands
            party.island = island
            updatePartyTypeVisibility(island)
        }
    }

    private fun updatePartyTypeVisibility(island: FishingIslands) {
        for ([type, slot] in partyTypeSlots) {
            slot.hide(true)
            if (type.liquidFor(island) != null) slot.unhide(useLastPosition = false)
        }
        val currentType = PartyTypeOption.from(party.fishingType, party.liquid)
        selectPartyType(currentType.takeIf { it.liquidFor(island) != null }
            ?: PartyTypeOption.entries.first { it.liquidFor(island) != null })
    }

    private fun selectPartyType(type: PartyTypeOption) {
        val liquid = type.liquidFor(party.island) ?: return
        party.fishingType = type.fishingType
        party.liquid = liquid
        for ([option, toggle] in partyTypeToggles) {
            toggle.selected = option == type
        }
        updatePartyTypeSuggestion()
    }

    fun setFormVisible(visible: Boolean) {
        isFormVisible = visible
        if (visible) {
            schedulePartyTypeSuggestionUpdate()
        } else {
            updatePartyTypeSuggestion()
        }
    }

    private fun schedulePartyTypeSuggestionUpdate() {
        suggestionDebounceJob?.cancel()
        val hasVisibleBanner = suggestionBanners.values.any { it.isBannerVisible() }
        val delayMs = if (hasVisibleBanner) SUGGESTION_UPDATE_DEBOUNCE_MS else SUGGESTION_SHOW_DELAY_MS
        val callback = { mc.execute { updatePartyTypeSuggestion() } }
        suggestionDebounceJob = eventScope?.let { scope ->
            Coroutines.setTimeout(scope, delayMs, callback)
        } ?: Coroutines.setTimeout(delayMs, callback)
    }

    private fun updatePartyTypeSuggestion() {
        suggestionDebounceJob?.cancel()
        suggestionDebounceJob = null
        if (!::titleField.isInitialized || !::descriptionField.isInitialized || suggestionBanners.isEmpty()) return
        val title = titleField.getText()
        val description = descriptionField.getText()

        val matchingOptions = PARTY_TYPE_SUGGESTIONS.filter { (val option, val mentionRegex) ->
            val available = option.liquidFor(party.island) != null
            val mentions = mentionsPattern(mentionRegex, title, description)
            if (!mentions || !available || party.fishingType == option.fishingType) {
                dismissedSuggestions.remove(option)
            }
            available &&
                party.fishingType != option.fishingType &&
                mentions &&
                option !in dismissedSuggestions
        }

        val currentSuggestion = PARTY_TYPE_SUGGESTIONS.find { it.option.fishingType == party.fishingType }
        val currentAlreadyMatches = currentSuggestion != null &&
            mentionsPattern(currentSuggestion.mentionRegex, title, description)

        val activeOption = if (currentAlreadyMatches) {
            null
        } else {
            (matchingOptions.firstOrNull { mentionsPattern(it.mentionRegex, title) }
                ?: matchingOptions.firstOrNull())?.option
        }

        for ([option, banner] in suggestionBanners) {
            banner.setVisible(isFormVisible && activeOption == option)
        }
    }

    private fun mentionsPattern(regex: Regex, vararg texts: String): Boolean {
        return texts.any { raw ->
            val plain = ColorCodeText.toFormatted(raw).removeFormatting()
            regex.findAll(plain).any { match ->
                !NEGATION_PREFIX_REGEX.containsMatchIn(match.value)
            }
        }
    }

    private fun updatePartyModel() {
        party.profileId = User.profileId
        party.title = ColorCodeText.toFormatted(titleField.getText())
        party.description = ColorCodeText.toFormatted(descriptionField.getText())
        party.island = islandField.getSelectedItem().value as FishingIslands
        updatePartyTypeVisibility(party.island)
        party.level = (levelField.getText().toIntOrNull() ?: 0).coerceIn(0, 50)
        party.overflow = if (party.level == 50) parseOverflow() ?: party.overflow else 0L
        party.players.current = if (Party.inParty) maxOf(Party.effectiveMemberCount, 1) else 1
        party.players.max = maxPlayersField.getText().toIntOrNull() ?: 6

        party.setRequisite("has_killer", "Has Killer", killerToggle.selected)
        party.setRequisite("enderman_9", "Enderman 9", endermanToggle.selected)
        party.setRequisite("brain_food", "Brain Food", brainFoodToggle.selected)
        party.setRequisite("bloodshot", "Bloodshot", bloodshotToggle.selected)
        party.setRequisite("wither_impact", "Wither Impact", witherImpactToggle.selected)
        party.setRequisite("frozen_blaze", "Frozen Blaze", frozenBlazeToggle.selected)
        val bobbinTime = bobbinTimeSelector.getSelectedItem().value as Int
        party.setRequisite("bobbin_time", "Bobbin' Time", bobbinTime > 0, bobbinTime.takeIf { it > 0 })
    }

    private fun updateFields() {
        dismissedSuggestions.clear()
        titleField.setText(party.title)
        descriptionField.setText(party.description, triggerOnChange = true)
        islandField.setSelected(party.island.toDataOption())

        updatePartyTypeVisibility(party.island)

        levelField.setText(party.level.coerceIn(0, 50).toString())
        overflowField.setText(party.requiredOverflow().compact(precision = 0))
        overflowField.isEnabled = party.level >= 50
        maxPlayersField.setText(party.players.max.toString())

        killerToggle.selected = party.getRequisite("has_killer", "Has Killer").value
        endermanToggle.selected = party.getRequisite("enderman_9", "Enderman 9").value
        brainFoodToggle.selected = party.getRequisite("brain_food", "Brain Food").value
        bloodshotToggle.selected = party.getRequisite("bloodshot", "Bloodshot").value
        witherImpactToggle.selected = party.getRequisite("wither_impact", "Wither Impact").value
        frozenBlazeToggle.selected = party.getRequisite("frozen_blaze", "Frozen Blaze").value
        bobbinTimeSelector.setSelected(bobbinTimeSelector.values[bobbinTimeIndex()])

        updateButtonLabel()
    }

    private fun bobbinTimeIndex(): Int {
        val requisite = party.getRequisite("bobbin_time", "Bobbin' Time")
        return if (requisite.value && requisite.minimumLevel in 3..5) requisite.minimumLevel!! - 2 else 0
    }

    private fun updateButtonLabel() {
        val hasActiveParty = PartyWebSocket.myParty != null
        submitButton.updateText(if (hasActiveParty) "Update Party" else "Publish Party")
        submitButton.disabled = false

        if (hasActiveParty) {
            buttonWrapper.setWidth(65.percent())
            presetsButton.setWidth(22.percent())
            submitButton.setWidth(39.percent() - 6.pixels())
            deleteButton.setHidden(false)
        } else {
            buttonWrapper.setWidth(50.percent())
            presetsButton.setWidth(28.percent())
            submitButton.setWidth(100.percent() - 28.percent() - 6.pixels())
            deleteButton.setHidden(true)
        }
    }

    private fun parseOverflow(): Long? {
        val text = overflowField.getText()
        if (text.isBlank()) return 0L
        return Skills.parseXpOrNull(text)?.takeIf { it <= Long.MAX_VALUE - Skills.getTotalXpAtLevel(50) }
    }

    private data class PartyTypeSuggestion(
        val option: PartyTypeOption,
        val text: String,
        val iconResource: String,
        val borderColor: Color,
        val bgColor: Color,
        val hoverBgColor: Color,
        val mentionRegex: Regex
    )

    companion object {
        private const val SUGGESTION_SHOW_DELAY_MS = 1500L
        private const val SUGGESTION_UPDATE_DEBOUNCE_MS = 250L
        private val NEGATION_PREFIX_REGEX = Regex("""(?i)^(?:no|not|non|without|w/o)[\s-]+""")

        private fun mentionRegex(termsPattern: String) = Regex(
            """(?i)(?:\b(?:no|not|non|without|w/o)[\s-]+(?:a[\s-]+)?)?\b(?:$termsPattern)\b"""
        )

        private val PARTY_TYPE_SUGGESTIONS = listOf(
            PartyTypeSuggestion(
                option = PartyTypeOption.HOTSPOT,
                text = "Switch to Hotspot?",
                iconResource = "/assets/rfu/ui/location.png",
                borderColor = UIScheme.pfConditionCardHotspotBorder,
                bgColor = UIScheme.pfHotspotHintBg,
                hoverBgColor = UIScheme.pfHotspotHintBgHovered,
                mentionRegex = mentionRegex("""hs|hot[\s-]?spot(?:s|ting)?""")
            ),
            PartyTypeSuggestion(
                option = PartyTypeOption.TROPHY,
                text = "Switch to Trophy?",
                iconResource = "/assets/rfu/ui/trophy.png",
                borderColor = UIScheme.pfConditionCardTrophyBorder,
                bgColor = UIScheme.pfTrophyHintBg,
                hoverBgColor = UIScheme.pfTrophyHintBgHovered,
                mentionRegex = mentionRegex("""troph(?:y|ies|ying)""")
            ),
            PartyTypeSuggestion(
                option = PartyTypeOption.TREASURE,
                text = "Switch to Treasure?",
                iconResource = "/assets/rfu/ui/treasure.png",
                borderColor = UIScheme.pfConditionCardTreasureBorder,
                bgColor = UIScheme.pfTreasureHintBg,
                hoverBgColor = UIScheme.pfTreasureHintBgHovered,
                mentionRegex = mentionRegex("""treasur(?:es?|ing)""")
            )
        )
    }
}
