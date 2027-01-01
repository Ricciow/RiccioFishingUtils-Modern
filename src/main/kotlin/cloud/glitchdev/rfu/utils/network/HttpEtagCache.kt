package cloud.glitchdev.rfu.utils.network

import cloud.glitchdev.rfu.RiccioFishingUtils
import cloud.glitchdev.rfu.utils.BackupManager
import cloud.glitchdev.rfu.utils.FileUtils
import cloud.glitchdev.rfu.utils.RFULogger
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.nio.charset.StandardCharsets
import java.nio.file.Files
import java.nio.file.Path
import java.util.concurrent.atomic.AtomicBoolean
import java.util.concurrent.atomic.AtomicReference
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

internal object HttpEtagCache {
    private const val MAGIC = 0x52465543 // "RFUC"
    private const val FORMAT_VERSION = 1
    private const val MAX_PERSISTENT_ENTRIES = 64
    private const val MAX_MEMORY_ENTRIES = 32
    private const val MAX_STRING_BYTES = 16 * 1024 * 1024

    private val cacheFile: Path
        get() = RiccioFishingUtils.CONFIG_DIR.resolve("${RiccioFishingUtils.MOD_ID}/cache/http-cache.gz")

    data class Entry(
        val url: String,
        val etag: String,
        val body: String? = null,
        val variant: String? = null
    )

    private val persistentLock = Any()
    @Volatile
    private var persistentLoaded = false
    private val persistentEntries = LinkedHashMap<String, Entry>()
    private val pendingFlushSnapshot = AtomicReference<List<Entry>?>(null)
    private val flushScheduled = AtomicBoolean(false)

    private val ephemeralLock = Any()
    private val ephemeralMemory = object : LinkedHashMap<String, Entry>(MAX_MEMORY_ENTRIES + 1, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Entry>?): Boolean {
            return size > MAX_MEMORY_ENTRIES
        }
    }

    fun isPersistentLoaded(): Boolean = persistentLoaded

    fun readPersistent(url: String, variant: String? = null): Entry? = synchronized(persistentLock) {
        ensureLoaded()
        persistentEntries[url]?.takeIf { it.matches(url, variant) }
    }

    fun writePersistent(
        url: String,
        etag: String,
        body: String? = null,
        variant: String? = null
    ) {
        if (etag.isBlank()) return
        val snapshot = synchronized(persistentLock) {
            ensureLoaded()
            val entry = Entry(url = url, etag = etag, body = body, variant = variant)
            if (persistentEntries[url] == entry) return
            persistentEntries[url] = entry
            trimPersistentEntries()
            ArrayList(persistentEntries.values)
        }
        scheduleFlush(snapshot)
    }

    fun clearPersistent(url: String) {
        if (!persistentLoaded && !BackupManager.ioWriter.isShutdown) {
            BackupManager.ioWriter.submit { clearPersistentNow(url) }
            return
        }
        clearPersistentNow(url)
    }

    private fun clearPersistentNow(url: String) {
        val snapshot = synchronized(persistentLock) {
            ensureLoaded()
            if (persistentEntries.remove(url) == null) return
            ArrayList(persistentEntries.values)
        }
        scheduleFlush(snapshot)
    }

    private fun scheduleFlush(snapshot: List<Entry>) {
        pendingFlushSnapshot.set(snapshot)
        scheduleFlushDrain()
    }

    private fun scheduleFlushDrain() {
        if (!flushScheduled.compareAndSet(false, true)) return
        val task = Runnable {
            try {
                while (true) {
                    val toWrite = pendingFlushSnapshot.getAndSet(null) ?: break
                    flushPersistent(toWrite)
                }
            } finally {
                flushScheduled.set(false)
                if (pendingFlushSnapshot.get() != null) {
                    scheduleFlushDrain()
                }
            }
        }
        if (BackupManager.ioWriter.isShutdown) {
            task.run()
        } else {
            BackupManager.ioWriter.submit(task)
        }
    }

    fun getMemory(url: String, variant: String? = null): Entry? = synchronized(ephemeralLock) {
        ephemeralMemory[url]?.takeIf { it.matches(url, variant) }
    }

    fun putMemory(url: String, etag: String, body: String? = null, variant: String? = null) {
        if (etag.isBlank()) return
        synchronized(ephemeralLock) {
            ephemeralMemory[url] = Entry(url = url, etag = etag, body = body, variant = variant)
        }
    }

    private fun ensureLoaded() {
        if (persistentLoaded) return
        persistentLoaded = true

        val path = cacheFile
        if (!Files.isRegularFile(path)) return

        try {
            DataInputStream(BufferedInputStream(GZIPInputStream(Files.newInputStream(path)))).use { input ->
                if (input.readInt() != MAGIC || input.readInt() != FORMAT_VERSION) {
                    RFULogger.warn("Ignoring HTTP cache with unsupported format version")
                    return
                }
                val count = input.readInt().coerceIn(0, MAX_PERSISTENT_ENTRIES)
                repeat(count) {
                    val url = input.readNullableString() ?: return@repeat
                    val etag = input.readNullableString() ?: return@repeat
                    val variant = input.readNullableString()
                    val body = input.readNullableString()
                    if (url.isNotBlank() && etag.isNotBlank()) {
                        persistentEntries[url] = Entry(url = url, etag = etag, body = body, variant = variant)
                    }
                }
            }
        } catch (e: Exception) {
            RFULogger.warn("Failed to read HTTP ETag cache, starting fresh: ${e.message}")
            persistentEntries.clear()
        }
    }

    private fun trimPersistentEntries() {
        while (persistentEntries.size > MAX_PERSISTENT_ENTRIES) {
            val oldestKey = persistentEntries.keys.firstOrNull() ?: break
            persistentEntries.remove(oldestKey)
        }
    }

    private fun flushPersistent(entries: List<Entry>) {
        val path = cacheFile
        try {
            if (entries.isEmpty()) {
                Files.deleteIfExists(path)
                return
            }
            FileUtils.replaceFile(path) { fileOut ->
                GZIPOutputStream(BufferedOutputStream(fileOut)).use { gzip ->
                    val dataOut = DataOutputStream(gzip)
                    dataOut.writeInt(MAGIC)
                    dataOut.writeInt(FORMAT_VERSION)
                    dataOut.writeInt(entries.size)
                    for (entry in entries) {
                        dataOut.writeNullableString(entry.url)
                        dataOut.writeNullableString(entry.etag)
                        dataOut.writeNullableString(entry.variant)
                        dataOut.writeNullableString(entry.body)
                    }
                    dataOut.flush()
                    gzip.finish()
                    fileOut.fd.sync()
                }
            }
        } catch (e: Exception) {
            RFULogger.warn("Failed to write HTTP ETag cache: ${e.message}")
        }
    }

    private fun DataOutputStream.writeNullableString(value: String?) {
        if (value == null) {
            writeInt(-1)
        } else {
            val bytes = value.toByteArray(StandardCharsets.UTF_8)
            writeInt(bytes.size)
            write(bytes)
        }
    }

    private fun DataInputStream.readNullableString(): String? {
        val length = readInt()
        if (length < 0) return null
        require(length <= MAX_STRING_BYTES) { "Cache string too large: $length" }
        val bytes = ByteArray(length)
        readFully(bytes)
        return String(bytes, StandardCharsets.UTF_8)
    }

    private fun Entry.matches(expectedUrl: String, expectedVariant: String?): Boolean {
        return etag.isNotBlank() && url == expectedUrl && variant == expectedVariant
    }
}
