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
import net.minecraft.util.FormattedCharSequence
import net.minecraft.world.entity.Avatar
import net.minecraft.world.entity.player.Player
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.atomic.AtomicLong

@RFUFeature
object CosmeticsManager : Feature {
    private const val RENDER_EVENT_PRIORITY = 30
    private const val ANIMATION_FRAME_MS = 33L
    private const val MAX_CACHE_SIZE = 512

    private data class CachedComponent(
        val sourceText: String,
        val catalogVersion: Long,
        val frameBucket: Long,
        val rendered: Component,
        val animatedPrepared: NameStyleFormatter.PreparedComponent?
    )

    private data class CachedTabComponent(
        val catalogToken: Any,
        val frameBucket: Long,
        val rendered: Component?,
        val animatedPrepared: NameStyleFormatter.PreparedComponent?
    )

    private data class CachedChatLine(
        val sourceRef: FormattedCharSequence,
        val catalogVersion: Long,
        val frameBucket: Long,
        val rendered: FormattedCharSequence,
        val animatedPrepared: NameStyleFormatter.PreparedCharSequence?
    )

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
    @Volatile
    private var catalogToken = Any()

    private val nameTagCache = ConcurrentHashMap<UUID, CachedComponent>()
    private val tabCache = ConcurrentHashMap<UUID, CachedComponent>()
    private val componentTabCache: MutableMap<Component, CachedTabComponent> = MapMaker().weakKeys().makeMap()
    private val chatLineCache = ConcurrentHashMap<Int, CachedChatLine>()
    private val scannedChatLines: MutableMap<FormattedCharSequence, Any> = MapMaker().weakKeys().makeMap()
    private val matchedChatLines: MutableMap<FormattedCharSequence, Any> = MapMaker().weakKeys().makeMap()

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
        remoteEntries[uuid] = entry
        setPlayerStyle(uuid, entry.username, resolveEntryStyle(entry))
        recomputeStateAndClearCaches()
    }

    fun removeRemoteStyle(uuid: UUID) {
        remoteEntries.remove(uuid)
        setPlayerStyle(uuid, null, null)
        recomputeStateAndClearCaches()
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
        recomputeStateAndClearCaches()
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

    private fun refreshPresetStyles(changedIds: Set<String>) {
        if (changedIds.isEmpty()) return
        for ([uuid, entry] in remoteEntries) {
            if (entry.presetId?.lowercase() in changedIds) setPlayerStyle(uuid, entry.username, resolveEntryStyle(entry))
        }
        recomputeStateAndClearCaches()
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

    @JvmStatic
    fun styleTabComponentOrNull(original: Component?): Component? {
        if (original == null) return null
        if (!World.isInSkyblock || !OtherSettings.cosmeticsEnabled) return null
        if (activeStylesByNameLower.isEmpty()) return null

        val token = catalogToken
        val cached = componentTabCache[original]
        if (cached != null && cached.catalogToken === token) {
            val prepared = cached.animatedPrepared ?: return cached.rendered
            val nowMs = System.currentTimeMillis()
            val frameBucket = nowMs / ANIMATION_FRAME_MS
            if (cached.frameBucket == frameBucket) {
                return cached.rendered
            }
            val rerendered = prepared.render(nowMs)
            componentTabCache[original] = cached.copy(frameBucket = frameBucket, rendered = rerendered)
            return rerendered
        }

        val prepared = if (NameStyleFormatter.hasPotentialPlayerMatch(original.visualOrderText, activeStylesByNameLower)) {
            NameStyleFormatter.prepareComponent(original, activeStylesByNameLower)
        } else null

        if (prepared == null) {
            componentTabCache[original] = CachedTabComponent(token, 0L, null, null)
            return null
        }

        val nowMs = System.currentTimeMillis()
        val styled = prepared.render(nowMs)
        val animatedPrepared = prepared.takeIf { it.isAnimated }
        val frameBucket = if (animatedPrepared != null) nowMs / ANIMATION_FRAME_MS else 0L
        componentTabCache[original] = CachedTabComponent(token, frameBucket, styled, animatedPrepared)
        return styled
    }

    @JvmStatic
    fun styleTabName(playerInfo: PlayerInfo, original: Component): Component {
        if (!World.isInSkyblock || !OtherSettings.cosmeticsEnabled) return original
        if (activeStylesByUuid.isEmpty() && activeStylesByNameLower.isEmpty()) return original

        val profileId = playerInfo.profile.id
        val version = catalogVersion.get()
        val sourceText = original.string
        val cached = tabCache[profileId]

        if (cached != null && cached.sourceText == sourceText && cached.catalogVersion == version) {
            val prepared = cached.animatedPrepared ?: return cached.rendered
            val nowMs = System.currentTimeMillis()
            val frameBucket = nowMs / ANIMATION_FRAME_MS
            if (cached.frameBucket == frameBucket) {
                return cached.rendered
            }
            val rerendered = prepared.render(nowMs)
            tabCache[profileId] = cached.copy(frameBucket = frameBucket, rendered = rerendered)
            return rerendered
        }

        val directStyle = activeStylesByUuid[profileId]
        val prepared = if (directStyle != null && playerInfo.profile.name.isNotBlank()) {
            NameStyleFormatter.prepareNameTag(original, playerInfo.profile.name, directStyle)
        } else {
            NameStyleFormatter.prepareComponent(original, activeStylesByNameLower)
        }

        val nowMs = System.currentTimeMillis()
        val styled = prepared?.render(nowMs) ?: original
        val animatedPrepared = prepared?.takeIf { it.isAnimated }
        val frameBucket = if (animatedPrepared != null) nowMs / ANIMATION_FRAME_MS else 0L

        if (tabCache.size >= MAX_CACHE_SIZE) {
            tabCache.clear()
        }
        tabCache[profileId] = CachedComponent(sourceText, version, frameBucket, styled, animatedPrepared)
        return styled
    }

    @JvmStatic
    fun trackChatLine(line: FormattedCharSequence) {
        if (!World.isInSkyblock || !OtherSettings.cosmeticsEnabled || activeStylesByNameLower.isEmpty()) return
        val token = catalogToken
        if (scannedChatLines[line] === token) return

        val hasMatch = NameStyleFormatter.hasPotentialPlayerMatch(line, activeStylesByNameLower) &&
            NameStyleFormatter.prepareCharSequence(line, activeStylesByNameLower) != null
        scannedChatLines[line] = token
        if (hasMatch) {
            matchedChatLines[line] = token
        } else {
            matchedChatLines.remove(line)
        }
    }

    @JvmStatic
    fun isTrackedChatLine(line: FormattedCharSequence): Boolean {
        if (matchedChatLines.isEmpty()) return false
        if (!World.isInSkyblock || !OtherSettings.cosmeticsEnabled || activeStylesByNameLower.isEmpty()) return false
        return matchedChatLines[line] === catalogToken
    }

    @JvmStatic
    fun styleChatLine(original: FormattedCharSequence): FormattedCharSequence {
        if (!World.isInSkyblock || !OtherSettings.cosmeticsEnabled) return original
        if (activeStylesByNameLower.isEmpty()) return original

        val version = catalogVersion.get()
        val identity = System.identityHashCode(original)
        val cached = chatLineCache[identity]

        if (cached != null && cached.sourceRef === original && cached.catalogVersion == version) {
            val prepared = cached.animatedPrepared ?: return cached.rendered
            val nowMs = System.currentTimeMillis()
            val frameBucket = nowMs / ANIMATION_FRAME_MS
            if (cached.frameBucket == frameBucket) {
                return cached.rendered
            }
            val rerendered = prepared.render(nowMs)
            chatLineCache[identity] = cached.copy(frameBucket = frameBucket, rendered = rerendered)
            return rerendered
        }

        val prepared = NameStyleFormatter.prepareCharSequence(original, activeStylesByNameLower)
        val nowMs = System.currentTimeMillis()
        val styled = prepared?.render(nowMs) ?: original
        val animatedPrepared = prepared?.takeIf { it.isAnimated }
        val frameBucket = if (animatedPrepared != null) nowMs / ANIMATION_FRAME_MS else 0L

        if (chatLineCache.size >= MAX_CACHE_SIZE) {
            chatLineCache.clear()
        }
        chatLineCache[identity] = CachedChatLine(original, version, frameBucket, styled, animatedPrepared)
        return styled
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

    private fun recomputeStateAndClearCaches() {
        catalogVersion.incrementAndGet()
        catalogToken = Any()
        clearCaches()
    }

    private fun clearCaches() {
        nameTagCache.clear()
        tabCache.clear()
        componentTabCache.clear()
        chatLineCache.clear()
        scannedChatLines.clear()
        matchedChatLines.clear()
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
        }

        val sourceText = nameTag.string
        val version = catalogVersion.get()
        val cached = nameTagCache[uuid]

        if (cached != null && cached.sourceText == sourceText && cached.catalogVersion == version) {
            val prepared = cached.animatedPrepared
            if (prepared == null) {
                state.nameTag = cached.rendered
                return
            }
            val nowMs = System.currentTimeMillis()
            val frameBucket = nowMs / ANIMATION_FRAME_MS
            if (cached.frameBucket == frameBucket) {
                state.nameTag = cached.rendered
                return
            }
            val rerendered = prepared.render(nowMs)
            nameTagCache[uuid] = cached.copy(frameBucket = frameBucket, rendered = rerendered)
            state.nameTag = rerendered
            return
        }

        val prepared = NameStyleFormatter.prepareNameTag(nameTag, playerName, style)
        val nowMs = System.currentTimeMillis()
        val styled = prepared?.render(nowMs) ?: nameTag
        val animatedPrepared = prepared?.takeIf { it.isAnimated }
        val frameBucket = if (animatedPrepared != null) nowMs / ANIMATION_FRAME_MS else 0L

        if (nameTagCache.size >= MAX_CACHE_SIZE) {
            nameTagCache.clear()
        }
        nameTagCache[uuid] = CachedComponent(sourceText, version, frameBucket, styled, animatedPrepared)
        state.nameTag = styled
    }
}