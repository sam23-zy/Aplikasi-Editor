package com.frameflow.studio.core.common

import java.util.UUID

fun interface IdGenerator {
    fun newId(): String

    companion object {
        val Uuid: IdGenerator = IdGenerator { UUID.randomUUID().toString() }
    }
}
