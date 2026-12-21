package com.frameflow.studio.core.common

/** Wall-clock time, injectable so tests can control it. */
fun interface Clock {
    fun nowMillis(): Long

    companion object {
        val System: Clock = Clock { java.lang.System.currentTimeMillis() }
    }
}
