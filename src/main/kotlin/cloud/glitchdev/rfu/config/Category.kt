package cloud.glitchdev.rfu.config

import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.access.ConfigScreenInvoker
import cloud.glitchdev.rfu.config.configList.ConfigListBuilder
import cloud.glitchdev.rfu.config.configList.ConfigListProperty
import com.teamresourceful.resourcefulconfig.api.types.info.ResourcefulConfigLink
import com.teamresourceful.resourcefulconfigkt.api.CategoryKt
import com.teamresourceful.resourcefulconfigkt.api.builders.SeparatorBuilder
import com.teamresourceful.resourcefulconfigkt.api.builders.TypeBuilder

/**
 * Extends CategoryKt to add dualSeparator and reloadScreen functionality
 */
open class Category(id: String) : CategoryKt(id) {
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

    inline fun <reified T : Any> list(
        values: List<T> = emptyList(),
        id: String? = null,
        noinline builder: ConfigListBuilder.() -> Unit = {}
    ) = ConfigListProperty(T::class.javaObjectType, values, id, builder)

    fun bool(
        value: Boolean,
        builder: TypeBuilder.() -> Unit = {},
    ) = CachedBoolean(boolean(value, builder))

    fun bool(
        value: Boolean,
        builder: TypeBuilder.() -> Unit = {},
        onChanged: (oldValue: Boolean, newValue: Boolean) -> Unit,
    ) = CachedBoolean(boolean(value, builder), onChanged)

    fun reloadableBoolean(
        value: Boolean,
        builder: TypeBuilder.() -> Unit = {}
    ) = bool(value, builder) { _, _ ->
        reloadScreen()
    }

    fun reloadableBoolean(
        value: Boolean,
        builder: TypeBuilder.() -> Unit = {},
        onChanged: (oldValue: Boolean, newValue: Boolean) -> Unit
    ) = bool(value, builder) { oldValue, newValue ->
        reloadScreen()
        onChanged(oldValue, newValue)
    }

    fun dualSeparator(builder: SeparatorBuilder.() -> Unit) {
        separator {}
        separator(builder)
    }

    fun reloadScreen() {
        val screen = mc.gui.screen() as? ConfigScreenInvoker
        screen?.`rfu$ReloadAndScroll`()
    }

    fun previewButton(
        previewAction: () -> Unit,
        title: String = "Preview",
        description: String = "Shows a preview of the setting.",
        condition: () -> Boolean = { true }
    ) {
        button {
            this.title = title
            this.description = description
            text = "Preview"
            onClick {
                mc.schedule {
                    mc.gui.setScreen(null)
                    previewAction()
                }
            }
            this.condition = condition
        }
    }

    fun customButton(
        onClickAction: () -> Unit,
        title: String,
        description: String = "",
        buttonText: String = "Open",
        condition: () -> Boolean = { true }
    ) {
        button {
            this.title = title
            this.description = description
            text = buttonText
            onClick {
                mc.schedule {
                    onClickAction()
                }
            }
            this.condition = condition
        }
    }
}
