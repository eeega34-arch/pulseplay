package com.example.data.scanner

import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import com.example.data.model.MediaItemEntity
import com.example.data.model.MediaType
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream

class LocalMediaImporter(private val context: Context) {

    private val thumbnailsDir: File by lazy {
        File(context.filesDir, "thumbnails").apply { mkdirs() }
    }

    private val audioExtensions = setOf("mp3", "m4a", "aac", "flac", "wav", "ogg", "opus", "wma", "alac")
    private val videoExtensions = setOf("mp4", "mkv", "webm", "mov", "avi", "m4v", "3gp", "ts")

    fun takePersistableReadPermission(uri: Uri) {
        try {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION
            )
        } catch (_: SecurityException) {
            // Some providers (like Photo Picker on certain OS levels) may not grant persistable flags; ignore safely
        } catch (_: UnsupportedOperationException) {
        }
    }

    suspend fun extractMediaItem(
        uri: Uri,
        forcedType: MediaType? = null,
        folderTreeUri: String? = null
    ): MediaItemEntity? = withContext(Dispatchers.IO) {
        val resolver = context.contentResolver
        var displayName: String? = null
        var fileSize = 0L

        runCatching {
            resolver.query(
                uri,
                arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                    if (nameIndex >= 0) displayName = cursor.getString(nameIndex)
                    if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) fileSize = cursor.getLong(sizeIndex)
                }
            }
        }

        val mimeType = resolver.getType(uri) ?: inferMimeType(displayName ?: uri.lastPathSegment.orEmpty())
        val detectedType = forcedType ?: classifyMediaType(mimeType, displayName ?: uri.lastPathSegment.orEmpty())
            ?: return@withContext null

        var title = cleanTitle(displayName ?: uri.lastPathSegment ?: "Untitled Media")
        var artist = if (detectedType == MediaType.AUDIO) "Unknown Artist" else "Local Video"
        var album = if (detectedType == MediaType.AUDIO) "Local Audio" else "Phone Videos"
        var durationMs = 0L
        var width = 0
        var height = 0
        var thumbnailPath: String? = null

        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_TITLE)
                ?.takeIf { it.isNotBlank() }
                ?.let { title = it.trim() }

            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ARTIST)
                ?.takeIf { it.isNotBlank() }
                ?.let { artist = it.trim() }
                ?: retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUMARTIST)
                    ?.takeIf { it.isNotBlank() }
                    ?.let { artist = it.trim() }

            retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_ALBUM)
                ?.takeIf { it.isNotBlank() }
                ?.let { album = it.trim() }

            durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)
                ?.toLongOrNull() ?: 0L

            width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                ?.toIntOrNull() ?: 0
            height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                ?.toIntOrNull() ?: 0

            val thumbFile = File(thumbnailsDir, "${uri.toString().hashCode().toUInt()}.jpg")
            if (thumbFile.exists()) {
                thumbnailPath = thumbFile.absolutePath
            } else {
                val bitmap: Bitmap? = if (detectedType == MediaType.AUDIO) {
                    retriever.embeddedPicture?.let { bytes ->
                        BitmapFactory.decodeByteArray(bytes, 0, bytes.size)
                    }
                } else {
                    val sampleTimeUs = if (durationMs > 2000L) (durationMs * 1000L) / 5L else 0L
                    retriever.getScaledFrameAtTime(
                        sampleTimeUs,
                        MediaMetadataRetriever.OPTION_CLOSEST_SYNC,
                        480,
                        480
                    ) ?: retriever.getFrameAtTime(sampleTimeUs)
                }

                if (bitmap != null) {
                    saveBitmapJpeg(bitmap, thumbFile)
                    thumbnailPath = thumbFile.absolutePath
                    if (!bitmap.isRecycled) bitmap.recycle()
                }
            }
        } catch (_: Exception) {
            // Fallback to display name & MIME info if metadata extraction fails
        } finally {
            runCatching { retriever.release() }
        }

        MediaItemEntity(
            uriString = uri.toString(),
            title = title,
            artist = artist,
            album = album,
            durationMs = durationMs,
            mediaType = detectedType,
            mimeType = mimeType,
            sizeBytes = fileSize,
            width = width,
            height = height,
            thumbnailPath = thumbnailPath,
            folderTreeUri = folderTreeUri,
            dateAdded = System.currentTimeMillis()
        )
    }

    suspend fun scanFolderTree(treeUri: Uri): Pair<String, List<MediaItemEntity>> =
        withContext(Dispatchers.IO) {
            val treeDocId = DocumentsContract.getTreeDocumentId(treeUri)
            val folderName = resolveFolderName(treeUri, treeDocId)
            val discoveredUris = mutableListOf<Pair<Uri, MediaType>>()

            traverseFolder(
                treeUri = treeUri,
                parentDocumentId = treeDocId,
                depth = 0,
                maxDepth = 8,
                results = discoveredUris
            )

            val items = discoveredUris.mapNotNull { (docUri, type) ->
                extractMediaItem(
                    uri = docUri,
                    forcedType = type,
                    folderTreeUri = treeUri.toString()
                )
            }

            folderName to items
        }

    private fun resolveFolderName(treeUri: Uri, treeDocId: String): String {
        val docUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, treeDocId)
        runCatching {
            context.contentResolver.query(
                docUri,
                arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME),
                null,
                null,
                null
            )?.use { cursor ->
                if (cursor.moveToFirst()) {
                    val name = cursor.getString(0)
                    if (!name.isNullOrBlank()) return name
                }
            }
        }
        return treeDocId.substringAfterLast(':').substringAfterLast('/').ifBlank { "Media Folder" }
    }

    private fun traverseFolder(
        treeUri: Uri,
        parentDocumentId: String,
        depth: Int,
        maxDepth: Int,
        results: MutableList<Pair<Uri, MediaType>>
    ) {
        if (depth > maxDepth) return
        val childrenUri = DocumentsContract.buildChildDocumentsUriUsingTree(treeUri, parentDocumentId)
        val projection = arrayOf(
            DocumentsContract.Document.COLUMN_DOCUMENT_ID,
            DocumentsContract.Document.COLUMN_DISPLAY_NAME,
            DocumentsContract.Document.COLUMN_MIME_TYPE
        )

        runCatching {
            context.contentResolver.query(childrenUri, projection, null, null, null)?.use { cursor ->
                val idIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DOCUMENT_ID)
                val nameIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_DISPLAY_NAME)
                val mimeIdx = cursor.getColumnIndexOrThrow(DocumentsContract.Document.COLUMN_MIME_TYPE)

                while (cursor.moveToNext()) {
                    val docId = cursor.getString(idIdx) ?: continue
                    val name = cursor.getString(nameIdx) ?: ""
                    val mime = cursor.getString(mimeIdx) ?: ""

                    if (name.startsWith(".")) continue

                    if (mime == DocumentsContract.Document.MIME_TYPE_DIR) {
                        traverseFolder(treeUri, docId, depth + 1, maxDepth, results)
                    } else {
                        val mediaType = classifyMediaType(mime, name)
                        if (mediaType != null) {
                            val itemUri = DocumentsContract.buildDocumentUriUsingTree(treeUri, docId)
                            results.add(itemUri to mediaType)
                        }
                    }
                }
            }
        }
    }

    private fun classifyMediaType(mimeType: String, fileName: String): MediaType? {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return when {
            mimeType.startsWith("audio/") || ext in audioExtensions -> MediaType.AUDIO
            mimeType.startsWith("video/") || ext in videoExtensions -> MediaType.VIDEO
            else -> null
        }
    }

    private fun inferMimeType(fileName: String): String {
        val ext = fileName.substringAfterLast('.', "").lowercase()
        return when (ext) {
            in audioExtensions -> "audio/$ext"
            in videoExtensions -> "video/$ext"
            else -> "application/octet-stream"
        }
    }

    private fun cleanTitle(raw: String): String {
        val noExt = raw.substringBeforeLast('.')
        return noExt.ifBlank { raw }.replace('_', ' ').trim()
    }

    private fun saveBitmapJpeg(bitmap: Bitmap, dest: File) {
        val maxDim = 480
        val scaled = if (bitmap.width > maxDim || bitmap.height > maxDim) {
            val ratio = minOf(maxDim.toFloat() / bitmap.width, maxDim.toFloat() / bitmap.height)
            Bitmap.createScaledBitmap(
                bitmap,
                (bitmap.width * ratio).toInt().coerceAtLeast(1),
                (bitmap.height * ratio).toInt().coerceAtLeast(1),
                true
            )
        } else {
            bitmap
        }
        FileOutputStream(dest).use { out ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 84, out)
        }
        if (scaled !== bitmap && !scaled.isRecycled) {
            scaled.recycle()
        }
    }
}
