package com.example.playback

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.core.content.ContextCompat
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.example.data.model.MediaItemEntity
import com.example.data.model.MediaType
import com.example.data.repository.MediaRepository
import com.google.common.util.concurrent.ListenableFuture
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.io.File

data class PlaybackUiState(
    val currentItem: MediaItemEntity? = null,
    val queue: List<MediaItemEntity> = emptyList(),
    val currentIndex: Int = -1,
    val isPlaying: Boolean = false,
    val isBuffering: Boolean = false,
    val positionMs: Long = 0L,
    val durationMs: Long = 0L,
    val playbackSpeed: Float = 1.0f,
    val shuffleEnabled: Boolean = false,
    val repeatMode: Int = Player.REPEAT_MODE_OFF,
    val sleepTimerRemainingMs: Long? = null,
    val errorMessage: String? = null
)

class PlaybackController(
    private val context: Context,
    private val repository: MediaRepository
) {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    private var controllerFuture: ListenableFuture<MediaController>? = null
    private var mediaController: MediaController? = null

    private val _player = MutableStateFlow<Player?>(null)
    val player: StateFlow<Player?> = _player.asStateFlow()

    private val _state = MutableStateFlow(PlaybackUiState())
    val state: StateFlow<PlaybackUiState> = _state.asStateFlow()

    private var queueMap: MutableMap<String, MediaItemEntity> = mutableMapOf()
    private var positionJob: Job? = null
    private var sleepTimerJob: Job? = null
    private var pendingPlayAction: (() -> Unit)? = null
    private var initialSpeed: Float = 1.0f
    private var initialShuffle: Boolean = false
    private var initialRepeatMode: Int = Player.REPEAT_MODE_OFF
    private var initialPrefsApplied: Boolean = false
    private var initialSpeed: Float = 1.0f
    private var initialShuffle: Boolean = false
    private var initialRepeatMode: Int = Player.REPEAT_MODE_OFF
    private var initialPrefsApplied: Boolean = false

    private val playerListener = object : Player.Listener {
        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _state.update { it.copy(isPlaying = isPlaying) }
            if (isPlaying) {
                startPositionTicker()
            } else {
                saveCurrentProgress()
                stopPositionTicker()
            }
        }

        override fun onPlaybackStateChanged(playbackState: Int) {
            val buffering = playbackState == Player.STATE_BUFFERING
            _state.update {
                it.copy(
                    isBuffering = buffering,
                    durationMs = mediaController?.duration?.coerceAtLeast(0L)
                        ?: it.currentItem?.durationMs ?: 0L
                )
            }
        }

        override fun onMediaItemTransition(mediaItem: MediaItem?, reason: Int) {
            saveCurrentProgress()
            val entity = mediaItem?.mediaId?.let { queueMap[it] }
            val controller = mediaController
            _state.update {
                it.copy(
                    currentItem = entity ?: it.currentItem,
                    currentIndex = controller?.currentMediaItemIndex ?: it.currentIndex,
                    positionMs = controller?.currentPosition?.coerceAtLeast(0L) ?: 0L,
                    durationMs = controller?.duration?.coerceAtLeast(0L)
                        ?: entity?.durationMs ?: 0L,
                    errorMessage = null
                )
            }
            if (entity != null) {
                scope.launch {
                    repository.recordPlaybackProgress(entity.id, controller?.currentPosition ?: 0L)
                }
            }
        }

        override fun onShuffleModeEnabledChanged(shuffleModeEnabled: Boolean) {
            _state.update { it.copy(shuffleEnabled = shuffleModeEnabled) }
        }

        override fun onRepeatModeChanged(repeatMode: Int) {
            _state.update { it.copy(repeatMode = repeatMode) }
        }

        override fun onPlayerError(error: PlaybackException) {
            _state.update {
                it.copy(
                    isPlaying = false,
                    errorMessage = error.localizedMessage ?: "Unable to play this local file."
                )
            }
        }
    }

    fun connect() {
        if (controllerFuture != null) return
        val sessionToken = SessionToken(context, ComponentName(context, PlaybackService::class.java))
        val future = MediaController.Builder(context, sessionToken).buildAsync()
        controllerFuture = future
        future.addListener(
            {
                runCatching { future.get() }.onSuccess { controller ->
                    mediaController = controller
                    _player.value = controller
                    controller.addListener(playerListener)
                    syncFromController(controller)
                    pendingPlayAction?.invoke()
                    pendingPlayAction = null
                }
            },
            ContextCompat.getMainExecutor(context)
        )
    }

    fun disconnect() {
        saveCurrentProgress()
        stopPositionTicker()
        mediaController?.removeListener(playerListener)
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        mediaController = null
        _player.value = null
    }

    private fun syncFromController(controller: MediaController) {
        if (!initialPrefsApplied && controller.mediaItemCount == 0) {
            controller.setPlaybackSpeed(initialSpeed)
            controller.shuffleModeEnabled = initialShuffle
            controller.repeatMode = initialRepeatMode
            initialPrefsApplied = true
        }
        val currentId = controller.currentMediaItem?.mediaId
        val matched = currentId?.let { queueMap[it] }
        _state.update {
            it.copy(
                currentItem = matched ?: it.currentItem,
                currentIndex = controller.currentMediaItemIndex,
                isPlaying = controller.isPlaying,
                positionMs = controller.currentPosition.coerceAtLeast(0L),
                durationMs = controller.duration.coerceAtLeast(0L),
                shuffleEnabled = controller.shuffleModeEnabled,
                repeatMode = controller.repeatMode,
                playbackSpeed = controller.playbackParameters.speed
            )
        }
        if (controller.isPlaying) startPositionTicker()
    }

    fun playMedia(
        item: MediaItemEntity,
        queue: List<MediaItemEntity> = listOf(item),
        resumeSavedPosition: Boolean = false
    ) {
        val effectiveQueue = if (queue.any { it.id == item.id }) queue else listOf(item) + queue
        val startIndex = effectiveQueue.indexOfFirst { it.id == item.id }.coerceAtLeast(0)

        val execute = {
            val controller = mediaController
            if (controller != null) {
                queueMap.clear()
                effectiveQueue.forEach { queueMap[it.id.toString()] = it }

                val mediaItems = effectiveQueue.map { toMedia3Item(it) }
                val startPos = if (resumeSavedPosition && item.mediaType == MediaType.VIDEO &&
                    item.lastPositionMs > 3000L && item.durationMs > 10000L &&
                    item.lastPositionMs < item.durationMs - 5000L
                ) {
                    item.lastPositionMs
                } else {
                    0L
                }

                controller.setMediaItems(mediaItems, startIndex, startPos)
                controller.prepare()
                controller.play()

                _state.update {
                    it.copy(
                        currentItem = item,
                        queue = effectiveQueue,
                        currentIndex = startIndex,
                        positionMs = startPos,
                        durationMs = item.durationMs,
                        errorMessage = null
                    )
                }

                scope.launch {
                    repository.recordPlaybackProgress(item.id, startPos)
                }
            }
        }

        if (mediaController != null) {
            execute()
        } else {
            pendingPlayAction = execute
            connect()
        }
    }

    fun playNextInQueue(item: MediaItemEntity) {
        val controller = mediaController
        if (controller == null || controller.mediaItemCount == 0) {
            playMedia(item, listOf(item))
            return
        }
        val insertIndex = (controller.currentMediaItemIndex + 1).coerceAtMost(controller.mediaItemCount)
        queueMap[item.id.toString()] = item
        controller.addMediaItem(insertIndex, toMedia3Item(item))
        val updatedQueue = _state.value.queue.toMutableList().apply {
            add(insertIndex.coerceAtMost(size), item)
        }
        _state.update { it.copy(queue = updatedQueue) }
    }

    fun addToQueue(item: MediaItemEntity) {
        val controller = mediaController
        if (controller == null || controller.mediaItemCount == 0) {
            playMedia(item, listOf(item))
            return
        }
        queueMap[item.id.toString()] = item
        controller.addMediaItem(toMedia3Item(item))
        _state.update { it.copy(queue = it.queue + item) }
    }

    fun removeFromQueue(index: Int) {
        val controller = mediaController ?: return
        val currentList = _state.value.queue
        if (index !in currentList.indices || index == controller.currentMediaItemIndex) return
        controller.removeMediaItem(index)
        val updated = currentList.toMutableList().apply { removeAt(index) }
        _state.update {
            it.copy(
                queue = updated,
                currentIndex = controller.currentMediaItemIndex
            )
        }
    }

    fun skipToQueueIndex(index: Int) {
        val controller = mediaController ?: return
        if (index in 0 until controller.mediaItemCount) {
            controller.seekToDefaultPosition(index)
            controller.play()
        }
    }

    fun togglePlayPause() {
        val controller = mediaController ?: return
        if (controller.isPlaying) {
            controller.pause()
        } else {
            if (controller.playbackState == Player.STATE_ENDED) {
                controller.seekTo(0L)
            }
            controller.play()
        }
    }

    fun seekTo(positionMs: Long) {
        val controller = mediaController ?: return
        val clamped = positionMs.coerceAtLeast(0L)
        controller.seekTo(clamped)
        _state.update { it.copy(positionMs = clamped) }
    }

    fun seekBy(deltaMs: Long) {
        val controller = mediaController ?: return
        val duration = controller.duration.takeIf { it > 0 } ?: Long.MAX_VALUE
        val target = (controller.currentPosition + deltaMs).coerceIn(0L, duration)
        seekTo(target)
    }

    fun skipNext() {
        val controller = mediaController ?: return
        if (controller.hasNextMediaItem()) {
            controller.seekToNextMediaItem()
            controller.play()
        }
    }

    fun skipPrevious() {
        val controller = mediaController ?: return
        if (controller.currentPosition > 3000L) {
            controller.seekTo(0L)
        } else if (controller.hasPreviousMediaItem()) {
            controller.seekToPreviousMediaItem()
            controller.play()
        } else {
            controller.seekTo(0L)
        }
    }

    fun toggleShuffle() {
        val controller = mediaController ?: return
        val next = !controller.shuffleModeEnabled
        controller.shuffleModeEnabled = next
        scope.launch { repository.setShuffleEnabled(next) }
    }

    fun cycleRepeatMode() {
        val controller = mediaController ?: return
        val next = when (controller.repeatMode) {
            Player.REPEAT_MODE_OFF -> Player.REPEAT_MODE_ALL
            Player.REPEAT_MODE_ALL -> Player.REPEAT_MODE_ONE
            else -> Player.REPEAT_MODE_OFF
        }
        controller.repeatMode = next
        scope.launch { repository.setRepeatMode(next) }
    }

    fun setPlaybackSpeed(speed: Float) {
        val controller = mediaController ?: return
        controller.setPlaybackSpeed(speed)
        _state.update { it.copy(playbackSpeed = speed) }
        scope.launch { repository.setPlaybackSpeed(speed) }
    }

    fun applyInitialPreferences(speed: Float, shuffle: Boolean, repeatMode: Int) {
        initialSpeed = speed
        initialShuffle = shuffle
        initialRepeatMode = repeatMode
        val controller = mediaController
        if (controller != null && !initialPrefsApplied) {
            controller.setPlaybackSpeed(speed)
            controller.shuffleModeEnabled = shuffle
            controller.repeatMode = repeatMode
            initialPrefsApplied = true
        }
        _state.update {
            it.copy(
                playbackSpeed = speed,
                shuffleEnabled = shuffle,
                repeatMode = repeatMode
            )
        }
    }

    fun startSleepTimer(minutes: Int) {
        sleepTimerJob?.cancel()
        var remaining = minutes * 60_000L
        _state.update { it.copy(sleepTimerRemainingMs = remaining) }
        sleepTimerJob = scope.launch {
            while (remaining > 0L) {
                delay(1000L)
                remaining -= 1000L
                _state.update { it.copy(sleepTimerRemainingMs = remaining.coerceAtLeast(0L)) }
            }
            mediaController?.pause()
            _state.update { it.copy(sleepTimerRemainingMs = null) }
        }
    }

    fun cancelSleepTimer() {
        sleepTimerJob?.cancel()
        sleepTimerJob = null
        _state.update { it.copy(sleepTimerRemainingMs = null) }
    }

    fun pauseIfVideo() {
        val current = _state.value.currentItem ?: return
        if (current.mediaType == MediaType.VIDEO) {
            mediaController?.pause()
        }
    }

    fun clearError() {
        _state.update { it.copy(errorMessage = null) }
    }

    private fun startPositionTicker() {
        if (positionJob?.isActive == true) return
        positionJob = scope.launch {
            var ticks = 0
            while (true) {
                val controller = mediaController
                if (controller != null) {
                    val pos = controller.currentPosition.coerceAtLeast(0L)
                    val dur = controller.duration.coerceAtLeast(0L)
                    _state.update {
                        it.copy(
                            positionMs = pos,
                            durationMs = if (dur > 0L) dur else it.durationMs
                        )
                    }
                    ticks++
                    if (ticks % 20 == 0) {
                        saveCurrentProgress()
                    }
                }
                delay(250L)
            }
        }
    }

    private fun stopPositionTicker() {
        positionJob?.cancel()
        positionJob = null
    }

    private fun saveCurrentProgress() {
        val controller = mediaController ?: return
        val current = _state.value.currentItem ?: return
        val pos = controller.currentPosition.coerceAtLeast(0L)
        scope.launch {
            repository.recordPlaybackProgress(current.id, pos)
        }
    }

    private fun toMedia3Item(entity: MediaItemEntity): MediaItem {
        val artUri = entity.thumbnailPath?.let { path ->
            val file = File(path)
            if (file.exists()) Uri.fromFile(file) else null
        }
        val metadata = MediaMetadata.Builder()
            .setTitle(entity.title)
            .setArtist(entity.artist)
            .setAlbumTitle(entity.album)
            .apply { if (artUri != null) setArtworkUri(artUri) }
            .build()

        return MediaItem.Builder()
            .setMediaId(entity.id.toString())
            .setUri(Uri.parse(entity.uriString))
            .setMediaMetadata(metadata)
            .build()
    }
}
