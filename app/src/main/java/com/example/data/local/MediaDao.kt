package com.example.data.local

import androidx.room.Dao
import androidx.room.Insert
import androidx.room.OnConflictStrategy
import androidx.room.Query
import androidx.room.Update
import com.example.data.model.LinkedFolderEntity
import com.example.data.model.MediaItemEntity
import com.example.data.model.MediaType
import com.example.data.model.PlaylistEntity
import com.example.data.model.PlaylistEntryEntity
import com.example.data.model.PlaylistSummary
import kotlinx.coroutines.flow.Flow

@Dao
interface MediaDao {
    @Query("SELECT * FROM media_items WHERE mediaType = :type ORDER BY dateAdded DESC")
    fun observeByType(type: MediaType): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items ORDER BY dateAdded DESC")
    fun observeAllMedia(): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE isFavorite = 1 ORDER BY dateAdded DESC")
    fun observeFavorites(): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE lastPlayedAt > 0 ORDER BY lastPlayedAt DESC LIMIT 20")
    fun observeRecentlyPlayed(): Flow<List<MediaItemEntity>>

    @Query("SELECT * FROM media_items WHERE uriString = :uriString LIMIT 1")
    suspend fun getByUri(uriString: String): MediaItemEntity?

    @Query("SELECT * FROM media_items WHERE id = :id LIMIT 1")
    suspend fun getById(id: Long): MediaItemEntity?

    @Query("SELECT * FROM media_items WHERE folderTreeUri = :treeUri")
    suspend fun getByFolderTreeUri(treeUri: String): List<MediaItemEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertMediaItem(item: MediaItemEntity): Long

    @Update
    suspend fun updateMediaItem(item: MediaItemEntity)

    @Query("UPDATE media_items SET isFavorite = :favorite WHERE id = :id")
    suspend fun setFavorite(id: Long, favorite: Boolean)

    @Query("UPDATE media_items SET lastPlayedAt = :timestamp, lastPositionMs = :positionMs WHERE id = :id")
    suspend fun updatePlaybackProgress(id: Long, timestamp: Long, positionMs: Long)

    @Query("DELETE FROM media_items WHERE id = :id")
    suspend fun deleteMediaById(id: Long)

    @Query("DELETE FROM media_items WHERE folderTreeUri = :treeUri")
    suspend fun deleteByFolderTreeUri(treeUri: String)

    // Linked folders
    @Query("SELECT * FROM linked_folders ORDER BY addedAt DESC")
    fun observeLinkedFolders(): Flow<List<LinkedFolderEntity>>

    @Query("SELECT * FROM linked_folders")
    suspend fun getAllLinkedFolders(): List<LinkedFolderEntity>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun upsertLinkedFolder(folder: LinkedFolderEntity)

    @Query("DELETE FROM linked_folders WHERE treeUri = :treeUri")
    suspend fun deleteLinkedFolder(treeUri: String)

    // Playlists
    @Query(
        """
        SELECT p.id, p.name, p.createdAt,
               COUNT(e.mediaId) AS trackCount,
               (SELECT m.thumbnailPath FROM playlist_entries pe
                INNER JOIN media_items m ON m.id = pe.mediaId
                WHERE pe.playlistId = p.id AND m.thumbnailPath IS NOT NULL
                ORDER BY pe.addedAt ASC LIMIT 1) AS previewThumbnailPath
        FROM playlists p
        LEFT JOIN playlist_entries e ON p.id = e.playlistId
        GROUP BY p.id
        ORDER BY p.createdAt DESC
        """
    )
    fun observePlaylists(): Flow<List<PlaylistSummary>>

    @Query(
        """
        SELECT m.* FROM media_items m
        INNER JOIN playlist_entries e ON m.id = e.mediaId
        WHERE e.playlistId = :playlistId
        ORDER BY e.addedAt ASC
        """
    )
    fun observePlaylistItems(playlistId: Long): Flow<List<MediaItemEntity>>

    @Insert(onConflict = OnConflictStrategy.REPLACE)
    suspend fun insertPlaylist(playlist: PlaylistEntity): Long

    @Query("UPDATE playlists SET name = :name WHERE id = :playlistId")
    suspend fun renamePlaylist(playlistId: Long, name: String)

    @Query("DELETE FROM playlists WHERE id = :playlistId")
    suspend fun deletePlaylist(playlistId: Long)

    @Insert(onConflict = OnConflictStrategy.IGNORE)
    suspend fun addTrackToPlaylist(entry: PlaylistEntryEntity)

    @Query("DELETE FROM playlist_entries WHERE playlistId = :playlistId AND mediaId = :mediaId")
    suspend fun removeTrackFromPlaylist(playlistId: Long, mediaId: Long)
}
