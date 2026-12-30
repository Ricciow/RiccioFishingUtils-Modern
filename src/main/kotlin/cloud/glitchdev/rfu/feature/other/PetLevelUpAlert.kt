package cloud.glitchdev.rfu.feature.other

import cloud.glitchdev.rfu.config.categories.OtherSettings
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.chat.registerGameEvent
import cloud.glitchdev.rfu.feature.Feature
import cloud.glitchdev.rfu.feature.RFUFeature
import cloud.glitchdev.rfu.utils.dsl.toExactRegex

@RFUFeature
object PetLevelUpAlert : Feature {
    val LEVEL_UP_REGEX = """Your (.+) leveled up to level (\d+)!""".toExactRegex()

    override fun onInitialize(scope: EventScope) {
        scope.registerGameEvent(LEVEL_UP_REGEX) { text, _, _, _ ->
            if (!OtherSettings.petLevelUp.enabled) return@registerGameEvent

            val match = LEVEL_UP_REGEX.find(text.string) ?: return@registerGameEvent
            val leveledPetName = match.groupValues[1]
            val newLevel = match.groupValues[2].toIntOrNull() ?: return@registerGameEvent

            if (newLevel >= OtherSettings.petLevelUp.minimumLevel) {
                OtherSettings.petLevelUp.show("pet" to leveledPetName, "level" to newLevel)
            }
        }
    }
}
