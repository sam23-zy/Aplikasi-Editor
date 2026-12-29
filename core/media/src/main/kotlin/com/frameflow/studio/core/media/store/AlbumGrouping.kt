package com.frameflow.studio.core.media.store

/** Builds the album list: "All media" first, then folders ordered by their newest item. */
object AlbumGrouping {

    fun group(media: List<DeviceMedia>): List<DeviceAlbum> {
        if (media.isEmpty()) return emptyList()
        val ordered = media.newestFirst()
        val newest = ordered.first()
        val all = DeviceAlbum(
            id = null,
            name = null,
            coverUri = newest.uri,
            coverKind = newest.kind,
            count = ordered.size,
            coverRotationDegrees = newest.orientation,
        )
        val folders = ordered
            .filter { it.bucketId != null }
            .groupBy { it.bucketId!! }
            .map { (bucketId, items) ->
                val cover = items.first()
                DeviceAlbum(
                    id = bucketId,
                    name = cover.bucketName,
                    coverUri = cover.uri,
                    coverKind = cover.kind,
                    count = items.size,
                    coverRotationDegrees = cover.orientation,
                )
            }
        return listOf(all) + folders
    }
}
