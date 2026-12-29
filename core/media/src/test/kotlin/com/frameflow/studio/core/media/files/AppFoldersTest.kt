package com.frameflow.studio.core.media.files

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith

@RunWith(AndroidJUnit4::class)
class AppFoldersTest {
    private val context: Context = ApplicationProvider.getApplicationContext()

    @Test
    fun theFoldersAreTheOnesTheSystemGives() {
        assertEquals(context.filesDir.absoluteFile, context.filesFolder().absoluteFile)
        assertEquals(context.cacheDir.absoluteFile, context.cacheFolder().absoluteFile)
    }
}
