package cloud.glitchdev.rfu.feature.debug

import cloud.glitchdev.rfu.constants.text.TextColor
import cloud.glitchdev.rfu.gui.window.PartyFinderWindow
import cloud.glitchdev.rfu.utils.SeasonalEffects
import cloud.glitchdev.rfu.utils.TextUtils
import cloud.glitchdev.rfu.utils.command.AbstractCommand
import com.mojang.brigadier.builder.LiteralArgumentBuilder
import net.fabricmc.fabric.api.client.command.v2.FabricClientCommandSource

object SeasonDebug : AbstractCommand("season") {
    override val description: String = "Overrides the active seasonal theme for testing."

    override fun build(builder: LiteralArgumentBuilder<FabricClientCommandSource>) {
        builder.executes { context ->
            val overrideName = SeasonalEffects.debugOverride?.name?.lowercase() ?: "auto"
            val activeName = SeasonalEffects.activeSeason.name.lowercase()
            context.source.sendFeedback(
                TextUtils.rfuLiteral("${TextColor.GRAY}Season override: ${TextColor.WHITE}$overrideName ${TextColor.GRAY}(active: ${TextColor.LIGHT_GREEN}$activeName${TextColor.GRAY})")
            )
            1
        }

        builder.then(lit("auto").executes { context ->
            SeasonalEffects.debugOverride = null
            PartyFinderWindow.updateSeasonalComponents()
            val activeName = SeasonalEffects.activeSeason.name.lowercase()
            context.source.sendFeedback(
                TextUtils.rfuLiteral("${TextColor.LIGHT_GREEN}Season override cleared (active: $activeName).")
            )
            1
        })

        for (season in SeasonalEffects.Season.entries) {
            val name = season.name.lowercase()
            builder.then(lit(name).executes { context ->
                SeasonalEffects.debugOverride = season
                PartyFinderWindow.updateSeasonalComponents()
                context.source.sendFeedback(
                    TextUtils.rfuLiteral("${TextColor.LIGHT_GREEN}Forced seasonal theme to $name.")
                )
                1
            })
        }
    }
}
