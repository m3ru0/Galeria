package com.meru.galeria.model

import android.net.Uri

enum class GalleryTab(val label: String) {
    ALL("Fotos"),
    ALBUMS("Álbumes"),
    VIDEOS("Videos"),
    FAVORITES("Favoritos")
}

data class MediaItem(
    val id: Long,
    val uri: Uri,
    val name: String,
    val bucketId: Long,
    val bucketName: String,
    val relativePath: String,
    val dateAdded: Long,
    val dateModified: Long,
    val size: Long,
    val mimeType: String,
    val width: Int,
    val height: Int,
    val durationMs: Long,
    val isVideo: Boolean,
    val isFavorite: Boolean
)

data class AlbumItem(
    val bucketId: Long,
    val name: String,
    val coverUri: Uri,
    val count: Int,
    val latestDate: Long
)

data class MediaExifInfo(
    val resolution: String,
    val sizeFormatted: String,
    val dateFormatted: String,
    val path: String,
    val mimeType: String,
    val durationFormatted: String?,
    val cameraModel: String?,
    val aperture: String?,
    val iso: String?,
    val exposureTime: String?
)
