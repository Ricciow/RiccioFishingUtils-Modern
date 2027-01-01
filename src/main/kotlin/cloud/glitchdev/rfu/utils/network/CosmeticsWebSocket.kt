package cloud.glitchdev.rfu.utils.network

import cloud.glitchdev.rfu.RiccioFishingUtils.API_URL
import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.config.categories.BackendSettings
import cloud.glitchdev.rfu.config.categories.OtherSettings
import cloud.glitchdev.rfu.constants.text.TextColor
import cloud.glitchdev.rfu.events.AutoRegister
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.RegisteredEvent
import cloud.glitchdev.rfu.events.managers.connection.registerConnectionStatusChangedEvent
import cloud.glitchdev.rfu.events.managers.ui.registerErrorMessageEvent
import cloud.glitchdev.rfu.feature.cosmetics.CosmeticsManager
import cloud.glitchdev.rfu.gui.window.CosmeticsWindow
import cloud.glitchdev.rfu.model.cosmetics.ActiveCosmetic
import cloud.glitchdev.rfu.model.cosmetics.NameStyle
import cloud.glitchdev.rfu.model.cosmetics.PersonalCosmetics
import cloud.glitchdev.rfu.model.cosmetics.PlayerCosmeticSelection
import cloud.glitchdev.rfu.model.network.WebSocketEvent
import cloud.glitchdev.rfu.model.network.WebSocketEventType
import cloud.glitchdev.rfu.utils.Chat
import cloud.glitchdev.rfu.utils.Coroutines
import cloud.glitchdev.rfu.utils.RFULogger
import cloud.glitchdev.rfu.utils.TextUtils
import com.google.gson.Gson
import com.google.gson.JsonParser
import com.google.gson.reflect.TypeToken
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import java.util.UUID
import kotlin.random.Random
import kotlin.time.Duration.Companion.milliseconds

@AutoRegister
object CosmeticsWebSocket : RegisteredEvent {
    private const val SYNC_REFRESH_JITTER_MS = 2_000L

    private val gson = Gson()
    private val playerUpdateType = object : TypeToken<WebSocketEvent<ActiveCosmetic>>() {}.type
    private val playerListType = object : TypeToken<List<ActiveCosmetic>>() {}.type
    private val personalStateType = object : TypeToken<WebSocketEvent<PersonalCosmetics>>() {}.type
    private val presetMapType = object : TypeToken<Map<String, NameStyle>>() {}.type

    private class CatalogFetch(val url: String) {
        val playerChanges = mutableMapOf<UUID, ActiveCosmetic?>()
    }

    private class PresetFetch(val url: String)

    private data class PresetChange(val revision: Long, val style: NameStyle?)

    private var activeScope: EventScope? = null
    private var catalogRefreshJob: Job? = null
    private var catalogFetch: CatalogFetch? = null
    private var appliedCatalogUrl: String? = null
    private var appliedCatalogEtag: String? = null
    private var presetRefreshJob: Job? = null
    private var presetFetch: PresetFetch? = null
    private var appliedPresetUrl: String? = null
    private var appliedPresetEtag: String? = null
    private var presetSnapshotRevision = -1L
    private val presetChanges = mutableMapOf<String, PresetChange>()

    override fun register(scope: EventScope) {
        RFULogger.dev("Registering CosmeticsWebSocket")
        activeScope = scope
        scope.onClose {
            resetSync()
            activeScope = null
        }

        scope.registerConnectionStatusChangedEvent { connected ->
            if (connected) {
                fetchPlayersHttp()
                if (CosmeticsWindow.isOpen) requestPersonalState()
            } else {
                resetSync()
                mc.execute { CosmeticsWindow.onBackendDisconnected() }
            }
        }

        scope.registerErrorMessageEvent { message, origin ->
            if (origin.contains("/cosmetics/")) {
                mc.execute {
                    val handled = CosmeticsWindow.onServerError(message)
                    if (!handled) {
                        Chat.sendMessage(TextUtils.rfuLiteral("Cosmetics error: $message", TextColor.LIGHT_RED))
                    }
                }
            }
        }

        WebSocketClient.subscribe("/topic/cosmetics", ::handlePlayerMessage)
        WebSocketClient.subscribe("/topic/cosmetics/presets", ::handlePresetMessage)
        WebSocketClient.subscribe("/app/topic/cosmetics/presets", ::handlePresetMessage)
        WebSocketClient.subscribe("/user/queue/cosmetics", ::handlePersonalMessage)

        if (!BackendSettings.backendAccepted && OtherSettings.cosmeticsEnabled) {
            executeCatalogHttpFetch(allowDisconnected = true)
            fetchPresetsHttp(allowDisconnected = true)
        }
    }

    @Synchronized
    private fun resetSync() {
        catalogRefreshJob?.cancel()
        catalogRefreshJob = null
        catalogFetch = null
        presetRefreshJob?.cancel()
        presetRefreshJob = null
        presetFetch = null
        presetSnapshotRevision = -1L
        presetChanges.clear()
    }

    fun requestPersonalState() {
        if (!WebSocketClient.isConnected) return
        WebSocketClient.send("/app/cosmetics/me", "")
    }

    fun updateSelection(selection: PlayerCosmeticSelection) {
        WebSocketClient.send("/app/cosmetics/update", selection)
    }

    fun deleteSelection() {
        WebSocketClient.send("/app/cosmetics/delete", "")
    }

    @Synchronized
    private fun fetchPlayersHttp(jitterMs: Long = 0L) {
        catalogRefreshJob?.cancel()
        val scope = activeScope
        if (jitterMs > 0L && scope != null) {
            val waitMs = Random.nextLong(jitterMs)
            catalogRefreshJob = Coroutines.launch(scope) {
                delay(waitMs.milliseconds)
                executeCatalogHttpFetch()
            }
            return
        }
        executeCatalogHttpFetch()
    }

    @Synchronized
    private fun executeCatalogHttpFetch(allowDisconnected: Boolean = false) {
        if (!allowDisconnected && !WebSocketClient.isConnected) return
        val url = "$API_URL/cosmetics"
        val fetch = CatalogFetch(url)
        catalogFetch = fetch
        Network.getRequest(url, cache = CachePolicy.Persistent()) { response ->
            finishCatalogFetch(fetch, response)
        }
    }

    @Synchronized
    private fun finishCatalogFetch(fetch: CatalogFetch, response: Network.Response) {
        if (catalogFetch !== fetch) return
        catalogFetch = null
        if (response.isNotModified() && appliedCatalogUrl == fetch.url && appliedCatalogEtag != null) {
            appliedCatalogEtag = response.etag ?: appliedCatalogEtag
            RFULogger.dev("Cosmetics catalog unchanged (304 Not Modified)")
            return
        }
        if (!response.isSuccessful()) {
            RFULogger.warn("Failed to fetch cosmetics catalog via HTTP (status=${response.statusCode})")
            return
        }
        val body = response.body ?: return
        if (applyCatalogSnapshot(body, fetch.playerChanges)) {
            appliedCatalogUrl = if (response.etag != null) fetch.url else null
            appliedCatalogEtag = response.etag
            if (response.isNotModified()) {
                RFULogger.dev("Hydrated cosmetics catalog from ETag cache (304 Not Modified)")
            }
        } else {
            Network.clearCache(fetch.url)
        }
    }

    private fun applyCatalogSnapshot(body: String, pendingChanges: Map<UUID, ActiveCosmetic?>): Boolean {
        return try {
            val snapshot = gson.fromJson<List<ActiveCosmetic>>(body, playerListType) ?: return false
            val players = mutableMapOf<UUID, ActiveCosmetic>()
            for (entry in snapshot) {
                val uuid = runCatching { UUID.fromString(entry.uuid) }.getOrNull() ?: continue
                players[uuid] = entry
            }
            for ([uuid, entry] in pendingChanges) {
                if (entry == null) players.remove(uuid) else players[uuid] = entry
            }
            CosmeticsManager.syncRemotePlayers(players)
            RFULogger.dev("Synced ${players.size} active cosmetic(s) via HTTP")
            true
        } catch (e: Exception) {
            RFULogger.error("Error parsing cosmetics catalog HTTP response: ", e)
            false
        }
    }

    @Synchronized
    private fun handlePlayerMessage(msg: String) {
        try {
            val root = JsonParser.parseString(msg).asJsonObject
            val rawType = root.get("type")?.asString ?: return
            val eventType = runCatching { WebSocketEventType.valueOf(rawType) }.getOrNull() ?: return

            when (eventType) {
                WebSocketEventType.SYNC -> fetchPlayersHttp(jitterMs = SYNC_REFRESH_JITTER_MS)
                WebSocketEventType.CREATED, WebSocketEventType.UPDATED -> {
                    val event = gson.fromJson<WebSocketEvent<ActiveCosmetic>>(msg, playerUpdateType)
                    val entry = event.data ?: return
                    val uuid = runCatching { UUID.fromString(entry.uuid) }.getOrNull() ?: return
                    catalogFetch?.playerChanges?.set(uuid, entry)
                    CosmeticsManager.setRemoteEntry(uuid, entry)
                }
                WebSocketEventType.DELETED -> {
                    val rawId = root.get("id")?.takeIf { !it.isJsonNull }?.asString ?: return
                    val uuid = runCatching { UUID.fromString(rawId) }.getOrNull() ?: return
                    catalogFetch?.playerChanges?.set(uuid, null)
                    CosmeticsManager.removeRemoteStyle(uuid)
                }
            }
        } catch (e: Exception) {
            RFULogger.error("Error parsing cosmetic player WebSocket message: ", e)
        }
    }

    @Synchronized
    private fun fetchPresetsHttp(allowDisconnected: Boolean = false) {
        if (!allowDisconnected && !WebSocketClient.isConnected) return
        val url = "$API_URL/cosmetics/presets"
        val fetch = PresetFetch(url)
        presetFetch = fetch
        Network.getRequest(url, cache = CachePolicy.Persistent()) { response ->
            finishPresetFetch(fetch, response)
        }
    }

    @Synchronized
    private fun finishPresetFetch(fetch: PresetFetch, response: Network.Response) {
        if (presetFetch !== fetch) return
        presetFetch = null
        val body = response.body
        if (response.isNotModified() && appliedPresetUrl == fetch.url && appliedPresetEtag != null) {
            appliedPresetEtag = response.etag ?: appliedPresetEtag
            if (body != null) {
                runCatching { JsonParser.parseString(body).asJsonObject.get("revision").asLong }
                    .getOrNull()
                    ?.let { rev ->
                        presetSnapshotRevision = maxOf(presetSnapshotRevision, rev)
                        presetChanges.values.removeIf { it.revision <= presetSnapshotRevision }
                    }
            }
            RFULogger.dev("Cosmetic presets unchanged (304 Not Modified)")
            return
        }
        if (!response.isSuccessful() || body == null) {
            RFULogger.warn("Failed to fetch cosmetic presets via HTTP (status=${response.statusCode})")
            return
        }
        if (applyPresetSnapshot(body)) {
            appliedPresetUrl = if (response.etag != null) fetch.url else null
            appliedPresetEtag = response.etag
            if (response.isNotModified()) {
                RFULogger.dev("Hydrated cosmetic presets from ETag cache (304 Not Modified)")
            }
        } else {
            Network.clearCache(fetch.url)
        }
    }

    private fun applyPresetSnapshot(body: String): Boolean {
        return try {
            val snapshot = JsonParser.parseString(body).asJsonObject
            val revision = snapshot.get("revision").asLong
            if (revision <= presetSnapshotRevision) return true
            val presets = gson.fromJson<Map<String, NameStyle>>(snapshot.get("data"), presetMapType) ?: return false
            CosmeticsManager.syncRemotePresets(withPresetChanges(presets, revision))
            presetSnapshotRevision = revision
            presetChanges.values.removeIf { it.revision <= revision }
            true
        } catch (e: Exception) {
            RFULogger.error("Error parsing cosmetic presets HTTP response: ", e)
            false
        }
    }

    @Synchronized
    private fun handlePresetMessage(msg: String) {
        try {
            val root = JsonParser.parseString(msg).asJsonObject
            val type = WebSocketEventType.valueOf(root.get("type").asString)
            if (type == WebSocketEventType.SYNC) {
                val scope = activeScope ?: return
                presetRefreshJob?.cancel()
                presetRefreshJob = Coroutines.launch(scope) {
                    delay(Random.nextLong(SYNC_REFRESH_JITTER_MS).milliseconds)
                    fetchPresetsHttp()
                }
                return
            }

            val revision = root.get("revision").asLong
            if (revision <= presetSnapshotRevision) return
            val id = root.get("id").asString.lowercase()
            if ((presetChanges[id]?.revision ?: -1) >= revision) return
            val style = if (type == WebSocketEventType.DELETED) null
                else gson.fromJson(root.get("data"), NameStyle::class.java) ?: return
            presetChanges[id] = PresetChange(revision, style)
            CosmeticsManager.setRemotePreset(id, style)
        } catch (e: Exception) {
            RFULogger.error("Error parsing cosmetic presets WebSocket message: ", e)
        }
    }

    private fun withPresetChanges(presets: Map<String, NameStyle>, revision: Long): Map<String, NameStyle> {
        val merged = presets.mapKeys { [id, _] -> id.lowercase() }.toMutableMap()
        for ([id, change] in presetChanges) {
            if (change.revision <= revision) continue
            if (change.style == null) merged.remove(id) else merged[id] = change.style
        }
        return merged
    }

    private fun handlePersonalMessage(msg: String) {
        try {
            val event = gson.fromJson<WebSocketEvent<PersonalCosmetics>>(msg, personalStateType)
            val state = event.data ?: return
            CosmeticsManager.applyPersonalState(state)
            mc.execute { CosmeticsWindow.onServerStateUpdated() }
        } catch (e: Exception) {
            RFULogger.error("Error parsing personal cosmetics WebSocket message: ", e)
        }
    }
}