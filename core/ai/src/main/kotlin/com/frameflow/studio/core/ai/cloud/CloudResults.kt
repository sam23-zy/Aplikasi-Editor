package com.frameflow.studio.core.ai.cloud

import java.io.File

/** `files/ai-results/`: cloud results waiting to be saved or used. Not backed up; swept after 7 days. */
class CloudResults(val dir: File) {
    /** A new, empty file of job [jobId]. */
    fun newFile(jobId: String, extension: String): File {
        require(extension.length in 1..8 && extension.all { it in 'a'..'z' || it in 'A'..'Z' || it in '0'..'9' }) { "Not a file extension" }
        dir.mkdirs()
        return File.createTempFile("$jobId-", ".$extension", dir)
    }

    fun sizeBytes(): Long = dir.walkTopDown().filter { it.isFile }.sumOf { it.length() }
}
