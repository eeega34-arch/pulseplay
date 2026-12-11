package com.example.data.repository

import android.net.Uri
import com.example.data.local.MediaDao
import com.example.data.local.UserPreferences
import com.example.data.local.UserPreferencesRepository
import com.example.data.model.LinkedFolderEntity
import com.example.data.model.MediaItemEntity
import com.example.data.model.MediaType
import com.example.data.model.PlaylistEntity
import com.example.data.model.PlaylistEntryEntity
import com.example.data.model.PlaylistSummary
import com.example.data.model.SortOrder
import com.example.data.scanner.LocalMediaImporter
import kotlinx.coroutines.flow.Flow

data class ImportResult(
    val addedCount: Int,
    val folderName: String? = null
)

class MediaRepository(
    private val dao: MediaDao,
    private val importer: LocalMediaImporter,
    private val prefsRepo: UserPreferencesRepository
) {
    val audioTracks: Flow<List<MediaItemEntity>> = dao.observeByType(MediaType.AUDIO)
    val videoItems: Flow<List<MediaItemEntity>> = dao.observeByType(MediaType.VIDEO)
    val allMedia: Flow<List<MediaItemEntity>> = dao.observeAllMedia()
    val favorites: Flow<List<MediaItemEntity>> = dao.observeFavorites()
    val recentlyPlayed: Flow<List<MediaItemEntity>> = dao.observeRecentlyPlayed()
    val linkedFolders: Flow<List<LinkedFolderEntity>> = dao.observeLinkedFolders()
    val playlists: Flow<List<PlaylistSummary>> = dao.observePlaylists()
    val preferences: Flow<UserPreferences> = prefsRepo.preferences

    fun observePlaylistItems(playlistId: Long): Flow<List<MediaItemEntity>> =
        dao.observePlaylistItems(playlistId)

    suspend fun importPickedUris(
        uris: List<Uri>,
        forcedType: MediaType? = null
    ): ImportResult {
        var added = 0
        for (uri in uris) {
            importer.takePersistableReadPermission(uri)
            val extracted = importer.extractMediaItem(uri, forcedType = forcedType) ?: continue
            upsertPreservingUserState(extracted)
            added++
        }
        return ImportResult(addedCount = added)
    }

    suspend fun importAndGetSingleUri(uri: Uri): MediaItemEntity? {
        importer.takePersistableReadPermission(uri)
        val extracted = importer.extractMediaItem(uri) ?: return null
        val id = upsertPreservingUserState(extracted)
        return dao.getById(id) ?: extracted.copy(id = id)
    }

    suspend fun linkAndScanFolder(treeUri: Uri): ImportResult {
        importer.takePersistableReadPermission(treeUri)
        val (folderName, scannedItems) = importer.scanFolderTree(treeUri)
        val treeUriStr = treeUri.toString()

        val existingInFolder = dao.getByFolderTreeUri(treeUriStr)
        val scannedUris = scannedItems.map { it.uriString }.toSet()
        for (old in existingInFolder) {
            if (old.uriString !in scannedUris) {
                dao.deleteMediaById(old.id)
            }
        }

        for (item in scannedItems) {
            upsertPreservingUserState(item)
        }

        dao.upsertLinkedFolder(
            LinkedFolderEntity(
                treeUri = treeUriStr,
                displayName = folderName,
                lastScannedAt = System.currentTimeMillis(),
                itemCount = scannedItems.size
            )
        )
        return ImportResult(addedCount = scannedItems.size, folderName = folderName)
    }

    suspend fun rescanAllFolders(): ImportResult {
        val folders = dao.getAllLinkedFolders()
        var total = 0
        for (folder in folders) {
            val result = linkAndScanFolder(Uri.parse(folder.treeUri))
            total += result.addedCount
        }
        return ImportResult(addedCount = total)
    }

    suspend fun unlinkFolder(treeUri: String) {
        dao.deleteByFolderTreeUri(treeUri)
        dao.deleteLinkedFolder(treeUri)
    }

    private suspend fun upsertPreservingUserState(item: MediaItemEntity): Long {
        val existing = dao.getByUri(item.uriString)
        return if (existing != null) {
            val merged = item.copy(
                id = existing.id,
                dateAdded = existing.dateAdded,
                lastPlayedAt = existing.lastPlayedAt,
                lastPositionMs = existing.lastPositionMs,
                isFavorite = existing.isFavorite,
                thumbnailPath = item.thumbnailPath ?: existing.thumbnailPath
            )
            dao.updateMediaItem(merged)
            existing.id
        } else {
            dao.insertMediaItem(item)
        }
    }

    suspend fun toggleFavorite(item: MediaItemEntity) {
        dao.setFavorite(item.id, !item.isFavorite)
    }

    suspend fun recordPlaybackProgress(mediaId: Long, positionMs: Long) {
        dao.updatePlaybackProgress(mediaId, System.currentTimeMillis(), positionMs)
    }

    suspend fun deleteMediaItem(id: Long) {
        dao.deleteMediaById(id)
    }

    suspend fun createPlaylist(name: String): Long {
        return dao.insertPlaylist(PlaylistEntity(name = name.trim()))
    }

    suspend fun renamePlaylist(playlistId: Long, name: String) {
        dao.renamePlaylist(playlistId, name.trim())
    }

    suspend fun deletePlaylist(playlistId: Long) {
        dao.deletePlaylist(playlistId)
    }

    suspend fun addTrackToPlaylist(playlistId: Long, mediaId: Long) {
        dao.addTrackToPlaylist(PlaylistEntryEntity(playlistId = playlistId, mediaId = mediaId))
    }

    suspend fun removeTrackFromPlaylist(playlistId: Long, mediaId: Long) {
        dao.removeTrackFromPlaylist(playlistId, mediaId)
    }

    suspend fun setSortOrder(order: SortOrder) = prefsRepo.setSortOrder(order)
    suspend fun setPlaybackSpeed(speed: Float) = prefsRepo.setPlaybackSpeed(speed)
    suspend fun setShuffleEnabled(enabled: Boolean) = prefsRepo.setShuffleEnabled(enabled)
    suspend fun setRepeatMode(mode: Int) = prefsRepo.setRepeatMode(mode)
    suspend fun setDarkTheme(dark: Boolean) = prefsRepo.setDarkTheme(dark)
}
