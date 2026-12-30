package cloud.glitchdev.rfu.events.managers.fishing

import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.chat.registerGameEvent
import cloud.glitchdev.rfu.events.managers.connection.registerDisconnectEvent
import cloud.glitchdev.rfu.events.managers.entity.registerEntityAddedEvent
import cloud.glitchdev.rfu.events.managers.entity.registerEntityDataEvent
import cloud.glitchdev.rfu.events.managers.lifecycle.registerTickEvent
import cloud.glitchdev.rfu.events.managers.render.registerParticleEvent
import cloud.glitchdev.rfu.events.managers.render.registerParticleRenderEvent
import cloud.glitchdev.rfu.RiccioFishingUtils
import cloud.glitchdev.rfu.config.categories.HotSpotSettings
import cloud.glitchdev.rfu.constants.fishing.HotSpotConstants
import cloud.glitchdev.rfu.constants.fishing.HotspotType
import cloud.glitchdev.rfu.constants.fishing.LiquidTypes
import cloud.glitchdev.rfu.constants.text.TextColor
import cloud.glitchdev.rfu.constants.text.TextEffects
import cloud.glitchdev.rfu.data.fishing.Hotspot
import cloud.glitchdev.rfu.data.fishing.HotspotCache
import cloud.glitchdev.rfu.data.other.OtherManager
import cloud.glitchdev.rfu.data.other.data.StringSetEntry
import cloud.glitchdev.rfu.events.AutoRegister
import cloud.glitchdev.rfu.events.RegisteredEvent
import cloud.glitchdev.rfu.feature.fishing.FishingSession
import cloud.glitchdev.rfu.utils.Chat
import cloud.glitchdev.rfu.utils.TextUtils
import cloud.glitchdev.rfu.utils.World
import cloud.glitchdev.rfu.utils.dsl.isUser
import cloud.glitchdev.rfu.utils.dsl.toExactRegex
import cloud.glitchdev.rfu.utils.dsl.toUnformattedString
import it.unimi.dsi.fastutil.ints.Int2ObjectOpenHashMap
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs
import kotlin.math.sqrt
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientEntityEvents
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientLevelEvents
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.core.BlockPos
import net.minecraft.core.particles.DustParticleOptions
import net.minecraft.core.particles.ParticleTypes
import net.minecraft.network.chat.ClickEvent
import net.minecraft.network.chat.Component
import net.minecraft.network.chat.HoverEvent
import net.minecraft.network.chat.Style
import net.minecraft.network.protocol.game.ClientboundLevelParticlesPacket
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.phys.Vec3

@AutoRegister
object HotSpotEvents : RegisteredEvent {
    private val hotspots = ConcurrentHashMap<UUID, Hotspot>()
    private val virtualUuids = mutableSetOf<UUID>()
    private val activeLabels = Int2ObjectOpenHashMap<Hotspot>()

    private data class HotspotParticle(
        val pos: Vec3,
        val isSmoke: Boolean
    )

    override fun register(scope: EventScope) {
        HotspotCache.getCachedEntries(null)

        scope.registerGameEvent("""Party > (?:\[[A-Z]+\+*] )?([0-9a-zA-Z_]{3,16}): (.*?) Hotspot (?:\||-) (-?\d+), (-?\d+), (-?\d+)""".toExactRegex()) { _, _, _, matches ->
            val groups = matches?.groupValues ?: return@registerGameEvent
            handleHotspotMessage(
                sender = groups[1],
                stat = groups[2].trim(),
                x = groups[3].toDouble(),
                y = groups[4].toDouble(),
                z = groups[5].toDouble()
            )
        }

        scope.registerGameEvent("""(?:Party > )?(?:\[[A-Z]+\+*] )?([0-9a-zA-Z_]{3,16}): x: (-?\d+), y: (-?\d+), z: (-?\d+) \| (?:(.*?) )?Hotspot(?: at [^|]+)?(?: \| @\w+)?""".toRegex()) { _, _, _, matches ->
            val groups = matches?.groupValues ?: return@registerGameEvent
            val stat = groups[5].trim().ifBlank { "Unknown" }
            handleHotspotMessage(
                sender = groups[1],
                stat = stat,
                x = groups[2].toDouble(),
                y = groups[3].toDouble(),
                z = groups[4].toDouble()
            )
        }

        scope.registerGameEvent("""(?:Party > )?(?:\[[A-Z]+\+*] )?([0-9a-zA-Z_]{3,16}): x: (-?\d+), y: (-?\d+), z: (-?\d+) \| ([^|]+) \| [a-zA-Z0-9_-]+""".toRegex()) { _, _, _, matches ->
            val groups = matches?.groupValues ?: return@registerGameEvent
            handleHotspotMessage(
                sender = groups[1],
                stat = groups[5].trim(),
                x = groups[2].toDouble(),
                y = groups[3].toDouble(),
                z = groups[4].toDouble()
            )
        }

        scope.registerEntityAddedEvent(callback = ::onEntityChanged)
        scope.registerEntityDataEvent(callback = ::onEntityChanged)
        ClientEntityEvents.ENTITY_UNLOAD.register { entity, world ->
            if (world === RiccioFishingUtils.mc.level && entity is ArmorStand) {
                markHotspotVirtual(entity)
            }
        }
        ClientLevelEvents.AFTER_CLIENT_LEVEL_CHANGE.register { _, _ -> clearHotspots() }
        scope.registerDisconnectEvent { clearHotspots() }

        scope.registerTickEvent(interval = 2) { client ->
            if (virtualUuids.isNotEmpty()) expireVirtualHotspots(client.player?.position())
        }

        scope.registerParticleEvent { packet ->
            val particle = getHotspotParticle(packet) ?: return@registerParticleEvent
            val pos = particle.pos
            var closestHotspot = findClosestHotspot(particle)

            if (closestHotspot == null || !isParticleNearHotspot(pos, closestHotspot)) {
                val playerPos = RiccioFishingUtils.mc.player?.position() ?: return@registerParticleEvent
                val rangeDisposeSq = HotSpotConstants.RANGE_DISPOSE_DISTANCE * HotSpotConstants.RANGE_DISPOSE_DISTANCE
                val maxHorizSq = HotSpotConstants.PARTICLE_MAX_HORIZONTAL_DISTANCE * HotSpotConstants.PARTICLE_MAX_HORIZONTAL_DISTANCE
                val expectedLiquid = if (particle.isSmoke) LiquidTypes.LAVA else LiquidTypes.WATER

                var cachedEntry: Pair<BlockPos, cloud.glitchdev.rfu.data.fishing.HotspotData>? = null
                for (entry in HotspotCache.getCachedEntries(World.island)) {
                    val [blockPos, data] = entry
                    if (data.liquid != expectedLiquid) continue
                    val cx = blockPos.x + 0.5
                    val cy = blockPos.y.toDouble()
                    val cz = blockPos.z + 0.5
                    if (abs(pos.y - cy) > HotSpotConstants.PARTICLE_MAX_VERTICAL_DISTANCE) continue
                    val hdx = pos.x - cx
                    val hdz = pos.z - cz
                    if (hdx * hdx + hdz * hdz > maxHorizSq) continue
                    val pdx = playerPos.x - cx
                    val pdy = playerPos.y - cy
                    val pdz = playerPos.z - cz
                    if (pdx * pdx + pdy * pdy + pdz * pdz < rangeDisposeSq) continue
                    cachedEntry = entry
                    break
                }

                if (cachedEntry != null) {
                    val (blockPos, data) = cachedEntry
                    val center = Vec3(blockPos.x + 0.5, blockPos.y.toDouble(), blockPos.z + 0.5)
                    val uuid = UUID.nameUUIDFromBytes("virtual_${blockPos}".toByteArray())

                    val now = System.currentTimeMillis()
                    val buff = if (now - data.lastMetadataUpdate < HotSpotConstants.METADATA_EXPIRY_MS) data.sessionBuff else ""

                    closestHotspot = hotspots.getOrPut(uuid) {
                        virtualUuids.add(uuid)
                        Hotspot(uuid, center, buff, 0f, data.liquid)
                    }
                }
            }

            if (closestHotspot == null) return@registerParticleEvent
            if (!isParticleNearHotspot(pos, closestHotspot)) return@registerParticleEvent

            val horizontalDistance = pos.horizontalDistance(closestHotspot.center)

            if (horizontalDistance < HotSpotConstants.PARTICLE_MAX_HORIZONTAL_DISTANCE) {
                if (virtualUuids.contains(closestHotspot.uuid)) {
                    val inRing = closestHotspot.radius > 0 && abs(horizontalDistance - closestHotspot.radius) <= HotSpotConstants.RADIUS_CANCELLATION_TOLERANCE
                    if (inRing) {
                        closestHotspot.lastUpdate = System.currentTimeMillis()
                    }
                } else {
                    closestHotspot.addParticleDistance(horizontalDistance)
                }

                // Virtual threshold check
                if (virtualUuids.contains(closestHotspot.uuid) && !closestHotspot.isNotified) {
                    closestHotspot.virtualParticleCount++
                    if (closestHotspot.virtualParticleCount >= HotSpotConstants.VIRTUAL_PARTICLE_THRESHOLD) {
                        closestHotspot.isNotified = true
                        HotSpotDetectedEventManager.runTasks(closestHotspot)
                    }
                }

            }
        }

        scope.registerParticleRenderEvent { packet, cancelable ->
            if (!HotSpotSettings.highlightHotSpots) return@registerParticleRenderEvent

            val particle = getHotspotParticle(packet) ?: return@registerParticleRenderEvent
            val closestHotspot = findClosestHotspot(particle) ?: return@registerParticleRenderEvent
            if (!isParticleNearHotspot(particle.pos, closestHotspot)) return@registerParticleRenderEvent

            val horizontalDistance = particle.pos.horizontalDistance(closestHotspot.center)
            if (closestHotspot.radius > 0 &&
                abs(horizontalDistance - closestHotspot.radius) <= HotSpotConstants.RADIUS_CANCELLATION_TOLERANCE
            ) {
                cancelable.cancel()
            }
        }

        scope.registerHotSpotDetectedEvent {
            HotSpotChangedEventManager.runTasks(hotspots.values.toList())
        }

        scope.registerHotSpotDisposeEvent {
            HotSpotChangedEventManager.runTasks(hotspots.values.toList())
        }
    }

    fun isInsideHotspot(pos: Vec3, hotspot: Hotspot): Boolean {
        val horizontalDistance = pos.horizontalDistance(hotspot.center)
        val verticalDistance = abs(pos.y - hotspot.center.y)
        val radius = if (hotspot.radius > 0) hotspot.radius.toDouble() else HotSpotConstants.PARTICLE_DETECTION_RADIUS
        return horizontalDistance <= radius && verticalDistance <= HotSpotConstants.PARTICLE_MAX_VERTICAL_DISTANCE
    }

    fun getHotspotAt(pos: Vec3): Hotspot? {
        return hotspots.values.find { isInsideHotspot(pos, it) }
    }

    fun getAllHotspots(): Collection<Hotspot> = hotspots.values

    fun hasActiveLabels(): Boolean = !activeLabels.isEmpty()

    fun getHotspotForTextEntity(entity: Entity): Hotspot? {
        if (activeLabels.isEmpty() || entity !is ArmorStand || entity.isRemoved) return null
        val id = entity.id
        val hotspot = activeLabels.get(id) ?: activeLabels.get(id - 1) ?: return null
        if (entity.level() !== RiccioFishingUtils.mc.level) return null
        return hotspot
    }

    fun addExternalHotspot(pos: Vec3, type: HotspotType, rawBuff: String = type.displayName) : Boolean {
        val buffName = if (rawBuff.isNotBlank() && rawBuff != "Unknown") rawBuff else type.displayName
        val existing = getHotspotAt(pos)
        if (existing != null) {
            if (existing.type == HotspotType.UNKNOWN && type != HotspotType.UNKNOWN) {
                existing.buff = buffName
                HotSpotChangedEventManager.runTasks(hotspots.values.toList())
                return true
            } else {
                return false
            }
        }

        val blockPos = BlockPos.containing(pos.x, pos.y, pos.z)
        val uuid = UUID.nameUUIDFromBytes("virtual_${blockPos}".toByteArray())
        if (hotspots.containsKey(uuid)) return false

        val hotspot = Hotspot(uuid, pos, buffName, 0f, LiquidTypes.WATER).apply {
            isNotified = true
            isExternal = true
        }

        hotspots[uuid] = hotspot
        virtualUuids.add(uuid)
        HotSpotDetectedEventManager.runTasks(hotspot)
        return true
    }

    private fun onEntityChanged(entity: Entity) {
        if (entity !is ArmorStand || entity.isRemoved) return
        val world = entity.level() as? ClientLevel ?: return
        if (world !== RiccioFishingUtils.mc.level) return

        val name = entity.customName?.toUnformattedString()
        if (name?.contains("HOTSPOT") == true) {
            trackHotspot(entity, world)
            return
        }

        markHotspotVirtual(entity)
        if (name == null || HotspotType.fromBuff(name) == HotspotType.UNKNOWN) return

        val label = world.getEntity(entity.id - 1) as? ArmorStand ?: return
        if (label.isHotspotLabel()) trackHotspot(label, world)
    }

    private fun ArmorStand.isHotspotLabel(): Boolean =
        !isRemoved && customName?.toUnformattedString()?.contains("HOTSPOT") == true

    private fun markHotspotVirtual(label: ArmorStand) {
        activeLabels.remove(label.id)
        val hotspot = hotspots[label.uuid] ?: return
        if (hotspot.entityId != label.id || !virtualUuids.add(label.uuid)) return
        if (hotspot.type != HotspotType.UNKNOWN) {
            HotspotCache.updateBuff(hotspot.blockPos, hotspot.liquid, hotspot.buff, hotspot.island)
        }
    }

    private fun expireVirtualHotspots(playerPos: Vec3?) {
        val now = System.currentTimeMillis()
        val disposed = mutableListOf<Hotspot>()
        val iterator = virtualUuids.iterator()
        while (iterator.hasNext()) {
            val uuid = iterator.next()
            val hotspot = hotspots[uuid]
            if (hotspot != null && !hasVirtualHotspotExpired(hotspot, playerPos, now)) continue

            iterator.remove()
            hotspots.remove(uuid)
            if (hotspot?.isNotified == true) disposed.add(hotspot)
        }
        disposed.forEach(HotSpotDisposedEventManager.runTasks)
    }

    private fun hasVirtualHotspotExpired(hotspot: Hotspot, playerPos: Vec3?, now: Long): Boolean {
        val inactiveFor = now - hotspot.lastUpdate
        val distance = playerPos?.distanceTo(hotspot.center) ?: 0.0
        if (distance < HotSpotConstants.RANGE_DISPOSE_DISTANCE) {
            val rangeEntryTime = hotspot.rangeEntryTime ?: now.also { hotspot.rangeEntryTime = it }
            if (now - rangeEntryTime > HotSpotConstants.RANGE_ENTRY_TIMEOUT_MS &&
                inactiveFor > HotSpotConstants.RANGE_ENTRY_TIMEOUT_MS
            ) return true
        } else {
            hotspot.rangeEntryTime = null
        }

        val timeout = if (hotspot.isExternal) HotSpotConstants.EXTERNAL_TIMEOUT_MS else HotSpotConstants.INACTIVITY_TIMEOUT_MS
        return inactiveFor > timeout
    }

    private fun trackHotspot(label: ArmorStand, world: ClientLevel) {
        val buff = (world.getEntity(label.id + 1) as? ArmorStand)?.customName?.toUnformattedString()
            ?.takeIf { HotspotType.fromBuff(it) != HotspotType.UNKNOWN }
        val uuid = label.uuid
        val existing = hotspots[uuid]
        if (existing != null) {
            activeLabels.put(label.id, existing)
            virtualUuids.remove(uuid)
            existing.rangeEntryTime = null
            if (buff != null) {
                HotspotCache.updateBuff(existing.blockPos, existing.liquid, buff, existing.island)
                if (existing.buff != buff) {
                    existing.buff = buff
                    HotSpotChangedEventManager.runTasks(hotspots.values.toList())
                }
            }
            if (!existing.isNotified) {
                existing.isNotified = true
                HotSpotDetectedEventManager.runTasks(existing)
            }
            return
        }

        val pos = label.position()
        val blockPos = BlockPos.containing(pos.x, pos.y, pos.z)
        val virtualUuid = UUID.nameUUIDFromBytes("virtual_${blockPos}".toByteArray())
        val virtualHotspot = hotspots.remove(virtualUuid)
        virtualUuids.remove(virtualUuid)

        val liquid = getLiquidType(pos, world)
        val hotspot = Hotspot(uuid, pos, buff.orEmpty(), liquid = liquid, entityId = label.id).apply {
            surfaceY = findSurfaceY(blockPos, pos.y, world, liquid)
            isNotified = true
        }
        hotspots[uuid] = hotspot
        activeLabels.put(label.id, hotspot)
        if (buff != null) {
            HotspotCache.updateBuff(blockPos, liquid, buff, hotspot.island)
        }
        if (virtualHotspot?.isNotified == true) {
            HotSpotDisposedEventManager.runTasks(virtualHotspot)
        }
        HotSpotDetectedEventManager.runTasks(hotspot)
    }

    private fun getHotspotParticle(packet: ClientboundLevelParticlesPacket): HotspotParticle? {
        val particleOptions = packet.particle
        val particleType = particleOptions.type
        val isDust = particleType == ParticleTypes.DUST
        val isSmoke = particleType == ParticleTypes.SMOKE

        if (!isDust && !isSmoke) return null

        if (isDust && particleOptions is DustParticleOptions) {
            val color = particleOptions.color
            val red = (color.x * 255).toInt()
            val green = (color.y * 255).toInt()
            val blue = (color.z * 255).toInt()

            if (red != HotSpotConstants.PARTICLE_RED ||
                green != HotSpotConstants.PARTICLE_GREEN ||
                blue != HotSpotConstants.PARTICLE_BLUE
            ) {
                return null
            }
        }

        return HotspotParticle(Vec3(packet.x, packet.y, packet.z), isSmoke)
    }

    private fun findClosestHotspot(particle: HotspotParticle): Hotspot? {
        val expectedLiquid = if (particle.isSmoke) LiquidTypes.LAVA else LiquidTypes.WATER
        val pos = particle.pos
        var best: Hotspot? = null
        var bestDistSq = Double.MAX_VALUE
        for (hotspot in hotspots.values) {
            if (hotspot.liquid != expectedLiquid) continue
            val distSq = hotspot.center.distanceToSqr(pos)
            if (distSq < bestDistSq) {
                bestDistSq = distSq
                best = hotspot
            }
        }
        return best
    }

    private fun isParticleNearHotspot(pos: Vec3, hotspot: Hotspot): Boolean {
        if (abs(pos.y - hotspot.center.y) > HotSpotConstants.PARTICLE_MAX_VERTICAL_DISTANCE) return false
        val dx = pos.x - hotspot.center.x
        val dz = pos.z - hotspot.center.z
        val maxHoriz = HotSpotConstants.PARTICLE_MAX_HORIZONTAL_DISTANCE
        return dx * dx + dz * dz < maxHoriz * maxHoriz
    }

    fun getSurfaceY(hotspot: Hotspot, world: ClientLevel): Double {
        hotspot.surfaceY?.let { return it }
        if (!world.isLoaded(hotspot.blockPos)) return hotspot.center.y
        return findSurfaceY(hotspot.blockPos, hotspot.center.y, world, hotspot.liquid).also {
            hotspot.surfaceY = it
        }
    }

    private fun findSurfaceY(centerPos: BlockPos, fallbackY: Double, world: ClientLevel, liquid: LiquidTypes): Double {
        val fluidKey = liquid.fluidKey
        val mutable = BlockPos.MutableBlockPos()
        val x = centerPos.x
        val z = centerPos.z

        for (dy in 5 downTo -10) {
            val y = centerPos.y + dy
            mutable.set(x, y, z)
            val fluidState = world.getFluidState(mutable)
            if (fluidState.`is`(fluidKey)) {
                mutable.set(x, y + 1, z)
                if (!world.getFluidState(mutable).`is`(fluidKey)) {
                    mutable.set(x, y, z)
                    return y + fluidState.getHeight(world, mutable).toDouble()
                }
            }
        }
        return fallbackY
    }

    private fun getLiquidType(pos: Vec3, world: ClientLevel): LiquidTypes {
        val horizontal = HotSpotConstants.LIQUID_SEARCH_HORIZONTAL
        for (dx in -horizontal..horizontal) {
            for (dz in -horizontal..horizontal) {
                for (dy in HotSpotConstants.LIQUID_SEARCH_VERTICAL_MIN..HotSpotConstants.LIQUID_SEARCH_VERTICAL_MAX) {
                    val blockPos = BlockPos.containing(pos.x + dx, pos.y + dy, pos.z + dz)
                    if (world.getFluidState(blockPos).`is`(LiquidTypes.LAVA.fluidKey)) return LiquidTypes.LAVA
                }
            }
        }
        return LiquidTypes.WATER
    }

    private fun Vec3.horizontalDistance(pos: Vec3): Double {
        val dx = this.x - pos.x
        val dz = this.z - pos.z
        return sqrt(dx * dx + dz * dz)
    }

    fun reloadHotspotsForIsland() {
        val world = RiccioFishingUtils.mc.level
        val loadedLabels = if (world == null) emptyList() else hotspots.values.mapNotNull { hotspot ->
            val entityId = hotspot.entityId ?: return@mapNotNull null
            val label = world.getEntity(entityId) as? ArmorStand ?: return@mapNotNull null
            label.takeIf { it.uuid == hotspot.uuid && it.isHotspotLabel() }
        }
        clearHotspots()
        if (world != null) loadedLabels.forEach { trackHotspot(it, world) }
    }

    private fun clearHotspots() {
        activeLabels.clear()
        virtualUuids.clear()
        if (hotspots.isEmpty()) return
        hotspots.clear()
        HotSpotChangedEventManager.runTasks(emptyList())
    }

    private fun handleHotspotMessage(sender: String, stat: String, x: Double, y: Double, z: Double) {
        if (sender.isUser()) return

        val ignoredEntry = OtherManager.getField("ignored_users") { StringSetEntry() } as StringSetEntry
        if (ignoredEntry.contains(sender)) return

        val pos = Vec3(x, y, z)
        val type = HotspotType.fromBuff(stat)

        val result = addExternalHotspot(pos, type, stat)

        if(FishingSession.isHotspotFishing && HotSpotSettings.hotspotPointer && result) {
            val displayStat = if (stat.isNotBlank() && stat != "Unknown") stat else type.displayName
            Chat.sendMessage(
                TextUtils.rfuLiteral("${TextColor.YELLOW}Received a ")
                    .append(
                        Component.literal("${TextEffects.BOLD}$displayStat")
                            .withStyle(Style.EMPTY.withColor(type.color.rgb))
                    ).append(
                        " ${TextColor.YELLOW}hotspot's coordinates from ${TextColor.GOLD}$sender"
                    ).setStyle(
                        Style.EMPTY
                            .withHoverEvent(HoverEvent.ShowText(Component.literal("${TextColor.YELLOW}Click to ignore this user in the future!\n${TextColor.GRAY}(Will also block them from party finder and party commands)")))
                            .withClickEvent(ClickEvent.RunCommand("/rfuignore add $sender"))
                    )
            )
        }
    }
}
