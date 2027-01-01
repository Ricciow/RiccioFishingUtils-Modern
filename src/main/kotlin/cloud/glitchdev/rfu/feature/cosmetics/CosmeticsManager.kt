package cloud.glitchdev.rfu.feature.cosmetics

import cloud.glitchdev.rfu.config.categories.OtherSettings
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.lifecycle.registerCloseConfigEvent
import cloud.glitchdev.rfu.events.managers.render.registerPlayerRenderStateEvent
import cloud.glitchdev.rfu.feature.Feature
import cloud.glitchdev.rfu.feature.RFUFeature
import cloud.glitchdev.rfu.model.cosmetics.ActiveCosmetic
import cloud.glitchdev.rfu.model.cosmetics.CosmeticPartFlags
import cloud.glitchdev.rfu.model.cosmetics.CosmeticUnlocks
import cloud.glitchdev.rfu.model.cosmetics.NameStyle
import cloud.glitchdev.rfu.model.cosmetics.PersonalCosmetics
import cloud.glitchdev.rfu.model.cosmetics.PlayerCosmeticSelection
import cloud.glitchdev.rfu.utils.World
import com.google.common.collect.MapMaker
import net.minecraft.client.multiplayer.PlayerInfo
import net.minecraft.client.renderer.entity.state.AvatarRenderState
import net.minecraft.network.chat.Component
import net.minecraft.world.entity.Avatar
import net.minecraft.world.entity.player.Player
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

@RFUFeature
object CosmeticsManager : Feature {
    private const val RENDER_EVENT_PRIORITY = 30
    private const val MAX_CACHE_SIZE = 512
    private const val CHAT_LAYOUT_FLAG_MASK = (1 shl 12) - 1

    @Volatile
    var unlocks: CosmeticUnlocks = CosmeticUnlocks.DEFAULT_LOCKED
        private set
    @Volatile
    var localSelection: PlayerCosmeticSelection? = null
        private set
    @Volatile
    var hasSyncedPersonalState: Boolean = false
        private set

    private val activePresets = HashMap<String, NameStyle>()
    private val remoteEntries = HashMap<UUID, ActiveCosmetic>()
    private val activeStylesByUuid = ConcurrentHashMap<UUID, NameStyle>()
    private val activeStylesByNameLower = ConcurrentHashMap<String, Pair<String, NameStyle>>()
    private val uuidToNameLower = ConcurrentHashMap<UUID, String>()

    private val catalogVersion = AtomicLong(0L)
    private val chatLayoutVersion = AtomicLong(0L)
    @Volatile
    private var catalogToken = Any()

    private val nameTagCache = ConcurrentHashMap<UUID, AnimatedRenderEntry<Component>>()
    private val tabCache = ConcurrentHashMap<UUID, AnimatedRenderEntry<Component>>()
    private val componentTabCache: MutableMap<Component, AnimatedRenderEntry<Component?>> =
        MapMaker().weakKeys().makeMap()

    override fun onInitialize(scope: EventScope) {
        scope.registerPlayerRenderStateEvent(priority = RENDER_EVENT_PRIORITY) { avatar, state ->
            applyCosmeticNameTag(avatar, state)
        }
        scope.registerCloseConfigEvent {
            clearCaches()
        }
        scope.onClose {
            clearCaches()
        }
    }

    val currentCatalogVersion: Long
        get() = catalogVersion.get()

    internal val currentChatLayoutVersion: Long
        get() = chatLayoutVersion.get()

    internal val currentCatalogToken: Any
        get() = catalogToken

    internal fun activeChatStylesOrNull(): Map<String, Pair<String, NameStyle>>? {
        if (!World.isInSkyblock || !OtherSettings.cosmeticsEnabled || activeStylesByNameLower.isEmpty()) return null
        return activeStylesByNameLower
    }

    fun getStyle(uuid: UUID): NameStyle? = activeStylesByUuid[uuid]

    fun getStyleByUsername(username: String): NameStyle? {
        if (!OtherSettings.cosmeticsEnabled || username.isBlank()) return null
        return activeStylesByNameLower[username.lowercase()]?.second
    }

    fun getLocalEffectiveStyle(): NameStyle? = localSelection?.resolveEffectiveStyle(unlocks)

    fun applyPersonalState(state: PersonalCosmetics) {
        unlocks = state.toUnlocks()
        localSelection = state.selection
        hasSyncedPersonalState = true
    }

    fun setRemoteEntry(uuid: UUID, entry: ActiveCosmetic) {
        val prevStyle = activeStylesByUuid[uuid]
        val prevName = uuidToNameLower[uuid]
        val prevDisplayName = prevName?.let { activeStylesByNameLower[it]?.first }
        val newStyle = resolveEntryStyle(entry)
        val newDisplayName = if (newStyle != null && entry.username.isNotBlank()) entry.username else null
        val newName = newDisplayName?.lowercase()
        remoteEntries[uuid] = entry
        if (prevStyle == newStyle && prevName == newName && prevDisplayName == newDisplayName) return
        setPlayerStyle(uuid, entry.username, newStyle)
        val layoutChanged = prevName != newName || !hasSameChatLayout(prevStyle, newStyle)
        recomputeStateAndClearCaches(layoutChanged)
    }

    fun removeRemoteStyle(uuid: UUID) {
        val hadStyle = activeStylesByUuid[uuid] != null
        remoteEntries.remove(uuid)
        setPlayerStyle(uuid, null, null)
        recomputeStateAndClearCaches(hadStyle)
    }

    fun syncRemotePlayers(players: Map<UUID, ActiveCosmetic>) {
        remoteEntries.clear()
        remoteEntries.putAll(players)
        activeStylesByUuid.clear()
        activeStylesByNameLower.clear()
        uuidToNameLower.clear()
        for ([uuid, entry] in players) {
            setPlayerStyle(uuid, entry.username, resolveEntryStyle(entry))
        }
        recomputeStateAndClearCaches(layoutChanged = true)
    }

    fun syncRemotePresets(presets: Map<String, NameStyle>) {
        val changedIds = (activePresets.keys + presets.keys).filterTo(hashSetOf()) { activePresets[it] != presets[it] }
        activePresets.clear()
        activePresets.putAll(presets)
        refreshPresetStyles(changedIds)
    }

    fun setRemotePreset(id: String, style: NameStyle?) {
        val previous = if (style == null) activePresets.remove(id) else activePresets.put(id, style)
        if (previous != style) refreshPresetStyles(setOf(id))
    }

    @JvmStatic
    fun styleTabComponentOrNull(original: Component?): Component? {
        if (original == null) return null
        val styles = activeChatStylesOrNull() ?: return null
        val token = catalogToken

        val cached = componentTabCache[original]
        if (cached != null && cached.token === token) {
            return cached.getOrRender()
        }

        val prepared = if (CosmeticTextParser.hasPotentialPlayerMatch(original.visualOrderText, styles)) {
            NameStyleFormatter.prepareComponent(original, styles)
        } else null

        val entry = when {
            prepared == null -> AnimatedRenderEntry.static<Component?>(token, null)
            prepared.isAnimated -> AnimatedRenderEntry.animated<Component?>(token) { nowMs -> prepared.render(nowMs) }
            else -> AnimatedRenderEntry.static<Component?>(token, prepared.render(System.currentTimeMillis()))
        }
        componentTabCache[original] = entry
        return entry.rendered
    }

    @JvmStatic
    fun styleTabName(playerInfo: PlayerInfo, original: Component): Component {
        if (!World.isInSkyblock || !OtherSettings.cosmeticsEnabled) return original
        if (activeStylesByUuid.isEmpty() && activeStylesByNameLower.isEmpty()) return original

        val profileId = playerInfo.profile.id
        val token = catalogToken

        val cached = tabCache[profileId]
        val sourceText = if (cached != null && cached.token === token) {
            if (cached.sourceRef === original) return cached.getOrRender()
            val text = original.string
            if (cached.sourceKey == text) {
                cached.sourceRef = original
                return cached.getOrRender()
            }
            text
        } else {
            original.string
        }

        val directStyle = activeStylesByUuid[profileId]
        val prepared = if (directStyle != null && playerInfo.profile.name.isNotBlank()) {
            NameStyleFormatter.prepareNameTag(original, playerInfo.profile.name, directStyle)
        } else {
            NameStyleFormatter.prepareComponent(original, activeStylesByNameLower)
        }

        val entry = buildComponentEntry(token, sourceText, original, prepared)
        if (tabCache.size >= MAX_CACHE_SIZE) tabCache.clear()
        tabCache[profileId] = entry
        return entry.rendered
    }

    private fun applyCosmeticNameTag(avatar: Avatar, state: AvatarRenderState) {
        if (!World.isInSkyblock || !OtherSettings.cosmeticsEnabled) return
        val nameTag = state.nameTag ?: return
        if (avatar !is Player) return

        val uuid = avatar.uuid
        val style = activeStylesByUuid[uuid] ?: return
        val playerName = avatar.gameProfile.name
        if (playerName.isBlank()) return

        val lower = playerName.lowercase()
        if (uuidToNameLower[uuid] != lower) {
            uuidToNameLower[uuid] = lower
            activeStylesByNameLower[lower] = playerName to style
            ItemLoreCosmetics.clearCaches()
        }

        val token = catalogToken

        val cached = nameTagCache[uuid]
        val sourceText = if (cached != null && cached.token === token) {
            if (cached.sourceRef === nameTag) {
                state.nameTag = cached.getOrRender()
                return
            }
            val text = nameTag.string
            if (cached.sourceKey == text) {
                cached.sourceRef = nameTag
                state.nameTag = cached.getOrRender()
                return
            }
            text
        } else {
            nameTag.string
        }

        val prepared = NameStyleFormatter.prepareNameTag(nameTag, playerName, style)
        val entry = buildComponentEntry(token, sourceText, nameTag, prepared)
        if (nameTagCache.size >= MAX_CACHE_SIZE) nameTagCache.clear()
        nameTagCache[uuid] = entry
        state.nameTag = entry.rendered
    }

    private fun buildComponentEntry(
        token: Any,
        sourceText: String,
        fallback: Component,
        prepared: NameStyleFormatter.PreparedComponent?
    ): AnimatedRenderEntry<Component> = when {
        prepared == null -> AnimatedRenderEntry.static(token, fallback, sourceText, fallback)
        prepared.isAnimated -> AnimatedRenderEntry.animated(token, sourceText, fallback) { nowMs -> prepared.render(nowMs) }
        else -> AnimatedRenderEntry.static(token, prepared.render(System.currentTimeMillis()), sourceText, fallback)
    }

    private fun refreshPresetStyles(changedIds: Set<String>) {
        if (changedIds.isEmpty()) return
        var layoutChanged = false
        for ([uuid, entry] in remoteEntries) {
            if (entry.presetId?.lowercase() in changedIds) {
                val prevStyle = activeStylesByUuid[uuid]
                val newStyle = resolveEntryStyle(entry)
                if (!hasSameChatLayout(prevStyle, newStyle)) {
                    layoutChanged = true
                }
                setPlayerStyle(uuid, entry.username, newStyle)
            }
        }
        recomputeStateAndClearCaches(layoutChanged)
    }

    private fun resolveEntryStyle(entry: ActiveCosmetic): NameStyle? {
        if (entry.style != null) return entry.style
        val presetId = entry.presetId?.trim()?.lowercase()?.takeIf { it.isNotEmpty() } ?: return null
        val base = activePresets[presetId] ?: return null
        val allowedParts = base.flags and CosmeticPartFlags.PRESET_ALLOWED_MASK
        val effectiveEnabled = (entry.flags ?: 0) and allowedParts
        val resolvedFlags = CosmeticPartFlags.applyPresetFlags(base.flags, effectiveEnabled)
        return base.copy(
            flags = resolvedFlags,
            parts = CosmeticPartFlags.filterPartStyles(base.parts, effectiveEnabled),
            prefixEmojiId = entry.prefixEmojiId,
            suffixEmojiId = entry.suffixEmojiId
        )
    }

    private fun setPlayerStyle(uuid: UUID, username: String?, style: NameStyle?) {
        val previousNameKey = uuidToNameLower.remove(uuid)
        if (previousNameKey != null) {
            activeStylesByNameLower.remove(previousNameKey)
        }

        if (style == null) {
            activeStylesByUuid.remove(uuid)
        } else {
            activeStylesByUuid[uuid] = style
            if (!username.isNullOrBlank()) {
                val key = username.lowercase()
                activeStylesByNameLower[key] = username to style
                uuidToNameLower[uuid] = key
            }
        }
    }

    private fun hasSameChatLayout(a: NameStyle?, b: NameStyle?): Boolean {
        if (a === b) return true
        if (a == null || b == null) return false
        return (a.flags and CHAT_LAYOUT_FLAG_MASK) == (b.flags and CHAT_LAYOUT_FLAG_MASK) &&
            a.prefixEmojiId == b.prefixEmojiId &&
            a.suffixEmojiId == b.suffixEmojiId
    }

    private fun recomputeStateAndClearCaches(layoutChanged: Boolean = true) {
        catalogVersion.incrementAndGet()
        if (layoutChanged) {
            chatLayoutVersion.incrementAndGet()
        }
        catalogToken = Any()
        clearCaches()
    }

    private fun clearCaches() {
        nameTagCache.clear()
        tabCache.clear()
        componentTabCache.clear()
        ChatCosmetics.clearCaches()
        ItemLoreCosmetics.clearCaches()
    }
}