package com.frameflow.studio.core.data.project

import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.AtomicMoveNotSupportedException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

/**
 * Writes files so that a crash or power loss leaves either the old or the new
 * content, never a mix: data goes to `<name>.tmp`, is flushed to disk, and
 * only then renamed over the target.
 */
internal object AtomicFileWriter {
    fun tempFileFor(target: File): File = File(target.parentFile, target.name + ".tmp")

    /**
     * Replaces [target] with [bytes]. When [backup] is given, the previous
     * content of [target] is kept there.
     */
    fun write(target: File, bytes: ByteArray, backup: File? = null) {
        val parent = requireNotNull(target.parentFile) { "No parent folder for $target" }
        if (!parent.isDirectory && !parent.mkdirs()) throw IOException("Cannot create $parent")
        val temp = tempFileFor(target)
        FileOutputStream(temp).use { out ->
            out.write(bytes)
            out.flush()
            out.fd.sync()
        }
        if (backup != null && target.exists()) move(target, backup)
        move(temp, target)
    }

    fun move(from: File, to: File) {
        try {
            Files.move(from.toPath(), to.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } catch (_: AtomicMoveNotSupportedException) {
            Files.move(from.toPath(), to.toPath(), StandardCopyOption.REPLACE_EXISTING)
        }
    }
}
