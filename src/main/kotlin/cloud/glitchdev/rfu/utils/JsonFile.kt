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
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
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
    private val pendingJson = AtomicReference<String?>(null)
    private val saveScheduled = AtomicBoolean(false)
    @Volatile
    private var pendingSave: Future<*>? = null

    var data: T = defaultFactory()
        private set

    init {
        instances.add(this)
        val staggerSeconds = (instances.size - 1) * 5L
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

            scope.registerTickEvent(interval = (30 * 60 + staggerSeconds) * 20L) {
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
            pendingJson.set(jsonString)
            scheduleDrain()
        } catch (e: Exception) {
            RFULogger.warn("[$filename] Failed to save json file.", e)
        }
    }

    private fun scheduleDrain() {
        if (!saveScheduled.compareAndSet(false, true)) return
        val task = Runnable {
            try {
                while (true) {
                    val toWrite = pendingJson.getAndSet(null) ?: break
                    try {
                        BackupManager.savePrimary(file, toWrite)
                        RFULogger.dev("Saved to ${file.absolutePath}")
                    } catch (e: Exception) {
                        RFULogger.warn("[$filename] Failed to save json file.", e)
                    }
                }
            } finally {
                saveScheduled.set(false)
                if (pendingJson.get() != null) {
                    scheduleDrain()
                }
            }
        }
        if (BackupManager.ioWriter.isShutdown) {
            task.run()
        } else {
            pendingSave = BackupManager.ioWriter.submit(task)
        }
    }

    companion object {
        private val instances = CopyOnWriteArrayList<JsonFile<*>>()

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
