package cloud.glitchdev.rfu.gui.components.partyfinder

import cloud.glitchdev.rfu.constants.text.TextColor
import cloud.glitchdev.rfu.gui.UIScheme
import cloud.glitchdev.rfu.gui.components.UIButton
import cloud.glitchdev.rfu.gui.components.colors
import cloud.glitchdev.rfu.gui.components.elementa.CramAwareMaxSizeConstraint
import cloud.glitchdev.rfu.gui.components.elementa.FillConstraint
import cloud.glitchdev.rfu.gui.components.elementa.UIVanillaTooltip
import cloud.glitchdev.rfu.gui.components.textinput.UIDecoratedTextInput
import cloud.glitchdev.rfu.model.data.DataOption
import cloud.glitchdev.rfu.model.party.FishingParty
import cloud.glitchdev.rfu.model.party.PartyTypeOption
import cloud.glitchdev.rfu.party.PartyRequirementsManager
import cloud.glitchdev.rfu.utils.gui.UIImages
import gg.essential.elementa.components.UIContainer
import gg.essential.elementa.constraints.AspectConstraint
import gg.essential.elementa.constraints.CenterConstraint
import gg.essential.elementa.constraints.CramSiblingConstraint
import gg.essential.elementa.constraints.SiblingConstraint
import gg.essential.elementa.constraints.YConstraint
import gg.essential.elementa.dsl.childOf
import gg.essential.elementa.dsl.constrain
import gg.essential.elementa.dsl.div
import gg.essential.elementa.dsl.percent
import gg.essential.elementa.dsl.pixels
import gg.essential.elementa.dsl.toConstraint
import net.minecraft.network.chat.Component

class UIFilterArea(private val filterHeight: YConstraint, var onFilterChange: () -> Unit = {}) : UIContainer() {
    private data class RequisiteFilter(val id: String, val label: String)

    lateinit var searchField: UIDecoratedTextInput
    lateinit var levelField: UIDecoratedTextInput
    lateinit var clearButton: UIButton
    lateinit var canJoinToggle: UIToggleCard
    private val partyTypeToggles = linkedMapOf<PartyTypeOption, UIToggleCard>()
    private val requisiteToggles = linkedMapOf<RequisiteFilter, UIToggleCard>()

    init {
        create()
        createInteractions()
    }

    fun create() {
        val topArea = UIContainer().constrain {
            x = CenterConstraint()
            y = SiblingConstraint()
            width = 96.percent()
            height = filterHeight / 3
        } childOf this

        searchField = UIDecoratedTextInput("Search", 2f).constrain {
            x = 0.pixels()
            y = CenterConstraint()
            width = FillConstraint(useSiblings = true)
            height = 80.percent()
        }.colors {
            primaryColor = UIScheme.pfInputBg.toConstraint()
            hoverColor = UIScheme.pfInputBgHovered.toConstraint()
        } childOf topArea

        val levelSlot = UIVanillaTooltip(listOf(
            Component.literal("${TextColor.DARK_GRAY}Minimum Level")
        )).constrain {
            x = SiblingConstraint(2f)
            y = CenterConstraint()
            width = 10.percent()
            height = 80.percent()
        } childOf topArea

        levelField = UIDecoratedTextInput("LVL", 2f, true, 3).constrain {
            x = 0.pixels()
            y = 0.pixels()
            width = 100.percent()
            height = 100.percent()
        }.colors {
            primaryColor = UIScheme.pfInputBg.toConstraint()
            hoverColor = UIScheme.pfInputBgHovered.toConstraint()
        } childOf levelSlot

        val clearSlot = UIVanillaTooltip(tooltip = {
            if (hasActiveFilters()) {
                listOf(Component.literal("${TextColor.DARK_GRAY}Clear Filters"))
            } else {
                emptyList()
            }
        }).constrain {
            x = SiblingConstraint(2f)
            y = CenterConstraint()
            width = AspectConstraint(1f)
            height = 80.percent()
        } childOf topArea

        val clearImage = UIImages.ofResource("/assets/rfu/ui/close.png")
        clearButton = UIButton.withImage(clearImage, 2f) {
            clearFilters()
        }.constrain {
            x = 0.pixels()
            y = 0.pixels()
            width = 100.percent()
            height = 100.percent()
        }.colors {
            primaryColor = UIScheme.pfInputBg.toConstraint()
            hoverColor = UIScheme.pfInputBgHovered.toConstraint()
            textColor = UIScheme.primaryTextColor.toConstraint()
            hoverTextColor = UIScheme.pfCardPresetsDeleteTextHoverColor.toConstraint()
            disabledColor = UIScheme.disabledColor.toConstraint()
            secondaryTextColor = UIScheme.disabledTextColor.toConstraint()
        } childOf clearSlot
        clearButton.disabled = true

        val bottomArea = UIContainer().constrain {
            x = CenterConstraint()
            y = SiblingConstraint()
            width = 96.percent()
            height = CramAwareMaxSizeConstraint()
        } childOf this

        canJoinToggle = UIToggleCard(
            option = DataOption("can_join", "Can Join"),
            allowExclude = false,
            onStateChange = { notifyFilterChange() }
        ).constrain {
            x = CramSiblingConstraint(4f)
            y = CramSiblingConstraint()
        } childOf bottomArea

        val triStateTooltip: (FilterState) -> List<Component> = {
            listOf(
                Component.literal("${TextColor.DARK_GRAY}Left Click: Include"),
                Component.literal("${TextColor.DARK_GRAY}Right Click: Exclude")
            )
        }

        for (type in PartyTypeOption.entries) {
            partyTypeToggles[type] = UIToggleCard(
                option = DataOption(type.name.lowercase(), type.label),
                allowExclude = true,
                tooltipProvider = triStateTooltip,
                onStateChange = { notifyFilterChange() }
            ).constrain {
                x = CramSiblingConstraint(4f)
                y = CramSiblingConstraint()
            } childOf bottomArea
        }

        val requisites = listOf(
            RequisiteFilter("has_killer", "Has Killer"),
            RequisiteFilter("enderman_9", "Enderman 9"),
            RequisiteFilter("brain_food", "Brain Food"),
            RequisiteFilter("bloodshot", "Bloodshot"),
            RequisiteFilter("wither_impact", "Wither Impact"),
            RequisiteFilter("frozen_blaze", "Frozen Blaze")
        )

        for (req in requisites) {
            requisiteToggles[req] = UIToggleCard(
                option = DataOption(req.id, req.label),
                allowExclude = true,
                tooltipProvider = triStateTooltip,
                onStateChange = { notifyFilterChange() }
            ).constrain {
                x = CramSiblingConstraint(4f)
                y = CramSiblingConstraint(2f)
            } childOf bottomArea
        }
    }

    fun createInteractions() {
        searchField.onChange = {
            notifyFilterChange()
        }
        levelField.onChange = {
            notifyFilterChange()
        }
    }

    private fun notifyFilterChange() {
        clearButton.disabled = !hasActiveFilters()
        onFilterChange()
    }

    fun hasActiveFilters(): Boolean = activeFilterCount() > 0

    fun activeFilterCount(): Int {
        var count = 0
        if (searchField.getText().isNotBlank()) count++
        if (levelField.getText().toIntOrNull() != null) count++
        if (canJoinToggle.selected) count++
        count += partyTypeToggles.values.count { it.state != FilterState.NEUTRAL }
        count += requisiteToggles.values.count { it.state != FilterState.NEUTRAL }
        return count
    }

    fun clearFilters() {
        searchField.setText("", triggerOnChange = false)
        levelField.setText("", triggerOnChange = false)
        canJoinToggle.state = FilterState.NEUTRAL
        partyTypeToggles.values.forEach { it.state = FilterState.NEUTRAL }
        requisiteToggles.values.forEach { it.state = FilterState.NEUTRAL }
        notifyFilterChange()
    }

    fun applyFilter(parties: List<FishingParty>): MutableList<FishingParty> {
        val text = searchField.getText().lowercase()
        val levelLimit = levelField.getText().toIntOrNull()
        val includedTypes = partyTypeToggles.filterValues { it.state == FilterState.INCLUDE }.keys
        val excludedTypes = partyTypeToggles.filterValues { it.state == FilterState.EXCLUDE }.keys

        return parties.filter { party ->
            if (!(
                text.isEmpty() ||
                party.island.island.lowercase().contains(text) ||
                party.title.lowercase().contains(text) ||
                party.description.lowercase().contains(text)
            )) return@filter false

            if (levelLimit != null && party.level < levelLimit) return@filter false

            val partyType = PartyTypeOption.from(party.fishingType, party.liquid)
            if (includedTypes.isNotEmpty() && partyType !in includedTypes) return@filter false
            if (partyType in excludedTypes) return@filter false

            if (canJoinToggle.selected && (
                party.players.current >= party.players.max ||
                !PartyRequirementsManager.canJoinParty(party).isSuccess
            )) return@filter false

            for ((req, toggle) in requisiteToggles) {
                when (toggle.state) {
                    FilterState.INCLUDE -> if (!party.getRequisite(req.id, req.label).value) return@filter false
                    FilterState.EXCLUDE -> if (party.getRequisite(req.id, req.label).value) return@filter false
                    FilterState.NEUTRAL -> Unit
                }
            }

            return@filter true
        } as MutableList<FishingParty>
    }
}
