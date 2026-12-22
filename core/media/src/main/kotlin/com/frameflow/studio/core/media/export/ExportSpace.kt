package com.frameflow.studio.core.media.export

import android.content.Context
import android.os.storage.StorageManager
import java.io.File

/** Room for exports: they render into app storage, then a copy goes into the gallery. */
object ExportSpace {
    private const val SPARE_BYTES = 50L * 1024 * 1024
    private const val FOLDER = "export"

    /** What an export of about [bytes] needs free: the render, its copy in the gallery, and 50 MB to spare. */
    fun needed(bytes: Long): Long = 2 * bytes + SPARE_BYTES

    /**
     * Whether the storage holding [dir] has [needed] room for an export of about [bytes]. When the
     * free space is short but the system can clear enough cached files, it is asked to, as Android
     * expects of an app about to write a large file.
     */
    fun hasRoomFor(context: Context, dir: File, bytes: Long): Boolean = hasRoomFor(AndroidStorageSpace(context), dir, bytes)

    internal fun hasRoomFor(space: StorageSpace, dir: File, bytes: Long): Boolean {
        val volume = generateSequence(dir) { it.parentFile }.firstOrNull { it.exists() } ?: return false
        val needed = needed(bytes)
        if (space.usable(volume) >= needed) return true
        return space.allocatable(volume) >= needed && space.allocate(volume, needed)
    }

    /**
     * The folder exports render into, in app storage that is never backed up. Anything an earlier
     * export left there, such as the part of a file written before the app was closed, is
     * deleted, so call this as an export starts.
     */
    fun exportDir(context: Context): File = File(context.noBackupFilesDir, FOLDER).apply {
        listFiles()?.forEach { it.deleteRecursively() }
        mkdirs()
    }
}

/** The space on the storage volume that holds a folder. */
internal interface StorageSpace {
    /** Bytes free now. */
    fun usable(dir: File): Long

    /** Bytes free once the system has cleared the cached files it may clear. */
    fun allocatable(dir: File): Long

    /** Has the system clear cached files until [bytes] are free; false when it cannot. */
    fun allocate(dir: File, bytes: Long): Boolean
}

private class AndroidStorageSpace(context: Context) : StorageSpace {
    private val storage = context.getSystemService(StorageManager::class.java)

    override fun usable(dir: File): Long = dir.usableSpace

    override fun allocatable(dir: File): Long =
        runCatching { storage.getAllocatableBytes(storage.getUuidForPath(dir)) }.getOrDefault(0L)

    override fun allocate(dir: File, bytes: Long): Boolean =
        runCatching { storage.allocateBytes(storage.getUuidForPath(dir), bytes) }.isSuccess
}
