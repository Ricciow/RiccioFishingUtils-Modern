package cloud.glitchdev.rfu.config.seacreatures

import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.AutoRegister
import cloud.glitchdev.rfu.events.InstantRegister
import cloud.glitchdev.rfu.events.InstantRegisteredEvent
import cloud.glitchdev.rfu.events.RegisteredEvent
import cloud.glitchdev.rfu.utils.JsonFile
import cloud.glitchdev.rfu.constants.fishing.Bait
import cloud.glitchdev.rfu.constants.fishing.LiquidTypes
import cloud.glitchdev.rfu.constants.fishing.SeaCreatureCategory
import cloud.glitchdev.rfu.constants.fishing.SeaCreatures
import cloud.glitchdev.rfu.data.fishing.Hotspot
import cloud.glitchdev.rfu.utils.World
import net.minecraft.world.phys.Vec3
import cloud.glitchdev.rfu.RiccioFishingUtils
import cloud.glitchdev.rfu.RiccioFishingUtils.mc
import cloud.glitchdev.rfu.utils.RFULogger
import cloud.glitchdev.rfu.utils.network.CachePolicy
import cloud.glitchdev.rfu.utils.network.Network
import cloud.glitchdev.rfu.config.categories.BackendSettings
import cloud.glitchdev.rfu.config.migration.SeaCreatureSettingsMigration
import com.google.gson.Gson
import java.lang.reflect.Field
import java.nio.file.Files

@InstantRegister
@AutoRegister
object SeaCreatureSettingsManager : InstantRegisteredEvent, RegisteredEvent {
    private val scConfigUrl get() = "${RiccioFishingUtils.API_URL}/config/sc-config"
    private val configFilePath get() = RiccioFishingUtils.CONFIG_DIR.resolve("rfu/repo/sc-config.json")
    private val configExistedBeforeInit = Files.isRegularFile(configFilePath)

    val seaCreatureConfigFile = JsonFile(
        directory = "repo",
        filename = "sc-config.json",
        type = SeaCreatureSettings::class.java,
        defaultFactory = { loadDefaults() }
    )

    init {
        if (!configExistedBeforeInit) {
            Network.clearCache(scConfigUrl)
        }
        // JsonFile recovers backups before migration so recovered settings are upgraded too.
        if (SeaCreatureSettingsMigration.runMigrations(configFilePath)) {
            seaCreatureConfigFile.load(triggerOnReload = false)
        }
    }

    private var defaultConfig: SeaCreatureSettings = loadDefaults()
    private val scConfig get() = seaCreatureConfigFile.data

    private fun loadDefaults(): SeaCreatureSettings {
        val classLoader = Thread.currentThread().contextClassLoader ?: SeaCreatureSettingsManager::class.java.classLoader
        val stream = classLoader?.getResourceAsStream("assets/rfu/defaults/sc-config.json")
            ?: return SeaCreatureSettings.empty()

        return try {
            stream.bufferedReader().use { Gson().fromJson(it, SeaCreatureSettings::class.java) }
        } catch (e: Exception) {
            RFULogger.error("Failed to load Sea Creature defaults", e)
            SeaCreatureSettings.empty()
        }
    }

    fun reloadFromResources(): Int {
        Network.clearCache(scConfigUrl)
        val newDefaults = loadDefaults()
        defaultConfig = newDefaults

        try {
            val field: Field = JsonFile::class.java.getDeclaredField("data")
            field.isAccessible = true
            field.set(seaCreatureConfigFile, newDefaults)
            seaCreatureConfigFile.save()
        } catch (e: Exception) {
            RFULogger.error("Failed to update seaCreatureConfigFile with resource defaults", e)
        }

        SeaCreatures.clear()

        var count = 0
        newDefaults.creatures.keys.forEach { scName ->
            try {
                registerCreature(scName)
                count++
            } catch (e: Exception) {
                RFULogger.error("Failed to register Sea Creature from resources: $scName", e)
            }
        }
        RFULogger.info("Reloaded $count Sea Creatures from resources.")
        return count
    }

    fun getName(scName: String): String = resolve(scName) { it.name } ?: scName
    fun getPlural(scName: String): String = resolve(scName) { it.plural } ?: scName
    fun getArticle(scName: String): String = resolve(scName) { it.article } ?: ""
    fun getStyle(scName: String): String = resolve(scName) { it.style } ?: ""
    internal fun getCategory(id: String): SeaCreatureCategorySetting? =
        scConfig.categories?.get(id) ?: defaultConfig.categories?.get(id)

    fun isSpecial(scName: String): Boolean = resolve(scName) { it.special } ?: false
    fun isLsRangeEnabled(scName: String): Boolean = isSpecial(scName) && (resolve(scName) { it.lsRangeEnabled } ?: false)
    fun isRareSCAlert(scName: String): Boolean = isSpecial(scName) && (resolve(scName) { it.rareSCAlert } ?: false)
    fun isBossbarEnabled(scName: String): Boolean = isSpecial(scName) && (resolve(scName) { it.bossbar } ?: false)
    fun isMergeBossbarHpEnabled(scName: String): Boolean = isBossbarEnabled(scName) && (resolve(scName) { it.mergeBossbarHp } ?: scName.contains("Scuttler", ignoreCase = true))
    fun isInvulnerabilityTimerEnabled(scName: String): Boolean = isSpecial(scName) && (resolve(scName) { it.invulnerabilityTimer } ?: true)
    fun getScDisplayColor(scName: String): String = resolve(scName) { it.scDisplayColor } ?: "§f"

    fun save() {
        seaCreatureConfigFile.save()
    }

    fun updateCreature(scName: String, update: (SeaCreatureSetting) -> SeaCreatureSetting): Boolean {
        val current = scConfig.creatures[scName] ?: defaultConfig.creatures[scName] ?: run {
            RFULogger.error("Attempted to update unknown Sea Creature: $scName")
            return false
        }
        var updated = update(current)
        
        if (updated.special == false) {
            updated = updated.copy(
                lsRangeEnabled = false,
                bossbar = false,
                rareSCAlert = false,
                invulnerabilityTimer = false
            )
        }

        if (updated == current) return false

        RFULogger.info("Updating local Sea Creature setting: $scName")
        val creatures = scConfig.creatures.toMutableMap()
        creatures[scName] = updated

        val newSettings = scConfig.copy(creatures = creatures)

        try {
            val field: Field = JsonFile::class.java.getDeclaredField("data")
            field.isAccessible = true
            field.set(seaCreatureConfigFile, newSettings)
        } catch (e: Exception) {
            RFULogger.error("Failed to update Sea Creature $scName in config file", e)
            return false
        }

        registerCreature(scName)
        return true
    }

    private fun registerCreature(scName: String) {
        try {
            val liquidType = try {
                val raw = resolve(scName) { it.liquidType }
                if (raw != null) LiquidTypes.valueOf(raw) else LiquidTypes.WATER
            } catch (e: Exception) {
                RFULogger.error("Invalid liquid type for $scName: ${resolve(scName) { it.liquidType }}. Skipping registration.")
                return
            }

            val categoryId = resolve(scName) { it.category }
            if (categoryId == null || getCategory(categoryId) == null) {
                RFULogger.error("Invalid or missing category for $scName: $categoryId. Skipping registration.")
                return
            }

            val sc = SeaCreatures(
                scName = scName,
                scDisplayName = resolve(scName) { it.name } ?: scName,
                article = resolve(scName) { it.article } ?: "",
                plural = resolve(scName) { it.plural } ?: scName,
                style = resolve(scName) { it.style } ?: "",
                special = resolve(scName) { it.special } ?: false,
                catchMessage = resolve(scName) { it.catchMessage } ?: "",
                liquidType = liquidType,
                category = SeaCreatureCategory(categoryId),
                condition = buildCondition(scConfig.creatures[scName]?.conditions ?: defaultConfig.creatures[scName]?.conditions),
                lsRangeEnabled = isLsRangeEnabled(scName),
                bossbar = isBossbarEnabled(scName),
                rareSCAlert = isRareSCAlert(scName),
                mergeBossbarHp = isMergeBossbarHpEnabled(scName),
                scDisplayColor = resolve(scName) { it.scDisplayColor } ?: "§f",
                rarePartyMessage = resolve(scName) { it.rarePartyMessage } ?: "",
                invulnerabilityTimer = isInvulnerabilityTimerEnabled(scName),
                modelAliases = resolve(scName) { it.modelAliases } ?: emptyList()
            )
            SeaCreatures.register(sc)
            RFULogger.dev("Registered Sea Creature: $scName")
        } catch (e: Exception) {
            RFULogger.error("Critical error registering Sea Creature $scName", e)
        }
    }

    private fun <T> resolve(
        scName: String,
        extractor: (SeaCreatureSetting) -> T?
    ): T? {
        val configured = scConfig.creatures[scName]?.let { extractor(it) }
        if (configured != null) return configured
        return defaultConfig.creatures[scName]?.let { extractor(it) }
    }

    fun updateFromBackend() {
        val url = scConfigUrl
        if (!Files.isRegularFile(configFilePath)) {
            Network.clearCache(url)
        }

        Network.getRequest(url, cache = CachePolicy.Persistent(storeBody = false)) { response ->
            if (response.isNotModified()) {
                RFULogger.dev("Backend SC config is up to date (304 Not Modified)")
                return@getRequest
            }
            if (!response.isSuccessful()) return@getRequest

            val backendConfig = try {
                Gson().fromJson(response.body, SeaCreatureSettings::class.java)
            } catch (e: Exception) {
                RFULogger.error("Failed to parse backend Sea Creature settings", e)
                Network.clearCache(url)
                null
            } ?: return@getRequest

            mc.execute {
                if (!applyBackendConfig(backendConfig)) {
                    Network.clearCache(url)
                }
            }
        }
    }

    private fun applyBackendConfig(backendConfig: SeaCreatureSettings): Boolean {
        val currentConfig = scConfig
        val mergedCreatures = currentConfig.creatures.toMutableMap()
        val backendCategories = backendConfig.categories ?: currentConfig.categories
        var updatedCount = 0
        var addedCount = 0

        val backendCreatures: Map<String, SeaCreatureSetting>? = backendConfig.creatures
        if (backendCreatures == null) {
            RFULogger.error("Backend Sea Creature settings are missing the creatures map")
            return false
        }

        backendCreatures.forEach { (scName, backendSc) ->
            try {
                val currentSc = mergedCreatures[scName]
                if (currentSc == null) {
                    mergedCreatures[scName] = backendSc
                    addedCount++
                    RFULogger.dev("New Sea Creature from backend: $scName")
                } else {
                    val updatedSc = currentSc.copy(
                        name = currentSc.name ?: backendSc.name,
                        plural = currentSc.plural ?: backendSc.plural,
                        article = currentSc.article ?: backendSc.article,
                        style = currentSc.style ?: backendSc.style,
                        scDisplayColor = currentSc.scDisplayColor ?: backendSc.scDisplayColor,
                        rarePartyMessage = currentSc.rarePartyMessage ?: backendSc.rarePartyMessage,
                        catchMessage = backendSc.catchMessage,
                        liquidType = backendSc.liquidType,
                        category = backendSc.category,
                        conditions = backendSc.conditions,
                        mergeBossbarHp = currentSc.mergeBossbarHp ?: backendSc.mergeBossbarHp,
                        invulnerabilityTimer = currentSc.invulnerabilityTimer ?: backendSc.invulnerabilityTimer,
                        modelAliases = backendSc.modelAliases ?: currentSc.modelAliases
                    )
                    if (updatedSc != currentSc) {
                        mergedCreatures[scName] = updatedSc
                        updatedCount++
                        RFULogger.dev("Updated Sea Creature from backend: $scName")
                    }
                }
            } catch (e: Exception) {
                RFULogger.error("Failed to process backend Sea Creature: $scName", e)
            }
        }

        val deleted = mergedCreatures.keys - backendCreatures.keys
        deleted.forEach { scName ->
            mergedCreatures.remove(scName)
            RFULogger.dev("Removed Sea Creature not in backend: $scName")
        }

        val categoriesChanged = backendCategories != currentConfig.categories
        if (addedCount == 0 && updatedCount == 0 && deleted.isEmpty() && !categoriesChanged) return true

        val newSettings = currentConfig.copy(creatures = mergedCreatures, categories = backendCategories)
        return try {
            val field: Field = JsonFile::class.java.getDeclaredField("data")
            field.isAccessible = true
            field.set(seaCreatureConfigFile, newSettings)
            seaCreatureConfigFile.save()

            SeaCreatures.clear()
            instantRegister()
            RFULogger.info("Backend SC sync complete: $addedCount added, $updatedCount updated, ${deleted.size} deleted, categories changed: $categoriesChanged")
            true
        } catch (e: Exception) {
            RFULogger.error("Failed to apply backend Sea Creature settings", e)
            false
        }
    }

    override fun instantRegister() {
        seaCreatureConfigFile.data.creatures.keys.forEach { scName ->
            try {
                registerCreature(scName)
            } catch (e: Exception) {
                RFULogger.error("Failed to register Sea Creature: $scName", e)
            }
        }
    }

    override fun register(scope: EventScope) {
        if (BackendSettings.loadScConfigFromBackend) {
            updateFromBackend()
        }
    }

    private fun buildCondition(conditions: SeaCreatureConditions?): (Hotspot?, Vec3, Bait?) -> Boolean {
        if (conditions == null) return { _, _, _ -> true }

        return { hotspot, pos, bait ->
            var result = true

            if (conditions.isFestival == true && !World.isFishingFestival()) result = false
            if (conditions.isSpooky == true && !World.isSpookyFestival()) result = false

            conditions.hotspot?.let { hsType ->
                if (hsType == "WATER" && hotspot?.liquid?.isWater() != true) result = false
                if (hsType == "LAVA" && hotspot?.liquid?.isLava() != true) result = false
            }

            conditions.bait?.let { baitName ->
                if (bait?.name != baitName) result = false
            }

            conditions.coords?.let { ranges ->
                val includeRanges = ranges.filter { it.exclude != true }
                val excludeRanges = ranges.filter { it.exclude == true }

                for (range in excludeRanges) {
                    if (pos.x in range.x0..range.x1 &&
                        pos.y in range.y0..range.y1 &&
                        pos.z in range.z0..range.z1
                    ) {
                        result = false
                        break
                    }
                }
                if (!result) return@let

                if (includeRanges.isNotEmpty()) {
                    var inInclude = false
                    for (range in includeRanges) {
                        if (pos.x in range.x0..range.x1 &&
                            pos.y in range.y0..range.y1 &&
                            pos.z in range.z0..range.z1
                        ) {
                            inInclude = true
                            break
                        }
                    }
                    if (!inInclude) result = false
                }
            }

            result
        }
    }
}
