package cloud.glitchdev.rfu.data.other

import cloud.glitchdev.rfu.constants.text.EmojiData
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.feature.Feature
import cloud.glitchdev.rfu.feature.RFUFeature
import cloud.glitchdev.rfu.utils.JsonFile
import java.util.concurrent.atomic.AtomicLong

@RFUFeature
object EmojiPreferences : Feature {
    @Volatile
    private var file: JsonFile<Data>? = null
    private val version = AtomicLong(0L)

    val disabledVersion: Long
        get() = version.get()

    override fun onInitialize(scope: EventScope) {
        if (file == null) {
            file = JsonFile(filename = "emoji_preferences.json", type = Data::class.java, defaultFactory = ::Data)
            version.incrementAndGet()
        }
    }

    fun isEnabled(emoji: EmojiData): Boolean {
        val disabled = file?.data?.disabled ?: return true
        return disabled.isEmpty() || !disabled.contains(emoji.primaryAlias)
    }

    fun setEnabled(emoji: EmojiData, enabled: Boolean) {
        val preferences = checkNotNull(file)
        val disabled = preferences.data.disabled
        val updated = if (enabled) disabled - emoji.primaryAlias else disabled + emoji.primaryAlias
        if (updated == disabled) return
        preferences.data.disabled = updated
        version.incrementAndGet()
        preferences.save()
    }

    fun isMessageReplacementEnabled(emoji: EmojiData): Boolean {
        val disabled = file?.data?.disabledMessageReplacements ?: return true
        return disabled.isEmpty() || !disabled.contains(emoji.id)
    }

    fun setMessageReplacementEnabled(emoji: EmojiData, enabled: Boolean) {
        val preferences = checkNotNull(file)
        val disabled = preferences.data.disabledMessageReplacements
        val updated = if (enabled) disabled - emoji.id else disabled + emoji.id
        if (updated == disabled) return
        preferences.data.disabledMessageReplacements = updated
        preferences.save()
    }

    private class Data {
        @Volatile
        var disabled: Set<String> = emptySet()
        @Volatile
        var disabledMessageReplacements: Set<String> = emptySet()
    }
}
