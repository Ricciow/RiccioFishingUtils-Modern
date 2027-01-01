package cloud.glitchdev.rfu.utils

import cloud.glitchdev.rfu.RiccioFishingUtils.CONFIG_DIR
import cloud.glitchdev.rfu.RiccioFishingUtils.MOD_ID
import cloud.glitchdev.rfu.config.migration.ConfigMigration
import cloud.glitchdev.rfu.constants.text.TextColor
import cloud.glitchdev.rfu.events.EventScope
import cloud.glitchdev.rfu.events.EventScopes
import cloud.glitchdev.rfu.events.managers.connection.registerJoinEvent
import cloud.glitchdev.rfu.events.managers.lifecycle.registerTickEvent
import com.google.gson.JsonObject
import com.teamresourceful.resourcefulconfig.api.patching.ConfigPatchEvent
import com.teamresourceful.resourcefulconfig.common.jsonc.JsoncObject
import com.teamresourceful.resourcefulconfig.common.loader.Patcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.ensureActive
import java.io.File
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.NoSuchFileException
import java.nio.file.Path
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.Executors
import java.util.concurrent.Future
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import java.util.function.Consumer
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream
import kotlin.time.Duration.Companion.minutes
import kotlin.time.TimeSource

object BackupManager {
    private const val SETTINGS_BACKUP = "settings.jsonc.gz"
    private val initialBackupDelay = 1.minutes
    private val backupInterval = 10.minutes
    private val backupRetryInterval = 1.minutes
    private val backupDir: File = CONFIG_DIR.resolve(MOD_ID).resolve("backups").toFile()
    private val settingsFile: File = backupDir.resolveSibling("settings.jsonc")
    private val sources = linkedMapOf<String, BackupSource>()
    private val backupLock = Any()
    private val fileLocks = ConcurrentHashMap<Path, Any>()
    private val lastKnownContent = ConcurrentHashMap<Path, String>()
    private val pendingNotifications = ConcurrentLinkedQueue<String>()
    private val timestampFormatter = DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss")
    private var backupJob: Job? = null

    internal val ioWriter = Executors.newSingleThreadExecutor(
        Thread.ofPlatform().daemon().name("RFU IO writer").factory()
    )

    private val pendingSettingsContent = AtomicReference<String?>(null)
    private val settingsSaveScheduled = AtomicBoolean(false)
    @Volatile
    private var pendingSettingsFuture: Future<*>? = null

    private class BackupSource(val file: File, val parse: (String) -> Any?) {
        var nextBackup = TimeSource.Monotonic.markNow() + initialBackupDelay
    }

    init {
        registerSource(settingsFile, SETTINGS_BACKUP, ::parseSettings)
        EventScopes.startup.onClose { ioWriter.close() }
        EventScopes.withStartupScope { scope ->
            scope.registerTickEvent(interval = 20L) {
                scheduleBackups(scope)
            }
            scope.registerJoinEvent(delayMillis = 2000) {
                val notifications = flushNotifications()
                notifications.forEach { msg ->
                    Chat.sendMessage(TextUtils.rfuLiteral(msg))
                }
            }
        }
    }

    private fun fileLockFor(file: File): Any =
        fileLocks.computeIfAbsent(file.toPath().toAbsolutePath().normalize()) { Any() }

    private fun normalizedPath(file: File): Path =
        file.toPath().toAbsolutePath().normalize()

    fun saveSettings(content: String) {
        pendingSettingsContent.set(content)
        scheduleSettingsDrain()
    }

    private fun scheduleSettingsDrain() {
        if (!settingsSaveScheduled.compareAndSet(false, true)) return
        val task = Runnable {
            try {
                while (true) {
                    val toWrite = pendingSettingsContent.getAndSet(null) ?: break
                    try {
                        savePrimary(settingsFile, toWrite)
                    } catch (e: Exception) {
                        RFULogger.warn("[${settingsFile.name}] Failed to save config file.", e)
                    }
                }
            } finally {
                settingsSaveScheduled.set(false)
                if (pendingSettingsContent.get() != null) {
                    scheduleSettingsDrain()
                }
            }
        }
        if (ioWriter.isShutdown) {
            task.run()
        } else {
            pendingSettingsFuture = ioWriter.submit(task)
        }
    }

    fun registerSource(file: File, backupName: String, parse: (String) -> Any?) {
        synchronized(sources) {
            sources[backupName] = BackupSource(file, parse)
        }
    }

    fun savePrimary(file: File, content: String) {
        val path = normalizedPath(file)
        synchronized(fileLockFor(file)) {
            val known = lastKnownContent[path]
            if (known == content) return
            if (known == null && readPrimary(file) == content) {
                lastKnownContent[path] = content
                return
            }
            FileUtils.writeAtomically(file, content)
            lastKnownContent[path] = content
        }
    }

    private fun scheduleBackups(scope: EventScope) {
        if (backupJob?.isCompleted == false) return
        val due = synchronized(sources) {
            sources.filterValues { it.nextBackup.hasPassedNow() }
        }
        if (due.isEmpty()) return

        backupJob = Coroutines.launch(scope, Dispatchers.IO) {
            for ((backupName, source) in due) {
                ensureActive()
                val saved = backUpSavedFile(backupName, source)
                synchronized(sources) {
                    val interval = if (saved) backupInterval else backupRetryInterval
                    source.nextBackup = TimeSource.Monotonic.markNow() + interval
                }
            }
        }
    }

    private fun backUpSavedFile(backupName: String, source: BackupSource): Boolean {
        val content = readPrimary(source.file) ?: return false
        if (parseOrNull(source.file, content, source.parse) == null) return false
        return updateBackup(source.file, backupName, content, source.parse)
    }

    /** Preserves the source of an on-disk schema migration before writing the new format. */
    fun backUpBeforeMigration(file: File, backupName: String, original: String, parse: (String) -> Any?) {
        updateBackup(file, backupName, original, parse)
    }

    private fun updateBackup(file: File, backupName: String, content: String, parse: (String) -> Any?): Boolean = synchronized(backupLock) {
        val latest = readGzBackup(backupName)
        if (latest == content) return@synchronized true

        try {
            if (latest != null && parseOrNull(File(backupDir, backupName), latest, parse) != null) {
                writeGzBackup(previousBackupName(backupName), latest)
            }
            writeGzBackup(backupName, content)
            true
        } catch (e: Exception) {
            RFULogger.warn("[${file.name}] Failed to update backups", e)
            false
        }
    }

    private fun previousBackupName(backupName: String): String = "${backupName.removeSuffix(".gz")}.previous.gz"

    private fun readGzBackup(backupName: String): String? {
        val targetFile = File(backupDir, backupName)
        return try {
            Files.newInputStream(targetFile.toPath()).use { input ->
                GZIPInputStream(input).bufferedReader(StandardCharsets.UTF_8).use { reader ->
                    reader.readText()
                }
            }
        } catch (_: NoSuchFileException) {
            null
        } catch (e: Exception) {
            RFULogger.warn("[BackupManager] Failed to read GZ backup ${targetFile.name}: ${e.message}", e)
            null
        }
    }

    private fun writeGzBackup(backupName: String, content: String) {
        FileUtils.replaceFile(File(backupDir, backupName).toPath()) { output ->
            GZIPOutputStream(output).use { gzip ->
                gzip.write(content.toByteArray(StandardCharsets.UTF_8))
                gzip.finish()
                output.fd.sync()
            }
        }
    }

    private fun readPrimary(file: File): String? {
        return try {
            Files.readString(file.toPath(), StandardCharsets.UTF_8)
        } catch (_: NoSuchFileException) {
            null
        } catch (e: Exception) {
            RFULogger.warn("[${file.name}] Failed to read primary file", e)
            null
        }
    }

    private fun <T : Any> parseOrNull(file: File, content: String, parse: (String) -> T?): T? {
        return try {
            requireNotNull(parse(content)) { "Empty or null JSON" }
        } catch (e: Exception) {
            RFULogger.warn("[${file.name}] Failed to load JSON", e)
            null
        }
    }

    fun <T : Any> loadOrRestore(file: File, backupName: String, parse: (String) -> T?): T? {
        val path = normalizedPath(file)
        return synchronized(fileLockFor(file)) {
            val primaryContent = readPrimary(file)
            val primary = primaryContent?.let { parseOrNull(file, it, parse) }
            if (primary != null) {
                lastKnownContent[path] = primaryContent
                return@synchronized primary
            }

            val backupNames = listOf(backupName, previousBackupName(backupName))
            for (name in backupNames) {
                val content = readGzBackup(name) ?: continue
                val data = parseOrNull(File(backupDir, name), content, parse) ?: continue
                try {
                    FileUtils.writeAtomically(file, content)
                    lastKnownContent[path] = content
                    queueNotification("${TextColor.LIGHT_GREEN}Restored ${TextColor.YELLOW}${file.name}${TextColor.LIGHT_GREEN} from backups/$name.")
                    RFULogger.info("[${file.name}] Restored from backups/$name")
                } catch (e: Exception) {
                    RFULogger.warn("[${file.name}] Loaded backups/$name but could not restore the primary file", e)
                    queueNotification("${TextColor.LIGHT_RED}Loaded ${TextColor.YELLOW}${file.name}${TextColor.LIGHT_RED} from backups/$name but could not restore the file on disk.")
                }
                return@synchronized data
            }

            val quarantined = quarantineCorruptFile(file)
            lastKnownContent.remove(path)
            if (quarantined != null) {
                queueNotification("${TextColor.LIGHT_RED}Failed to load ${TextColor.YELLOW}${file.name}${TextColor.LIGHT_RED} and its backups. Corrupted file saved to corrupted/${quarantined.name}.")
            } else if (file.exists() || backupNames.any { File(backupDir, it).exists() }) {
                queueNotification("${TextColor.LIGHT_RED}Failed to load ${TextColor.YELLOW}${file.name}${TextColor.LIGHT_RED} and its backups.")
            }
            null
        }
    }

    /**
     * Moves a corrupted file into config/rfu/corrupted/ under a unique name.
     */
    private fun quarantineCorruptFile(file: File): File? {
        if (!file.isFile) return null
        val corruptedDir = CONFIG_DIR.resolve(MOD_ID).resolve("corrupted").toFile()
        if (!corruptedDir.exists()) {
            corruptedDir.mkdirs()
        }
        val timestamp = LocalDateTime.now().format(timestampFormatter)
        val quarantineFile = File(corruptedDir, "${file.name}.corrupted_$timestamp-${UUID.randomUUID()}")
        return try {
            Files.move(file.toPath(), quarantineFile.toPath())
            RFULogger.warn("[BackupManager] Quarantined corrupted file ${file.name} to corrupted/${quarantineFile.name}")
            quarantineFile
        } catch (e: Exception) {
            RFULogger.error("[BackupManager] Failed to quarantine corrupted file ${file.name}: ${e.message}", e)
            null
        }
    }

    private fun parseSettings(content: String): JsonObject? {
        return JsoncObject.parse(content)?.also { ConfigMigration.migrate(it) }
    }

    fun loadOrRestoreSettings(
        version: Int,
        handler: Consumer<ConfigPatchEvent>,
        loadConfigCallback: Consumer<JsonObject>
    ) {
        pendingSettingsFuture?.get()
        fun load(content: String): JsonObject? {
            val json = parseSettings(content) ?: return null
            loadConfigCallback.accept(Patcher.patch(json, version, handler))
            return json
        }

        if (loadOrRestore(settingsFile, SETTINGS_BACKUP, ::load) != null) return

        val legacyFile = settingsFile.resolveSibling("settings.json")
        val legacyContent = readPrimary(legacyFile) ?: return
        if (parseOrNull(legacyFile, legacyContent, ::load) != null) {
            try {
                saveSettings(legacyContent)
            } catch (e: Exception) {
                RFULogger.warn("[${legacyFile.name}] Loaded legacy settings but could not save them to ${settingsFile.name}", e)
            }
        }
    }

    /**
     * Queue a chat notification message to be displayed when the player joins the game.
     */
    fun queueNotification(message: String) {
        pendingNotifications.add(message)
    }

    /**
     * Flushes all queued pending chat notifications.
     */
    fun flushNotifications(): List<String> {
        val list = mutableListOf<String>()
        while (true) {
            val msg = pendingNotifications.poll() ?: break
            list.add(msg)
        }
        return list
    }
}
