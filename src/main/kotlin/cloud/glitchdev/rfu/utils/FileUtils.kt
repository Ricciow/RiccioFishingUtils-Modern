package cloud.glitchdev.rfu.utils

import java.io.File
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption

object FileUtils {
    fun writeAtomically(target: Path, bytes: ByteArray) {
        replaceFile(target) { output ->
            output.write(bytes)
            output.fd.sync()
        }
    }

    fun writeAtomically(target: Path, content: String) {
        writeAtomically(target, content.toByteArray(StandardCharsets.UTF_8))
    }

    fun writeAtomically(file: File, content: String) {
        writeAtomically(file.toPath(), content)
    }

    fun replaceFile(target: Path, write: (FileOutputStream) -> Unit) {
        val absolute = target.toAbsolutePath()
        val parent = absolute.parent ?: Path.of(".")
        Files.createDirectories(parent)
        val temp = Files.createTempFile(parent, "${absolute.fileName}-", ".tmp")
        try {
            FileOutputStream(temp.toFile()).use(write)
            try {
                Files.move(temp, absolute, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE)
            } catch (_: AtomicMoveNotSupportedException) {
                Files.move(temp, absolute, StandardCopyOption.REPLACE_EXISTING)
            }
        } finally {
            Files.deleteIfExists(temp)
        }
    }
}
