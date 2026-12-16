package com.meru.galeria.data

import android.app.PendingIntent
import android.content.ContentUris
import android.content.ContentValues
import android.content.Context
import android.database.ContentObserver
import android.net.Uri
import android.os.Build
import android.os.Environment
import android.os.Handler
import android.os.Looper
import android.provider.MediaStore
import android.text.format.Formatter
import androidx.exifinterface.media.ExifInterface
import com.meru.galeria.model.MediaExifInfo
import com.meru.galeria.model.MediaItem
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class MediaRepository(private val context: Context) {

    private val prefs = context.getSharedPreferences("galeria_favorites", Context.MODE_PRIVATE)

    fun getFavoriteIds(): Set<Long> {
        return prefs.getStringSet("fav_ids", emptySet())
            ?.mapNotNull { it.toLongOrNull() }
            ?.toSet()
            ?: emptySet()
    }

    fun toggleFavoriteLocal(mediaId: Long): Set<Long> {
        val current = getFavoriteIds().toMutableSet()
        if (current.contains(mediaId)) {
            current.remove(mediaId)
        } else {
            current.add(mediaId)
        }
        prefs.edit().putStringSet("fav_ids", current.map { it.toString() }.toSet()).apply()
        return current
    }

    fun setFavoritesLocal(ids: Collection<Long>, favorite: Boolean): Set<Long> {
        val current = getFavoriteIds().toMutableSet()
        if (favorite) current.addAll(ids) else current.removeAll(ids.toSet())
        prefs.edit().putStringSet("fav_ids", current.map { it.toString() }.toSet()).apply()
        return current
    }

    fun observeMediaChanges(): Flow<Unit> = callbackFlow {
        val observer = object : ContentObserver(Handler(Looper.getMainLooper())) {
            override fun onChange(selfChange: Boolean) {
                trySend(Unit)
            }
        }
        val resolver = context.contentResolver
        resolver.registerContentObserver(
            MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
            true,
            observer
        )
        resolver.registerContentObserver(
            MediaStore.Video.Media.EXTERNAL_CONTENT_URI,
            true,
            observer
        )
        awaitClose {
            resolver.unregisterContentObserver(observer)
        }
    }

    suspend fun loadAllMedia(): List<MediaItem> = withContext(Dispatchers.IO) {
        val items = mutableListOf<MediaItem>()
        val favIds = getFavoriteIds()
        val collection = MediaStore.Files.getContentUri("external")

        val projection = arrayOf(
            MediaStore.Files.FileColumns._ID,
            MediaStore.Files.FileColumns.DISPLAY_NAME,
            MediaStore.Files.FileColumns.BUCKET_ID,
            MediaStore.Files.FileColumns.BUCKET_DISPLAY_NAME,
            MediaStore.Files.FileColumns.RELATIVE_PATH,
            MediaStore.Files.FileColumns.DATE_ADDED,
            MediaStore.Files.FileColumns.DATE_MODIFIED,
            MediaStore.Files.FileColumns.SIZE,
            MediaStore.Files.FileColumns.MIME_TYPE,
            MediaStore.Files.FileColumns.WIDTH,
            MediaStore.Files.FileColumns.HEIGHT,
            MediaStore.Files.FileColumns.MEDIA_TYPE,
            "duration",
            "is_favorite"
        )

        val selection = "${MediaStore.Files.FileColumns.MEDIA_TYPE}=? OR ${MediaStore.Files.FileColumns.MEDIA_TYPE}=?"
        val selectionArgs = arrayOf(
            MediaStore.Files.FileColumns.MEDIA_TYPE_IMAGE.toString(),
            MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO.toString()
        )
        val sortOrder = "${MediaStore.Files.FileColumns.DATE_ADDED} DESC"

        context.contentResolver.query(
            collection,
            projection,
            selection,
            selectionArgs,
            sortOrder
        )?.use { cursor ->
            val idCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns._ID)
            val nameCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.DISPLAY_NAME)
            val bucketIdCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.BUCKET_ID)
            val bucketNameCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.BUCKET_DISPLAY_NAME)
            val relPathCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.RELATIVE_PATH)
            val dateAddedCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_ADDED)
            val dateModCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.DATE_MODIFIED)
            val sizeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.SIZE)
            val mimeCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.MIME_TYPE)
            val widthCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.WIDTH)
            val heightCol = cursor.getColumnIndex(MediaStore.Files.FileColumns.HEIGHT)
            val mediaTypeCol = cursor.getColumnIndexOrThrow(MediaStore.Files.FileColumns.MEDIA_TYPE)
            val durationCol = cursor.getColumnIndex("duration")
            val sysFavCol = cursor.getColumnIndex("is_favorite")

            while (cursor.moveToNext()) {
                val id = cursor.getLong(idCol)
                val mediaType = cursor.getInt(mediaTypeCol)
                val isVideo = mediaType == MediaStore.Files.FileColumns.MEDIA_TYPE_VIDEO

                val contentUri = if (isVideo) {
                    ContentUris.withAppendedId(MediaStore.Video.Media.EXTERNAL_CONTENT_URI, id)
                } else {
                    ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, id)
                }

                val name = cursor.getString(nameCol) ?: "archivo_$id"
                val bucketId = if (bucketIdCol >= 0) cursor.getLong(bucketIdCol) else 0L
                val bucketName = if (bucketNameCol >= 0) {
                    cursor.getString(bucketNameCol) ?: "Almacenamiento"
                } else {
                    "Almacenamiento"
                }
                val relPath = if (relPathCol >= 0) cursor.getString(relPathCol) ?: "" else ""
                val dateAdded = if (dateAddedCol >= 0) cursor.getLong(dateAddedCol) else 0L
                val dateMod = if (dateModCol >= 0) cursor.getLong(dateModCol) else dateAdded
                val size = if (sizeCol >= 0) cursor.getLong(sizeCol) else 0L
                val mimeType = if (mimeCol >= 0) {
                    cursor.getString(mimeCol) ?: if (isVideo) "video/mp4" else "image/jpeg"
                } else {
                    if (isVideo) "video/mp4" else "image/jpeg"
                }
                val width = if (widthCol >= 0) cursor.getInt(widthCol) else 0
                val height = if (heightCol >= 0) cursor.getInt(heightCol) else 0
                val duration = if (durationCol >= 0) cursor.getLong(durationCol) else 0L
                val isSysFav = if (sysFavCol >= 0) cursor.getInt(sysFavCol) == 1 else false

                items.add(
                    MediaItem(
                        id = id,
                        uri = contentUri,
                        name = name,
                        bucketId = bucketId,
                        bucketName = bucketName,
                        relativePath = relPath,
                        dateAdded = dateAdded,
                        dateModified = dateMod,
                        size = size,
                        mimeType = mimeType,
                        width = width,
                        height = height,
                        durationMs = duration,
                        isVideo = isVideo,
                        isFavorite = favIds.contains(id) || isSysFav
                    )
                )
            }
        }
        items
    }

    suspend fun copyMediaToAlbum(item: MediaItem, targetAlbumName: String): Boolean =
        withContext(Dispatchers.IO) {
            try {
                val cleanFolder = targetAlbumName.trim().ifEmpty { "Galería" }
                val targetUriCollection = if (item.isVideo) {
                    MediaStore.Video.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                } else {
                    MediaStore.Images.Media.getContentUri(MediaStore.VOLUME_EXTERNAL_PRIMARY)
                }

                val values = ContentValues().apply {
                    put(MediaStore.MediaColumns.DISPLAY_NAME, item.name)
                    put(MediaStore.MediaColumns.MIME_TYPE, item.mimeType)
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                        put(
                            MediaStore.MediaColumns.RELATIVE_PATH,
                            "${Environment.DIRECTORY_PICTURES}/$cleanFolder"
                        )
                        put(MediaStore.MediaColumns.IS_PENDING, 1)
                    }
                }

                val resolver = context.contentResolver
                val destUri = resolver.insert(targetUriCollection, values) ?: return@withContext false

                resolver.openInputStream(item.uri)?.use { input ->
                    resolver.openOutputStream(destUri)?.use { output ->
                        input.copyTo(output)
                    }
                }

                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                    values.clear()
                    values.put(MediaStore.MediaColumns.IS_PENDING, 0)
                    resolver.update(destUri, values, null, null)
                }
                true
            } catch (e: Exception) {
                e.printStackTrace()
                false
            }
        }

    fun buildDeletePendingIntent(uris: List<Uri>): PendingIntent? {
        if (uris.isEmpty()) return null
        return if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            MediaStore.createDeleteRequest(context.contentResolver, uris)
        } else {
            null
        }
    }

    fun deleteLegacy(uris: List<Uri>) {
        uris.forEach { uri ->
            try {
                context.contentResolver.delete(uri, null, null)
            } catch (_: Exception) {
            }
        }
    }

    suspend fun getExifDetails(item: MediaItem): MediaExifInfo = withContext(Dispatchers.IO) {
        var camera: String? = null
        var aperture: String? = null
        var iso: String? = null
        var exposure: String? = null

        if (!item.isVideo) {
            try {
                context.contentResolver.openInputStream(item.uri)?.use { stream ->
                    val exif = ExifInterface(stream)
                    val make = exif.getAttribute(ExifInterface.TAG_MAKE)
                    val model = exif.getAttribute(ExifInterface.TAG_MODEL)
                    camera = listOfNotNull(make, model).joinToString(" ").trim().ifEmpty { null }
                    aperture = exif.getAttribute(ExifInterface.TAG_F_NUMBER)?.let { "f/$it" }
                    iso = exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)?.let { "ISO $it" }
                    exposure = exif.getAttribute(ExifInterface.TAG_EXPOSURE_TIME)?.let { raw ->
                        val valDouble = raw.toDoubleOrNull()
                        if (valDouble != null && valDouble > 0 && valDouble < 1) {
                            "1/${Math.round(1.0 / valDouble)}s"
                        } else {
                            "${raw}s"
                        }
                    }
                }
            } catch (_: Exception) {
            }
        }

        val dateFormat = SimpleDateFormat("dd MMM yyyy, HH:mm", Locale("es", "CO"))
        val dateStr = dateFormat.format(Date(item.dateAdded * 1000L))
        val resStr = if (item.width > 0 && item.height > 0) "${item.width} × ${item.height} px" else "Desconocida"
        val sizeStr = Formatter.formatShortFileSize(context, item.size)
        val durStr = if (item.isVideo && item.durationMs > 0) formatDuration(item.durationMs) else null

        MediaExifInfo(
            resolution = resStr,
            sizeFormatted = sizeStr,
            dateFormatted = dateStr,
            path = "${item.relativePath}${item.name}",
            mimeType = item.mimeType,
            durationFormatted = durStr,
            cameraModel = camera,
            aperture = aperture,
            iso = iso,
            exposureTime = exposure
        )
    }

    companion object {
        fun formatDuration(ms: Long): String {
            val totalSeconds = ms / 1000
            val hours = totalSeconds / 3600
            val minutes = (totalSeconds % 3600) / 60
            val seconds = totalSeconds % 60
            return if (hours > 0) {
                String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
            } else {
                String.format(Locale.US, "%d:%02d", minutes, seconds)
            }
        }
    }
}
