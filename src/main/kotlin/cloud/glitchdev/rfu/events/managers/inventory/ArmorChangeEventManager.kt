package cloud.glitchdev.rfu.events.managers.inventory

import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.data.ArmorSet
import cloud.glitchdev.rfu.events.AbstractEventManager
import cloud.glitchdev.rfu.events.EventManager
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.RegisteredEvent
import cloud.glitchdev.rfu.events.managers.connection.registerDisconnectEvent
import cloud.glitchdev.rfu.utils.Coroutines
import kotlinx.coroutines.Job
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.inventory.InventoryMenu

@EventManager
object ArmorChangeEventManager : AbstractEventManager<(ArmorSet) -> Unit, ArmorChangeEventManager.ArmorChangeEvent>(), RegisteredEvent {
    var currentArmorSet: ArmorSet = ArmorSet()
        private set

    private val containerArmorSlots = arrayOf(EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET)
    private val playerInventoryArmorSlots = arrayOf(EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD)
    private var debounceJob: Job? = null
    private var pendingNotify = false
    private const val DEBOUNCE_DELAY_MS = 100L

    override val runTasks: (ArmorSet) -> Unit = { armorSet ->
        safeExecution {
            tasks.forEach { task -> task.callback(armorSet) }
        }
    }

    override fun register(scope: EventScope) {
        scope.onClose {
            pendingNotify = false
            debounceJob?.cancel()
            debounceJob = null
        }

        scope.registerContainerOpenEvent { _, containerId, items ->
            if (containerId != InventoryMenu.CONTAINER_ID) return@registerContainerOpenEvent
            var updated = currentArmorSet
            containerArmorSlots.forEachIndexed { index, slot ->
                val item = items.getOrNull(InventoryMenu.ARMOR_SLOT_START + index) ?: return@forEachIndexed
                updated = updated.withPiece(slot, item)
            }
            applyUpdate(scope, updated)
        }

        scope.registerSetSlotEvent { containerId, index, item ->
            val slot = resolveArmorSlot(containerId, index) ?: return@registerSetSlotEvent
            applyUpdate(scope, currentArmorSet.withPiece(slot, item))
        }

        scope.registerDisconnectEvent {
            pendingNotify = false
            debounceJob?.cancel()
            debounceJob = null
            if (!currentArmorSet.isEmpty) {
                currentArmorSet = ArmorSet()
                runTasks(currentArmorSet)
            }
        }
    }

    private fun resolveArmorSlot(containerId: Int, index: Int): EquipmentSlot? = when (containerId) {
        InventoryMenu.CONTAINER_ID -> containerArmorSlots.getOrNull(index - InventoryMenu.ARMOR_SLOT_START)
        -2 -> playerInventoryArmorSlots.getOrNull(index - 36)
        else -> null
    }

    private fun applyUpdate(scope: EventScope, updated: ArmorSet) {
        if (updated === currentArmorSet) return
        currentArmorSet = updated
        if (pendingNotify) return
        pendingNotify = true
        debounceJob = Coroutines.setTimeout(scope, DEBOUNCE_DELAY_MS) {
            mc.execute {
                if (!pendingNotify) return@execute
                pendingNotify = false
                debounceJob = null
                runTasks(currentArmorSet)
            }
        }
    }

    class ArmorChangeEvent(
        priority: Int = DEFAULT_EVENT_PRIORITY,
        callback: (ArmorSet) -> Unit
    ) : ManagedTask<(ArmorSet) -> Unit, ArmorChangeEvent>(priority, callback) {
        override fun register() = submitTask(this)
        override fun unregister() = removeTask(this)
    }
}
