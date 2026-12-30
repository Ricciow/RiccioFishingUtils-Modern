package cloud.glitchdev.rfu.data.mob

import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.managers.connection.registerDisconnectEvent
import cloud.glitchdev.rfu.events.managers.connection.registerJoinEvent
import cloud.glitchdev.rfu.events.managers.connection.registerLocationEvent
import cloud.glitchdev.rfu.events.managers.entity.registerEntityAddedEvent
import cloud.glitchdev.rfu.events.managers.entity.registerEntityDataEvent
import cloud.glitchdev.rfu.events.managers.entity.registerEntityRemovedEvent
import cloud.glitchdev.rfu.events.managers.entity.registerEntityStatusEvent
import cloud.glitchdev.rfu.events.managers.lifecycle.registerTickEvent
import cloud.glitchdev.rfu.events.managers.entity.MobDeathEventManager
import cloud.glitchdev.rfu.events.managers.entity.MobDetectEventManager
import cloud.glitchdev.rfu.events.managers.entity.MobDisposeEventManager
import cloud.glitchdev.rfu.events.managers.entity.MobUpdateEventManager
import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.constants.fishing.SeaCreatures
import cloud.glitchdev.rfu.data.fishing.BobberInfo
import cloud.glitchdev.rfu.events.AutoRegister
import cloud.glitchdev.rfu.events.RegisteredEvent
import cloud.glitchdev.rfu.utils.dsl.toUnformattedString
import kotlin.time.Clock
import kotlin.time.Duration.Companion.minutes
import kotlin.time.Instant
import net.minecraft.client.multiplayer.ClientLevel
import net.minecraft.world.entity.Entity
import net.minecraft.world.entity.EntityEvent
import net.minecraft.world.entity.EquipmentSlot
import net.minecraft.world.entity.LivingEntity
import net.minecraft.world.entity.decoration.ArmorStand
import net.minecraft.world.entity.player.Player

@AutoRegister
object MobManager : RegisteredEvent {
    private const val CACHE_TTL = 5L //Minutes
    private const val CACHE_SIZE = 500
    private const val MIN_DISTANCE_SQR = 40.0 * 40.0

    private data class PersistedMobState(
        val createdAt: Instant,
        val originBobber: BobberInfo?,
        val disposedAt: Instant,
    )

    private val sbEntities = HashMap<Int, SkyblockEntity>()
    private val uniqueSbEntities = HashSet<SkyblockEntity>()
    private val pendingNametags = HashSet<Int>()
    private val mobCache = LinkedHashMap<Int, PersistedMobState>()

    override fun register(scope: EventScope) {
        scope.registerEntityAddedEvent { entity ->
            val world = entity.level() as? ClientLevel ?: return@registerEntityAddedEvent
            if (entity is ArmorStand && checkSbEntity(entity, world)) {
                MobDetectEventManager.runTasks(uniqueSbEntities.toSet())
                return@registerEntityAddedEvent
            }

            if (entity is LivingEntity) {
                checkPendingNametags(world)
            }
        }

        scope.registerEntityDataEvent { entity ->
            val world = entity.level() as? ClientLevel ?: return@registerEntityDataEvent
            val trackedEntity = sbEntities[entity.id]
            if (trackedEntity != null) {
                if (entity.id == trackedEntity.nameTagEntity.id && trackedEntity.updateEntityData()) {
                    MobUpdateEventManager.runTasks(trackedEntity)
                }
            } else {
                if (entity is ArmorStand && checkSbEntity(entity, world)) {
                    MobDetectEventManager.runTasks(uniqueSbEntities.toSet())
                } else if (entity is LivingEntity) {
                    checkPendingNametags(world)
                }
            }
        }

        scope.registerEntityRemovedEvent { entityId ->
            pendingNametags.remove(entityId)
            val sbEntity = sbEntities[entityId] ?: return@registerEntityRemovedEvent
            if (entityId == sbEntity.nameTagEntity.id) {
                sbEntities.remove(entityId)
                val player = mc.player
                if (player != null && player.distanceToSqr(sbEntity.position()) <= 400.0) {
                    removeEntity(sbEntity)
                    MobDisposeEventManager.runTasks(setOf(sbEntity))
                }
            } else if (sbEntity.modelEntities.any { it.id == entityId }) {
                sbEntities.remove(entityId)
                sbEntity.modelEntities.removeIf { it.id == entityId }
                sbEntity.parts.removeIf { it.id == entityId }

                val aliveModel = sbEntity.modelEntities.firstOrNull { it.isAlive && !it.isRemoved }
                if (aliveModel != null) {
                    sbEntity.modelEntity = aliveModel
                    sbEntity.updateParts()
                    MobUpdateEventManager.runTasks(sbEntity)
                } else {
                    removeEntity(sbEntity)
                    MobDisposeEventManager.runTasks(setOf(sbEntity))
                }
            } else {
                sbEntities.remove(entityId)
                sbEntity.parts.removeIf { it.id == entityId }
            }
        }

        scope.registerEntityStatusEvent { entity, status ->
            if (status == EntityEvent.DEATH) {
                val sbEntity = sbEntities[entity.id] ?: return@registerEntityStatusEvent
                if (!sbEntity.isDying && sbEntity.modelEntities.any { it.id == entity.id }) {
                    sbEntity.isDying = true
                    sbEntity.modelIds.forEach { mobCache.remove(it) }
                    MobDeathEventManager.runTasks(setOf(sbEntity))
                }
            }
        }

        scope.registerTickEvent(interval = 5) {
            val world = mc.level ?: return@registerTickEvent

            checkPendingNametags(world)
            prunePersistedStates()

            var toDispose: MutableSet<SkyblockEntity>? = null
            if (uniqueSbEntities.isNotEmpty()) {
                for (sbEntity in uniqueSbEntities.toList()) {
                    if (revalidateMob(sbEntity, world)) {
                        (toDispose ?: mutableSetOf<SkyblockEntity>().also { toDispose = it }).add(sbEntity)
                    }
                }
            }
            if (toDispose != null) {
                toDispose.forEach { removeEntity(it) }
                MobDisposeEventManager.runTasks(toDispose)
            }
        }

        scope.registerLocationEvent {
            clearAll()
        }

        scope.registerJoinEvent {
            clearAll()
        }

        scope.registerDisconnectEvent {
            clearAll()
        }
    }

    fun getEntities(includeDying: Boolean = false): Set<SkyblockEntity> {
        return if (includeDying) uniqueSbEntities.toSet()
        else uniqueSbEntities.filter { !it.isRemoved() }.toSet()
    }

    fun getSkyblockEntity(id: Int): SkyblockEntity? {
        return sbEntities[id]
    }

    private fun isValidModel(candidate: Entity, sbName: String, nametagId: Int): Boolean {
        if (candidate.id == nametagId) return false
        if (!candidate.isAlive || candidate.isRemoved) return false
        if (candidate is LivingEntity && candidate.isDeadOrDying) return false

        if (candidate is Player) {
            val candidateName = candidate.name.toUnformattedString().trim()
            val matchesAlias = SeaCreatures.get(sbName)?.modelAliases?.any { it == candidateName } == true
            val matchesSbName = candidateName.equals(sbName.trim(), ignoreCase = true) ||
                sbName.contains(candidateName, ignoreCase = true) || matchesAlias
            val matchesTaurusFollower = sbName == "Jawbus Follower" && candidateName.equals("Taurus", ignoreCase = true)
            if (!matchesSbName && !matchesTaurusFollower) return false
        } else if (candidate is ArmorStand) {
            if (candidate.hasCustomName() || candidate.isCustomNameVisible) return false
            if (candidate.getItemBySlot(EquipmentSlot.HEAD).isEmpty) return false
        } else if (candidate !is LivingEntity) {
            return false
        }

        val existingLink = sbEntities[candidate.id]
        if (existingLink != null) {
            if (existingLink.isDying) return false
            if (!existingLink.outdatedNametag() && existingLink.nameTagEntity.id != nametagId) {
                return false
            }
        }

        return true
    }

    fun isSerpentineMob(sbName: String): Boolean {
        return sbName == "Jawbus Follower" ||
            sbName.contains("Fire Eel", ignoreCase = true) ||
            sbName.contains("Titanoboa", ignoreCase = true) ||
            sbName.contains("Wiki Tiki", ignoreCase = true) ||
            sbName.contains("Fiery Scuttler", ignoreCase = true)
    }

    private fun checkPendingNametags(world: ClientLevel) {
        if (pendingNametags.isEmpty()) return
        val snapshot = pendingNametags.toList()
        var detectedAny = false
        for (tagId in snapshot) {
            val tagEntity = world.getEntity(tagId) as? ArmorStand
            if (tagEntity == null || tagEntity.isRemoved) {
                pendingNametags.remove(tagId)
                continue
            }
            if (checkSbEntity(tagEntity, world)) {
                pendingNametags.remove(tagId)
                detectedAny = true
            }
        }
        if (detectedAny) {
            MobDetectEventManager.runTasks(uniqueSbEntities.toSet())
        }
    }

    private fun isSerpentinePart(candidate: Entity, sbName: String, nametagId: Int): Boolean {
        if (candidate.id == nametagId) return false
        if (!candidate.isAlive || candidate.isRemoved) return false

        if (candidate is ArmorStand) {
            return !candidate.hasCustomName() &&
                !candidate.isCustomNameVisible &&
                !candidate.getItemBySlot(EquipmentSlot.HEAD).isEmpty
        }

        if (candidate is LivingEntity) {
            return isValidModel(candidate, sbName, nametagId)
        }

        return false
    }

    private fun findSequentialModels(nametag: ArmorStand, sbName: String, world: ClientLevel): List<LivingEntity> {
        val models = mutableListOf<LivingEntity>()
        val isSerpentine = isSerpentineMob(sbName)

        if (isSerpentine) {
            var currentId = nametag.id - 1
            val maxScan = 32
            var scanned = 0

            while (scanned < maxScan) {
                val candidate = world.getEntity(currentId) ?: break
                if (candidate is ArmorStand && (candidate.hasCustomName() || candidate.isCustomNameVisible)) {
                    break
                }
                if (isSerpentinePart(candidate, sbName, nametag.id)) {
                    if (candidate is LivingEntity) {
                        models.add(candidate)
                    }
                    currentId--
                    scanned++
                } else {
                    break
                }
            }
        } else {
            var currentId = nametag.id - 1
            val maxScan = 3
            var scanned = 0

            while (currentId >= nametag.id - maxScan && scanned < maxScan) {
                val candidate = world.getEntity(currentId)
                if (candidate != null) {
                    if (candidate is ArmorStand && (candidate.hasCustomName() || candidate.isCustomNameVisible)) {
                        break
                    }
                    if (candidate is LivingEntity && isValidModel(candidate, sbName, nametag.id)) {
                        models.add(candidate)

                        var currentVehicle = candidate.vehicle
                        while (currentVehicle is LivingEntity && isValidModel(currentVehicle, sbName, nametag.id)) {
                            if (!models.contains(currentVehicle)) {
                                models.add(currentVehicle)
                            }
                            currentVehicle = currentVehicle.vehicle
                        }

                        break
                    }
                }
                currentId--
                scanned++
            }
        }

        return models
    }

    private fun checkSbEntity(entity: ArmorStand, world: ClientLevel): Boolean {
        val trackedEntity = sbEntities[entity.id]
        if (trackedEntity != null && !trackedEntity.outdatedNametag()) return false

        if (!entity.isInvisible) return false

        val parsed = SkyblockEntity.parseNameTag(entity) ?: return false
        if (parsed.hasHealth && parsed.healthStr == "0") return false

        val foundModels = findSequentialModels(entity, parsed.sbName, world)
        if (foundModels.isEmpty()) {
            pendingNametags.add(entity.id)
            return false
        }

        val isSerpentine = isSerpentineMob(parsed.sbName)

        val validModels = foundModels.filter { model ->
            val owner = sbEntities[model.id]
            owner == null || owner.outdatedNametag() || owner.nameTagEntity.id == entity.id
        }

        if (validModels.isEmpty()) {
            pendingNametags.add(entity.id)
            return false
        }
        pendingNametags.remove(entity.id)

        val existingLink = validModels.firstNotNullOfOrNull { sbEntities[it.id] }

        if (existingLink != null) {
            if (existingLink.isDying) return false
            if (existingLink.outdatedNametag()) {
                sbEntities.remove(existingLink.nameTagEntity.id)
                existingLink.updateNametag(entity)
                existingLink.updateEntityData()
                sbEntities[entity.id] = existingLink
                for (part in existingLink.parts) {
                    sbEntities[part.id] = existingLink
                }
                MobUpdateEventManager.runTasks(existingLink)
                return false
            } else if (isSerpentine && existingLink.nameTagEntity.id == entity.id) {
                validModels.forEach { mobCache.remove(it.id) }
                existingLink.addModelEntities(validModels)
                sbEntities[entity.id] = existingLink
                for (part in existingLink.parts) {
                    sbEntities[part.id] = existingLink
                }
                MobUpdateEventManager.runTasks(existingLink)
                return false
            } else {
                return false
            }
        } else {
            val assignedModels = if (isSerpentine) validModels else listOf(validModels.first())
            val persistedState = assignedModels.firstNotNullOfOrNull { mobCache.remove(it.id) }
            assignedModels.forEach { mobCache.remove(it.id) }
            val sbEntity = SkyblockEntity(
                nameTagEntity = entity,
                initialModels = assignedModels,
                initialCreatedAt = persistedState?.createdAt,
                initialOriginBobber = persistedState?.originBobber,
                wasRedetected = persistedState != null,
            )
            sbEntities[entity.id] = sbEntity

            for (part in sbEntity.parts) {
                sbEntities[part.id] = sbEntity
            }

            uniqueSbEntities.add(sbEntity)
            return true
        }
    }

    private fun revalidateMob(
        sbEntity: SkyblockEntity,
        world: ClientLevel
    ): Boolean {
        sbEntity.modelEntities.removeIf { !it.isAlive || it.isRemoved }

        var deadParts: MutableList<Int>? = null
        sbEntity.parts.removeIf { part ->
            val dead = !part.isAlive || part.isRemoved
            if (dead) {
                (deadParts ?: mutableListOf<Int>().also { deadParts = it }).add(part.id)
            }
            dead
        }
        deadParts?.forEach { sbEntities.remove(it) }

        if (sbEntity.modelEntities.isEmpty()) {
            return true
        }

        if (!sbEntity.modelEntity.isAlive || sbEntity.modelEntity.isRemoved) {
            sbEntity.modelEntity = sbEntity.modelEntities.first()
        }

        if (sbEntity.isDying) {
            return false
        }

        val tagDead = sbEntity.outdatedNametag()
        val player = mc.player
        val isWithin20Blocks = player != null && player.distanceToSqr(sbEntity.position()) <= 400.0

        if (tagDead && isWithin20Blocks) {
            val currentTag = world.getEntity(sbEntity.nameTagEntity.id) as? ArmorStand
            if (currentTag != null && !currentTag.isRemoved && SkyblockEntity.isNameTagEntity(currentTag)) {
                sbEntities.remove(sbEntity.nameTagEntity.id)
                sbEntity.updateNametag(currentTag)
                sbEntity.updateEntityData()
                sbEntities[currentTag.id] = sbEntity
                MobUpdateEventManager.runTasks(sbEntity)
            }
        }

        if (!sbEntity.outdatedNametag()) {
            val oldHealth = sbEntity.healthStr
            if (sbEntity.updateEntityData() && sbEntity.healthStr != oldHealth) {
                MobUpdateEventManager.runTasks(sbEntity)
            }
        }
        return false
    }

    fun removeEntity(sbEntity: SkyblockEntity) {
        val player = mc.player
        val unloadedAtDistance = !sbEntity.isDying &&
            player != null &&
            player.distanceToSqr(sbEntity.position()) > MIN_DISTANCE_SQR

        if (unloadedAtDistance) {
            persistEntityState(sbEntity)
        } else {
            sbEntity.modelIds.forEach { mobCache.remove(it) }
        }
        sbEntity.dispose()
        uniqueSbEntities.remove(sbEntity)
        sbEntities.remove(sbEntity.nameTagEntity.id)
        for (model in sbEntity.modelEntities) {
            sbEntities.remove(model.id)
        }
        for (part in sbEntity.parts) {
            sbEntities.remove(part.id)
        }
    }

    private fun persistEntityState(sbEntity: SkyblockEntity) {
        val state = PersistedMobState(
            createdAt = sbEntity.createdAt,
            originBobber = sbEntity.originBobber,
            disposedAt = Clock.System.now(),
        )
        for (id in sbEntity.modelIds) {
            mobCache.remove(id)
            mobCache[id] = state
        }
        while (mobCache.size > CACHE_SIZE) {
            val oldestKey = mobCache.keys.firstOrNull() ?: break
            mobCache.remove(oldestKey)
        }
    }

    private fun prunePersistedStates() {
        if (mobCache.isEmpty()) return
        val now = Clock.System.now()
        val ttl = CACHE_TTL.minutes
        mobCache.entries.removeIf { now - it.value.disposedAt > ttl }
    }

    fun clearAll() {
        pendingNametags.clear()
        mobCache.clear()
        val oldEntities = uniqueSbEntities.toSet()
        sbEntities.clear()
        uniqueSbEntities.forEach {
            it.dispose()
        }
        uniqueSbEntities.clear()
        if (oldEntities.isNotEmpty()) {
            MobDisposeEventManager.runTasks(oldEntities)
        }
        MobDetectEventManager.runTasks(emptySet())
    }
}
