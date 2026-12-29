package com.frameflow.studio.core.media.files

import android.content.Context
import java.io.File

/**
 * The app's private files folder, worked out from where the app keeps its data. Unlike
 * [Context.getFilesDir], it does not look on the disk that the folder is there, so the main thread
 * can name folders without waiting on storage. Whoever writes into a folder under it makes that
 * folder first, which makes this one too.
 */
fun Context.filesFolder(): File = File(applicationInfo.dataDir, "files")

/** The app's private cache folder, as [filesFolder] names the files folder: without looking on the disk. */
fun Context.cacheFolder(): File = File(applicationInfo.dataDir, "cache")
