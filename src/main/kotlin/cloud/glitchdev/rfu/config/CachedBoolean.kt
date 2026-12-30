package cloud.glitchdev.rfu.config

import com.teamresourceful.resourcefulconfigkt.api.ConfigDelegateProvider
import com.teamresourceful.resourcefulconfigkt.api.RConfigKtEntry
import com.teamresourceful.resourcefulconfigkt.api.builders.EntriesBuilder
import kotlin.reflect.KProperty

class CachedBoolean(
    private val provider: ConfigDelegateProvider<RConfigKtEntry<Boolean>>,
    private val onChange: ((Boolean, Boolean) -> Unit)? = null,
) {
    operator fun provideDelegate(entries: EntriesBuilder, property: KProperty<*>): Delegate {
        val entry = provider.provideDelegate(entries, property)
        return Delegate(entry, onChange)
    }

    fun onChange(action: (oldValue: Boolean, newValue: Boolean) -> Unit) =
        CachedBoolean(provider, action)

    class Delegate(
        private val entry: RConfigKtEntry<Boolean>,
        private val onChange: ((Boolean, Boolean) -> Unit)? = null,
    ) {
        @Volatile
        private var cached: Boolean = entry.get()

        init {
            val previous = entry.onChange
            entry.onChange = { old, new ->
                cached = new
                previous(old, new)
                onChange?.invoke(old, new)
            }
        }

        operator fun getValue(thisRef: Any?, property: KProperty<*>): Boolean = cached

        operator fun setValue(thisRef: Any?, property: KProperty<*>, value: Boolean) {
            cached = value
            entry.set(value)
        }
    }
}
