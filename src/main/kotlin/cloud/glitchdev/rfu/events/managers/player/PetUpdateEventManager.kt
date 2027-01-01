package cloud.glitchdev.rfu.events.managers.player

import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.chat.registerGameEvent
import cloud.glitchdev.rfu.events.managers.inventory.registerSlotClickedTitleEvent
import cloud.glitchdev.rfu.data.other.OtherManager
import cloud.glitchdev.rfu.data.other.data.StringEntry
import cloud.glitchdev.rfu.events.AbstractEventManager
import cloud.glitchdev.rfu.events.EventManager
import cloud.glitchdev.rfu.events.RegisteredEvent
import cloud.glitchdev.rfu.utils.dsl.removeFormatting
import gg.essential.universal.utils.toFormattedString
import cloud.glitchdev.rfu.utils.dsl.toUnformattedString
import net.minecraft.core.component.DataComponents

@EventManager
object PetUpdateEventManager : AbstractEventManager<(pet: String?, petName: String?, petLevel: Int?) -> Unit, PetUpdateEventManager.PetUpdateEvent>(), RegisteredEvent {
    const val SAVE_FIELD = "current_pet"
    val PETS_SCREEN_REGEX = """(\(\d+\/\d+\) )?Pets""".toRegex()
    val LOADOUTS_SCREEN_REGEX = """\(\d+/\d+\)\s+Loadouts""".toRegex()
    const val PET_REGEX = """(?:⭐ )?\[Lvl (\d+)] (?:(\[\d+✦\]) )?(.+)(?: ✦)?"""
    private val compiledPetRegex = PET_REGEX.toRegex()
    val AUTOPET_REGEX = """Autopet equipped your $PET_REGEX! VIEW RULE""".toRegex()
    val COLORED_AUTOPET_REGEX = """§r§cAutopet §r§eequipped your (.+)§r§e! §r§a§lVIEW RULE""".toRegex()
    val DESPAWNED_REGEX = """You despawned your .+!""".toRegex()
    val LEVEL_UP_REGEX = """Your (.+) leveled up to level (\d+)!""".toRegex()
    val LEVEL_IN_PET_REGEX = """\[Lvl \d+]""".toRegex()

    var currentPet: String? = null
        private set(value) {
            field = value
            val match = value?.removeFormatting()?.let(compiledPetRegex::find)
            currentPetName = match?.groupValues?.getOrNull(3)
            currentPetLevel = match?.groupValues?.getOrNull(1)?.toIntOrNull()
        }

    var currentPetName: String? = null
        private set

    var currentPetLevel: Int? = null
        private set

    override val runTasks: (pet: String?, petName: String?, petLevel: Int?) -> Unit = { pet, petName, petLevel ->
        safeExecution {
            tasks.forEach { task -> task.callback(pet, petName, petLevel) }
        }
    }

    override fun register(scope: EventScope) {
        val entry = OtherManager.getField(SAVE_FIELD) {
            StringEntry(null)
        } as? StringEntry ?: StringEntry(null)

        currentPet = entry.value

        scope.registerSlotClickedTitleEvent { slot, title ->
            val screenTitle = title.trim()
            if (PETS_SCREEN_REGEX.matches(screenTitle)) {
                val pet = slot.item.hoverName.toFormattedString()
                if (!compiledPetRegex.matches(pet.removeFormatting())) return@registerSlotClickedTitleEvent
                updatePet(pet)
            } else if (LOADOUTS_SCREEN_REGEX.matches(screenTitle)) {
                if (slot.item.isEmpty) return@registerSlotClickedTitleEvent
                val itemName = slot.item.hoverName.toUnformattedString().trim()
                if (!itemName.startsWith("Loadout")) return@registerSlotClickedTitleEvent
                val lore = slot.item[DataComponents.LORE] ?: return@registerSlotClickedTitleEvent
                var petLineFormatted: String? = null
                for (line in lore.lines) {
                    val plain = line.toUnformattedString()
                    if (plain.startsWith("Pet: ")) {
                        val formattedLine = line.toFormattedString()
                        petLineFormatted = formattedLine.substringBefore("Pet:") + formattedLine.substringAfter("Pet:").trim()
                        break
                    }
                }
                if (petLineFormatted != null) {
                    val unformattedPet = petLineFormatted.removeFormatting().trim()
                    if (!unformattedPet.equals("none", ignoreCase = true) && unformattedPet.isNotEmpty()) {
                        updatePet(petLineFormatted)
                    }
                }
            }
        }

        scope.registerGameEvent(AUTOPET_REGEX) { text, _, _, _ ->
            val text = text.toFormattedString()
            val result = COLORED_AUTOPET_REGEX.find(text)?.groupValues ?: return@registerGameEvent
            updatePet(result.getOrNull(1))
        }

        scope.registerGameEvent(DESPAWNED_REGEX) { _, _, _, _ ->
            updatePet(null)
        }

        scope.registerGameEvent(LEVEL_UP_REGEX) { _, _, _, match ->
            val resolved = match ?: return@registerGameEvent
            val leveledPetName = resolved.groupValues[1]
            val newLevel = resolved.groupValues[2]

            val current = currentPet ?: return@registerGameEvent
            val currentName = currentPetName ?: return@registerGameEvent

            if (currentName != leveledPetName) return@registerGameEvent

            updatePet(LEVEL_IN_PET_REGEX.replace(current, "[Lvl $newLevel]"))
        }
    }

    override fun postInitialize(scope: EventScope) {
        runTasks(currentPet, currentPetName, currentPetLevel)
    }

    private fun updatePet(pet: String?) {
        currentPet = pet
        OtherManager.setField(SAVE_FIELD, StringEntry(pet))
        runTasks(pet, currentPetName, currentPetLevel)
    }

    class PetUpdateEvent(
        priority: Int = DEFAULT_EVENT_PRIORITY,
        callback: (pet: String?, petName: String?, petLevel: Int?) -> Unit
    ) : ManagedTask<(pet: String?, petName: String?, petLevel: Int?) -> Unit, PetUpdateEvent>(priority, callback) {
        override fun register() = submitTask(this)
        override fun unregister() = removeTask(this)
    }
}
