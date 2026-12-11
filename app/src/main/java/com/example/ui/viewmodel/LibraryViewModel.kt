package com.example.ui.viewmodel

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.Player
import com.example.data.local.PulsePlayDatabase
import com.example.data.local.UserPreferences
import com.example.data.local.UserPreferencesRepository
import com.example.data.model.LinkedFolderEntity
import com.example.data.model.MediaItemEntity
import com.example.data.model.MediaType
import com.example.data.model.PlaylistSummary
import com.example.data.model.SortOrder
import com.example.data.repository.MediaRepository
import com.example.data.scanner.LocalMediaImporter
import com.example.playback.PlaybackController
import com.example.playback.PlaybackUiState
import com.example.ui.navigation.SMART_FAVORITES_ID
import com.example.ui.navigation.SMART_RECENT_ID
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

data class LibraryUiState(
    val audioTracks: List<MediaItemEntity> = emptyList(),
    val videos: List<MediaItemEntity> = emptyList(),
    val favorites: List<MediaItemEntity> = emptyList(),
    val recentlyPlayed: List<MediaItemEntity> = emptyList(),
    val linkedFolders: List<LinkedFolderEntity> = emptyList(),
    val playlists: List<PlaylistSummary> = emptyList(),
    val searchQuery: String = "",
    val isSearchActive: Boolean = false,
    val musicFavoritesOnly: Boolean = false,
    val videoFavoritesOnly: Boolean = false,
    val sortOrder: SortOrder = SortOrder.RECENT,
    val darkTheme: Boolean = true,
    val isScanning: Boolean = false,
    val statusBanner: String? = null
)

class LibraryViewModel(application: Application) : AndroidViewModel(application) {

    private val database = PulsePlayDatabase.getInstance(application)
    private val prefsRepo = UserPreferencesRepository(application)
    private val importer = LocalMediaImporter(application)
    private val repository = MediaRepository(database.mediaDao(), importer, prefsRepo)

    val playbackController = PlaybackController(application, repository)
    val player: StateFlow<Player?> = playbackController.player
    val playbackState: StateFlow<PlaybackUiState> = playbackController.state

    private val searchQuery = MutableStateFlow("")
    private val isSearchActive = MutableStateFlow(false)
    private val musicFavoritesOnly = MutableStateFlow(false)
    private val videoFavoritesOnly = MutableStateFlow(false)
    private val isScanning = MutableStateFlow(false)
    private val statusBanner = MutableStateFlow<String?>(null)

    private val filterState = combine(
        searchQuery,
        isSearchActive,
        musicFavoritesOnly,
        videoFavoritesOnly,
        repository.preferences
    ) { query, searchOpen, musicFav, videoFav, prefs ->
        FilterParams(query, searchOpen, musicFav, videoFav, prefs)
    }

    private data class FilterParams(
        val query: String,
        val searchOpen: Boolean,
        val musicFavOnly: Boolean,
        val videoFavOnly: Boolean,
        val prefs: UserPreferences
    )

    val uiState: StateFlow<LibraryUiState> = combine(
        repository.audioTracks,
        repository.videoItems,
        repository.favorites,
        repository.recentlyPlayed,
        repository.linkedFolders,
        repository.playlists,
        filterState,
        isScanning,
        statusBanner
    ) { values ->
        @Suppress("UNCHECKED_CAST")
        val audio = values[0] as List<MediaItemEntity>
        @Suppress("UNCHECKED_CAST")
        val videos = values[1] as List<MediaItemEntity>
        @Suppress("UNCHECKED_CAST")
        val favs = values[2] as List<MediaItemEntity>
        @Suppress("UNCHECKED_CAST")
        val recent = values[3] as List<MediaItemEntity>
        @Suppress("UNCHECKED_CAST")
        val folders = values[4] as List<LinkedFolderEntity>
        @Suppress("UNCHECKED_CAST")
        val playlists = values[5] as List<PlaylistSummary>
        val filters = values[6] as FilterParams
        val scanning = values[7] as Boolean
        val banner = values[8] as String?

        val filteredAudio = applyFilterAndSort(
            items = audio,
            query = filters.query,
            favoritesOnly = filters.musicFavOnly,
            sortOrder = filters.prefs.sortOrder
        )
        val filteredVideos = applyFilterAndSort(
            items = videos,
            query = filters.query,
            favoritesOnly = filters.videoFavOnly,
            sortOrder = filters.prefs.sortOrder
        )

        LibraryUiState(
            audioTracks = filteredAudio,
            videos = filteredVideos,
            favorites = favs,
            recentlyPlayed = recent,
            linkedFolders = folders,
            playlists = playlists,
            searchQuery = filters.query,
            isSearchActive = filters.searchOpen,
            musicFavoritesOnly = filters.musicFavOnly,
            videoFavoritesOnly = filters.videoFavOnly,
            sortOrder = filters.prefs.sortOrder,
            darkTheme = filters.prefs.darkTheme,
            isScanning = scanning,
            statusBanner = banner
        )
    }.stateIn(
        scope = viewModelScope,
        started = SharingStarted.WhileSubscribed(5000L),
        initialValue = LibraryUiState()
    )

    init {
        viewModelScope.launch {
            val prefs = repository.preferences.first()
            playbackController.applyInitialPreferences(
                speed = prefs.playbackSpeed,
                shuffle = prefs.shuffleEnabled,
                repeatMode = prefs.repeatMode
            )
        }
    }

    fun ensurePlaybackConnected() {
        playbackController.connect()
    }

    override fun onCleared() {
        playbackController.disconnect()
        super.onCleared()
    }

    fun observePlaylistItems(playlistId: Long): Flow<List<MediaItemEntity>> {
        return when (playlistId) {
            SMART_FAVORITES_ID -> repository.favorites
            SMART_RECENT_ID -> repository.recentlyPlayed
            else -> repository.observePlaylistItems(playlistId)
        }
    }

    fun setSearchActive(active: Boolean) {
        isSearchActive.value = active
        if (!active) searchQuery.value = ""
    }

    fun setSearchQuery(query: String) {
        searchQuery.value = query
    }

    fun toggleMusicFavoritesOnly() {
        musicFavoritesOnly.update { !it }
    }

    fun toggleVideoFavoritesOnly() {
        videoFavoritesOnly.update { !it }
    }

    fun setSortOrder(order: SortOrder) {
        viewModelScope.launch { repository.setSortOrder(order) }
    }

    fun toggleDarkTheme() {
        viewModelScope.launch {
            repository.setDarkTheme(!uiState.value.darkTheme)
        }
    }

    fun clearBanner() {
        statusBanner.value = null
    }

    fun importPickedVideos(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            isScanning.value = true
            val result = repository.importPickedUris(uris, forcedType = MediaType.VIDEO)
            isScanning.value = false
            statusBanner.value = if (result.addedCount > 0) {
                "Added ${result.addedCount} video${if (result.addedCount == 1) "" else "s"} to your library"
            } else {
                "No playable video files found"
            }
        }
    }

    fun importPickedDocuments(uris: List<Uri>) {
        if (uris.isEmpty()) return
        viewModelScope.launch {
            isScanning.value = true
            val result = repository.importPickedUris(uris, forcedType = null)
            isScanning.value = false
            statusBanner.value = if (result.addedCount > 0) {
                "Added ${result.addedCount} media item${if (result.addedCount == 1) "" else "s"} to your library"
            } else {
                "No supported audio or video files selected"
            }
        }
    }

    fun linkMediaFolder(treeUri: Uri) {
        viewModelScope.launch {
            isScanning.value = true
            val result = repository.linkAndScanFolder(treeUri)
            isScanning.value = false
            val name = result.folderName ?: "Folder"
            statusBanner.value = "Linked \"$name\" (${result.addedCount} media files found)"
        }
    }

    fun rescanLinkedFolders() {
        viewModelScope.launch {
            isScanning.value = true
            val result = repository.rescanAllFolders()
            isScanning.value = false
            statusBanner.value = "Rescanned folders (${result.addedCount} media files indexed)"
        }
    }

    fun unlinkFolder(treeUri: String) {
        viewModelScope.launch {
            repository.unlinkFolder(treeUri)
            statusBanner.value = "Folder unlinked from library"
        }
    }

    fun handleExternalMediaUri(uri: Uri, onReadyToPlay: () -> Unit) {
        viewModelScope.launch {
            isScanning.value = true
            val item = repository.importAndGetSingleUri(uri)
            isScanning.value = false
            if (item != null) {
                playbackController.playMedia(item, listOf(item))
                onReadyToPlay()
            } else {
                statusBanner.value = "Unsupported media file"
            }
        }
    }

    fun playItem(item: MediaItemEntity, queue: List<MediaItemEntity>, resume: Boolean = false) {
        playbackController.playMedia(item, queue, resumeSavedPosition = resume)
    }

    fun playAll(items: List<MediaItemEntity>, shuffle: Boolean = false) {
        if (items.isEmpty()) return
        val list = if (shuffle) items.shuffled() else items
        playbackController.playMedia(list.first(), list)
    }

    fun toggleFavorite(item: MediaItemEntity) {
        viewModelScope.launch { repository.toggleFavorite(item) }
    }

    fun deleteMediaItem(item: MediaItemEntity) {
        viewModelScope.launch { repository.deleteMediaItem(item.id) }
    }

    fun createPlaylist(name: String, initialMediaId: Long? = null) {
        if (name.isBlank()) return
        viewModelScope.launch {
            val id = repository.createPlaylist(name)
            if (initialMediaId != null) {
                repository.addTrackToPlaylist(id, initialMediaId)
            }
            statusBanner.value = "Created playlist \"$name\""
        }
    }

    fun renamePlaylist(playlistId: Long, name: String) {
        if (name.isBlank()) return
        viewModelScope.launch { repository.renamePlaylist(playlistId, name) }
    }

    fun deletePlaylist(playlistId: Long) {
        viewModelScope.launch { repository.deletePlaylist(playlistId) }
    }

    fun addTrackToPlaylist(playlistId: Long, mediaId: Long) {
        viewModelScope.launch {
            repository.addTrackToPlaylist(playlistId, mediaId)
            statusBanner.value = "Added to playlist"
        }
    }

    fun removeTrackFromPlaylist(playlistId: Long, mediaId: Long) {
        viewModelScope.launch { repository.removeTrackFromPlaylist(playlistId, mediaId) }
    }

    private fun applyFilterAndSort(
        items: List<MediaItemEntity>,
        query: String,
        favoritesOnly: Boolean,
        sortOrder: SortOrder
    ): List<MediaItemEntity> {
        val trimmed = query.trim().lowercase()
        val filtered = items.filter { item ->
            val matchesFav = !favoritesOnly || item.isFavorite
            val matchesQuery = trimmed.isEmpty() ||
                item.title.lowercase().contains(trimmed) ||
                item.artist.lowercase().contains(trimmed) ||
                item.album.lowercase().contains(trimmed)
            matchesFav && matchesQuery
        }
        return when (sortOrder) {
            SortOrder.RECENT -> filtered.sortedByDescending { it.dateAdded }
            SortOrder.TITLE -> filtered.sortedBy { it.title.lowercase() }
            SortOrder.DURATION -> filtered.sortedByDescending { it.durationMs }
        }
    }
}
