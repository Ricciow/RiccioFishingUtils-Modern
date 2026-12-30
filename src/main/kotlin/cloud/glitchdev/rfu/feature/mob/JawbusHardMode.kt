package cloud.glitchdev.rfu.feature.mob

import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.config.categories.LavaFishing
import cloud.glitchdev.rfu.data.mob.SkyblockEntity
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.chat.registerGameEvent
import cloud.glitchdev.rfu.events.managers.entity.registerMobDetectEvent
import cloud.glitchdev.rfu.events.managers.entity.registerMobDisposeEvent
import cloud.glitchdev.rfu.events.managers.lifecycle.ShutdownEvents
import cloud.glitchdev.rfu.feature.Feature
import cloud.glitchdev.rfu.feature.RFUFeature
import cloud.glitchdev.rfu.gui.window.DeadWindow
import cloud.glitchdev.rfu.utils.Coroutines
import cloud.glitchdev.rfu.utils.dsl.toExactRegex
import cloud.glitchdev.rfu.utils.gui.HeartsUtil
import kotlinx.coroutines.delay
import net.minecraft.CrashReport

@RFUFeature
object JawbusHardMode : Feature {
    private var jawbusses : MutableSet<SkyblockEntity> = mutableSetOf()
    private const val SC_NAME = "Lord Jawbus"

    override fun onInitialize(scope: EventScope) {
        scope.onClose {
            jawbusses.clear()
            updateHearts()
        }

        scope.registerGameEvent(" ☠ You were killed by Lord Jawbus.".toExactRegex()) { _, _, _, _ ->
            if(LavaFishing.jawbus_hard_mode) {
                Coroutines.launch(scope) {
                    DeadWindow.open()

                    delay(2000)

                    mc.execute {
                        ShutdownEvents.runTasks(mc)
                        mc.emergencySaveAndCrash(CrashReport("You died to lord jawbus.", RuntimeException("Skill Issue")))
                    }
                }
            }
        }

        scope.registerMobDetectEvent { entities ->
            jawbusses.addAll(entities.filter { it.sbName == SC_NAME })
            updateHearts()
        }

        scope.registerMobDisposeEvent { entities ->
            jawbusses.removeIf { entities.contains(it) }
            updateHearts()
        }
    }

    private fun updateHearts() {
        if(jawbusses.isNotEmpty()) {
            HeartsUtil.enableHardcoreHearts()
        } else {
            HeartsUtil.disableHardcoreHearts()
        }
    }
}

