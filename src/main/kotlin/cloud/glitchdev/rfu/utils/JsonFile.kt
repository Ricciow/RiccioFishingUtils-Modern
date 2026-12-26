package cloud.glitchdev.rfu.utils

import cloud.glitchdev.rfu.events.EventScopes
import cloud.glitchdev.rfu.events.managers.connection.registerDisconnectEvent
import cloud.glitchdev.rfu.events.managers.connection.registerJoinEvent
import cloud.glitchdev.rfu.events.managers.lifecycle.registerShutdownEvent
import cloud.glitchdev.rfu.events.managers.lifecycle.registerTickEvent
import cloud.glitchdev.rfu.RiccioFishingUtils.CONFIG_DIR
import cloud.glitchdev.rfu.RiccioFishingUtils.MOD_ID
import com.google.gson.*
import java.io.File
import java.util.concurrent.CopyOnWriteArrayList
import java.util.concurrent.Executors
import java.util.concurrent.Future
import kotlin.time.Instant

/**
 * A generic manager for loading and saving JSON data using Gson.
 * Modified to support atomic writes and GZ backups.
 */
class JsonFile<T : Any>(
    directory: String = "data",
    private val filename: String,
    private val type: Class<T>,
    private val defaultFactory: () -> T,
    private val onSave: () -> Unit = {},
    private val onReload: () -> Unit = {},
    builder : (GsonBuilder) -> Gson = { it.create() },
    private val revertOnAlpha: Boolean = false,
    private val migrateOnLoad: ((JsonObject) -> Unit)? = null,
    ) {
    private val gson: Gson = builder(
        GsonBuilder()
            .setPrettyPrinting()
            .registerTypeAdapter(Instant::class.java, JsonSerializer<Instant> { src, _, _ ->
                JsonPrimitive(src.toString())
            })
            .registerTypeAdapter(Instant::class.java, JsonDeserializer { json, _, _ ->
                Instant.parse(json.asString)
            })
    )

    private val file: File = CONFIG_DIR.resolve(MOD_ID).resolve(directory).resolve(filename).toFile()
    private val backupFileName: String = if (directory.isBlank()) "$filename.gz" else "$directory/$filename.gz"
    private var pendingSave: Future<*>? = null

    var data: T = defaultFactory()
        private set

    init {
        instances.add(this)
        BackupManager.registerSource(file, backupFileName, ::parse)
        load(triggerOnReload = false)

        EventScopes.withStartupScope { scope ->
            scope.registerJoinEvent {
                save()
            }

            scope.registerDisconnectEvent {
                save()
            }

            scope.registerShutdownEvent {
                save()
            }

            scope.registerTickEvent(interval = 30 * 60 * 20L) {
                save()
            }
        }
    }

    fun load(triggerOnReload: Boolean = true) {
        pendingSave?.get()
        val hadFile = file.exists()
        val loadedData = BackupManager.loadOrRestore(file, backupFileName, ::parseForLoad)
        if (loadedData != null) {
            data = loadedData
        } else {
            data = defaultFactory()
            if (!hadFile) save(false)
        }

        if (triggerOnReload) {
            try {
                onReload()
            } catch (e: Exception) {
                RFULogger.error("[$filename] Error during onReload callback", e)
            }
        }
    }

    private fun parse(content: String): T? = gson.fromJson(content, type)

    private fun parseForLoad(content: String): T? {
        val migrate = migrateOnLoad ?: return parse(content)
        val root = gson.fromJson(content, JsonObject::class.java) ?: return null
        migrate(root)
        return gson.fromJson(root, type)
    }

    fun save(triggerOnSave: Boolean = true) {
        try {
            if (revertOnAlpha && World.isOnAlpha) {
                RFULogger.dev("[$filename] Skipping save: currently on alpha server.")
                return
            }
            if (triggerOnSave) onSave()
            val jsonString = gson.toJson(data)
            pendingSave = writer.submit {
                try {
                    BackupManager.savePrimary(file, jsonString)
                    RFULogger.dev("Saved to ${file.absolutePath}")
                } catch (e: Exception) {
                    RFULogger.warn("[$filename] Failed to save json file.", e)
                }
            }
        } catch (e: Exception) {
            RFULogger.warn("[$filename] Failed to save json file.", e)
        }
    }

    companion object {
        private val instances = CopyOnWriteArrayList<JsonFile<*>>()
        private val writer = Executors.newSingleThreadExecutor(Thread.ofPlatform().daemon().name("RFU JSON writer").factory())

        init {
            EventScopes.startup.onClose { writer.close() }
        }

        fun reloadAll() {
            instances.filter { it.revertOnAlpha }.forEach {
                try {
                    it.load()
                } catch (e: Exception) {
                    RFULogger.error("Failed to reload ${it.filename}", e)
                }
            }
        }
    }
}
