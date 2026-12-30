package cloud.glitchdev.rfu.events.managers.loot

import cloud.glitchdev.rfu.events.managers.chat.registerGameEvent
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.constants.fishing.RareDrops
import cloud.glitchdev.rfu.constants.skyblock.Dyes
import cloud.glitchdev.rfu.data.drops.DeadMobTracker
import cloud.glitchdev.rfu.events.AutoRegister
import cloud.glitchdev.rfu.events.RegisteredEvent
import cloud.glitchdev.rfu.utils.dsl.escapeForRegex
import cloud.glitchdev.rfu.utils.dsl.isUser
import cloud.glitchdev.rfu.utils.dsl.removeRankTag
import cloud.glitchdev.rfu.utils.dsl.toExactRegex

@AutoRegister
object DropEvents : RegisteredEvent {
    val RARE_DROP_REGEX = buildString {
        append("RARE DROP! (")
        append(RareDrops.entries.joinToString("|") { it.overrideRegex ?: it.toString().escapeForRegex() })
        append(""")(?: \(\+(\d+) ? Magic Find\))?""")
    }.toExactRegex()

    val DYE_REGEX = buildString {
        append("(?:SUPER )?WOW! (.+) (?:found|lootshared) (?:an? )?(")
        append(Dyes.entries.joinToString("|") { it.toString().escapeForRegex() })
        append(""")!\s*""")
    }.toExactRegex()

    val DYE_ODD_REGEX = """.+ [\d,]+\/[\d,]+(?:\.\d+)?\w? \(\d+(?:\.\d+)?%\) chance!(?: \(\+(\d+)%?(?: ?[✯\uE01A])? Magic Find\))?\s*""".toExactRegex()
    var currentDye : Dyes? = null
    var dyeTimestamp : Long = 0L

    override fun register(scope: EventScope) {
        scope.registerGameEvent { _, plainText, overlay, _ ->
            if (overlay) return@registerGameEvent

            if (plainText.startsWith("RARE DROP! ")) {
                RARE_DROP_REGEX.find(plainText)?.groupValues?.let { (_, dropName, mfString) ->
                    val rareDrop = RareDrops.getRelatedDrop(dropName) ?: return@let
                    val magicFind = mfString.toIntOrNull()
                    val dropTimestamp = System.currentTimeMillis()
                    val playerPos = mc.player?.position()

                    if (rareDrop.relatedScs.size == 1) {
                        val mobName = rareDrop.relatedScs.first().scName
                        DeadMobTracker.tryConsumeByName(mobName, dropTimestamp, windowMs = 50L)
                        RareDropEventManager.runTasks(rareDrop, magicFind, mobName)
                    } else {
                        DeadMobTracker.findOrWait(rareDrop.relatedScs, playerPos, dropTimestamp, windowMs = 50L) { mobName ->
                            RareDropEventManager.runTasks(rareDrop, magicFind, mobName)
                        }
                    }
                }
            } else if (plainText.startsWith("WOW! ") || plainText.startsWith("SUPER WOW! ")) {
                DYE_REGEX.find(plainText)?.groupValues?.let { (_, username, dropName) ->
                    currentDye = if (username.removeRankTag().isUser()) Dyes.getRelatedDye(dropName) else null
                    dyeTimestamp = System.currentTimeMillis()
                }
            } else if (currentDye != null) {
                DYE_ODD_REGEX.find(plainText)?.groupValues?.let { (_, mfString) ->
                    val dye = currentDye ?: return@let
                    currentDye = null
                    val magicFind = mfString.toIntOrNull()
                    val dropTimestamp = dyeTimestamp
                    val playerPos = mc.player?.position()

                    if (dye.relatedScs.size == 1) {
                        val mobName = dye.relatedScs.first().scName
                        DeadMobTracker.tryConsumeByName(mobName, dropTimestamp, windowMs = 50L)
                        DyeDropEventManager.runTasks(dye, magicFind, mobName)
                    } else {
                        DeadMobTracker.findOrWait(dye.relatedScs, playerPos, dropTimestamp, windowMs = 50L) { mobName ->
                            DyeDropEventManager.runTasks(dye, magicFind, mobName)
                        }
                    }
                }
            }
        }
    }

}
