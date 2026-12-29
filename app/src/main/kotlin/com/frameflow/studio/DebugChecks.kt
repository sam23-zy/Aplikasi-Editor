package com.frameflow.studio

import android.os.StrictMode

/**
 * In debug builds, StrictMode reports work on the main thread that can stall the screen (disk and
 * network) and things left open or alive (closeables, databases, activities), in the log only.
 * Release and preview builds skip it: [BuildConfig.DEBUG] is a constant there, so R8 drops it.
 */
internal object DebugChecks {
    fun install() {
        if (!BuildConfig.DEBUG) return
        StrictMode.setThreadPolicy(
            StrictMode.ThreadPolicy.Builder()
                .detectDiskReads()
                .detectDiskWrites()
                .detectNetwork()
                .penaltyLog()
                .build(),
        )
        StrictMode.setVmPolicy(
            StrictMode.VmPolicy.Builder()
                .detectLeakedClosableObjects()
                .detectLeakedSqlLiteObjects()
                .detectActivityLeaks()
                .penaltyLog()
                .build(),
        )
    }
}
