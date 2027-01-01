package cloud.glitchdev.rfu.config

import cloud.glitchdev.rfu.RiccioFishingUtils.RFU_VERSION
import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.config.categories.BackendSettings
import cloud.glitchdev.rfu.config.categories.DevSettings
import cloud.glitchdev.rfu.config.categories.DailyStreakSettings
import cloud.glitchdev.rfu.config.categories.DropsSettings
import cloud.glitchdev.rfu.config.categories.GeneralFishing
import cloud.glitchdev.rfu.config.categories.HotSpotSettings
import cloud.glitchdev.rfu.config.categories.InkFishing
import cloud.glitchdev.rfu.config.categories.JerryFishing
import cloud.glitchdev.rfu.config.categories.LavaFishing
import cloud.glitchdev.rfu.config.categories.LotusAtollSettings
import cloud.glitchdev.rfu.config.categories.OtherSettings
import cloud.glitchdev.rfu.config.categories.PartySettings
import cloud.glitchdev.rfu.config.categories.SeaCreatureConfig
import cloud.glitchdev.rfu.config.categories.TrophyFishing
import cloud.glitchdev.rfu.config.migration.ConfigMigration
import cloud.glitchdev.rfu.constants.text.Emoji
import cloud.glitchdev.rfu.feature.cosmetics.CosmeticsCommand
import cloud.glitchdev.rfu.utils.Chat
import cloud.glitchdev.rfu.utils.network.VersionHttp.isOutdated
import com.teamresourceful.resourcefulconfig.api.types.info.ResourcefulConfigLink
import com.teamresourceful.resourcefulconfig.api.types.options.TranslatableValue
import com.teamresourceful.resourcefulconfigkt.api.ConfigKt
import cloud.glitchdev.rfu.utils.PlatformUtils

object RFUSettings : ConfigKt("rfu/settings") {
    override val name: TranslatableValue
        get() = Literal("RiccioFishingUtils - v$RFU_VERSION")
    override val description: TranslatableValue
        get() = Literal("Settings for the greatest hit mod RFU")
    override val links = arrayOf(
        ResourcefulConfigLink.create(
            "https://discord.gg/JfrXm6TqXz", "rfu:emoji/discord", Literal("RFU Discord")
        ),
        ResourcefulConfigLink.create(
            "https://github.com/ricciow/ricciofishingutils-modern", "rfu:emoji/github", Literal("GitHub")
        ),
        ResourcefulConfigLink.create(
            "https://www.patreon.com/cw/Ricciow", "rfu:emoji/patreon", Literal("Patreon")
        ),
        ResourcefulConfigLink.create(
            "https://ko-fi.com/ricciow", "rfu:emoji/kofi", Literal("Ko-fi")
        ),
    )

    init {
        separator {
            title = "Your mod is up to date!"
            description = "Good job!"
            condition = { !isOutdated }
        }

        separator {
            title = "§cYour mod is outdated!"
            description = "You should update!"
            condition = { isOutdated }
        }

        element(EmojiConfigButton({ Emoji.icon("discord") }, "RFU Discord", "\nJoin the rfu discord!", "Join") {
            PlatformUtils.openUri("https://discord.gg/JfrXm6TqXz")
        })

        element(EmojiConfigButton({ Emoji.icon("github") }, "Github", "\nContribute to the mod's development! Leave a star <3", "Open") {
            PlatformUtils.openUri("https://github.com/ricciow/ricciofishingutils-modern")
        })

        element(EmojiConfigButton({ Emoji.icon("patreon") }, "Patreon", "\nHelp me maintain the servers, not really a must but thanks if you do <3", "Open") {
            PlatformUtils.openUri("https://www.patreon.com/cw/Ricciow")
        })

        element(EmojiConfigButton({ Emoji.icon("kofi") }, "Ko-fi", "\nSupport RFU with a one-time donation!", "Open") {
            PlatformUtils.openUri("https://ko-fi.com/ricciow")
        })

        button {
            title = "Achievements"
            description = "See your rfu achievements!"
            text = "See"

            onClick {
                mc.schedule {
                    mc.gui.setScreen(null)

                    Chat.sendCommand("rfuachievements")
                }
            }
        }

        button {
            title = "Party Finder"
            description = "Click it or use /rfupf!"
            text = "Open"

            onClick {
                mc.schedule {
                    mc.gui.setScreen(null)

                    Chat.sendCommand("rfupf")
                }
            }
        }

        button {
            title = "Best Pets to Level"
            description = "Click it or use /rfupets!"
            text = "Open"

            onClick {
                mc.schedule {
                    mc.gui.setScreen(null)

                    Chat.sendCommand("rfupets")
                }
            }
        }

        button {
            title = "Daily Streaks"
            description = "Click it or use /rfudailies!"
            text = "Open"

            onClick {
                mc.schedule {
                    mc.gui.setScreen(null)

                    Chat.sendCommand("rfudailies")
                }
            }
        }

        button {
            title = "Move Hud"
            description = "Click it or use /rfumove!"
            text = "Move"

            onClick {
                mc.schedule {
                    mc.gui.setScreen(null)

                    Chat.sendCommand("rfumove")
                }
            }
        }
    }

    var moveHudKeybind by key(0) {
        name = Literal("Move HUD Keybind")
        description = Literal("Keybind to open the HUD editing GUI (/rfumove).")
    }

    init {
        button {
            title = "See Commands"
            description = "See what commands RFU has to offer!"
            text = "See"

            onClick {
                mc.schedule {
                    mc.gui.setScreen(null)

                    Chat.sendCommand("rfuhelp")
                }
            }
        }

        button {
            title = "Edit Cosmetics"
            description = "Click it or use /rfucosmetics!"
            text = "Open"

            onClick {
                mc.schedule {
                    mc.gui.setScreen(null)
                    Chat.sendCommand("rfucosmetics")
                }
            }
        }

        category(GeneralFishing)
        category(DailyStreakSettings)
        category(LavaFishing)
        category(HotSpotSettings)
        category(InkFishing)
        category(JerryFishing)
        category(LotusAtollSettings)
        category(TrophyFishing)
        category(SeaCreatureConfig)
        category(DropsSettings)
        category(PartySettings)
        category(OtherSettings)
        category(BackendSettings)
        category(DevSettings)
    }

    var rfuConfigVersion by int(ConfigMigration.CURRENT_VERSION) {
        name = Literal("Config Version")
        description = Literal("Internal version used for config migrations.")
        condition = { false }
    }
}
