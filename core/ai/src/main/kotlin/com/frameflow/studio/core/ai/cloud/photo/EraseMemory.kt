package com.frameflow.studio.core.ai.cloud.photo

/** Whether erasing fits in memory: the full photo and three copies of the tile, in half of what is free. */
object EraseMemory {
    private const val BYTES_PER_PIXEL = 4L

    fun fits(photoWidth: Int, photoHeight: Int, tileWidth: Int, tileHeight: Int, availableBytes: Long): Boolean =
        (photoWidth.toLong() * photoHeight + 3L * tileWidth * tileHeight) * BYTES_PER_PIXEL <= availableBytes / 2
}
