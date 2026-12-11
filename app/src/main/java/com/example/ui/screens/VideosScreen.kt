package com.example.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Favorite
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.VideoLibrary
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.data.model.MediaItemEntity
import com.example.data.model.SortOrder
import com.example.playback.PlaybackUiState
import com.example.ui.components.EmptyLibraryHero
import com.example.ui.components.LiquidGlassPill
import com.example.ui.components.StudioTopHeader
import com.example.ui.components.VideoGridCard
import com.example.ui.viewmodel.LibraryUiState

@Composable
fun VideosScreen(
    uiState: LibraryUiState,
    playbackState: PlaybackUiState,
    bottomContentPadding: Dp,
    onToggleSearch: (Boolean) -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSortSelected: (SortOrder) -> Unit,
    onToggleTheme: () -> Unit,
    onToggleFavoritesOnly: () -> Unit,
    onOpenAddMedia: () -> Unit,
    onPickVideos: () -> Unit,
    onPickAudioFiles: () -> Unit,
    onLinkFolder: () -> Unit,
    onPlayVideo: (MediaItemEntity, List<MediaItemEntity>) -> Unit,
    onPlayAll: (List<MediaItemEntity>) -> Unit,
    onToggleFavorite: (MediaItemEntity) -> Unit,
    onAddToQueue: (MediaItemEntity) -> Unit,
    onRequestAddToPlaylist: (MediaItemEntity) -> Unit,
    onRemoveVideo: (MediaItemEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxSize()) {
        StudioTopHeader(
            title = "Videos",
            searchQuery = uiState.searchQuery,
            isSearchActive = uiState.isSearchActive,
            sortOrder = uiState.sortOrder,
            darkTheme = uiState.darkTheme,
            onToggleSearch = onToggleSearch,
            onSearchQueryChange = onSearchQueryChange,
            onSortSelected = onSortSelected,
            onToggleTheme = onToggleTheme,
            onOpenAddMedia = onOpenAddMedia
        )

        if (uiState.isScanning) {
            LinearProgressIndicator(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 4.dp)
            )
        }

        if (uiState.videos.isEmpty()) {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 172.dp),
                contentPadding = PaddingValues(bottom = bottomContentPadding + 16.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    if (uiState.searchQuery.isNotBlank() || uiState.videoFavoritesOnly) {
                        Column(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(40.dp),
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Text("No matching videos", style = MaterialTheme.typography.titleLarge)
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = "Try clearing your search or favorites filter.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    } else {
                        EmptyLibraryHero(
                            isVideoMode = true,
                            onPickVideos = onPickVideos,
                            onPickAudioFiles = onPickAudioFiles,
                            onLinkFolder = onLinkFolder
                        )
                    }
                }
            }
        } else {
            LazyVerticalGrid(
                columns = GridCells.Adaptive(minSize = 166.dp),
                contentPadding = PaddingValues(
                    start = 20.dp,
                    end = 20.dp,
                    top = 4.dp,
                    bottom = bottomContentPadding + 16.dp
                ),
                verticalArrangement = Arrangement.spacedBy(16.dp),
                horizontalArrangement = Arrangement.spacedBy(14.dp),
                modifier = Modifier.fillMaxSize()
            ) {
                item(span = { GridItemSpan(maxLineSpan) }) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        LiquidGlassPill(
                            shape = RoundedCornerShape(16.dp),
                            elevation = 4.dp,
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .clickable { onPlayAll(uiState.videos) }
                                .testTag("videos_play_all")
                        ) {
                            Row(
                                modifier = Modifier.align(Alignment.Center),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Watch All",
                                    style = MaterialTheme.typography.labelLarge,
                                    color = MaterialTheme.colorScheme.primary
                                )
                            }
                        }

                        LiquidGlassPill(
                            shape = RoundedCornerShape(16.dp),
                            elevation = 4.dp,
                            modifier = Modifier
                                .weight(1f)
                                .height(46.dp)
                                .clickable(onClick = onPickVideos)
                                .testTag("videos_pick_more")
                        ) {
                            Row(
                                modifier = Modifier.align(Alignment.Center),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    imageVector = Icons.Default.VideoLibrary,
                                    contentDescription = null,
                                    tint = MaterialTheme.colorScheme.onSurface,
                                    modifier = Modifier.size(17.dp)
                                )
                                Spacer(modifier = Modifier.width(6.dp))
                                Text(
                                    text = "Pick Videos",
                                    style = MaterialTheme.typography.labelLarge
                                )
                            }
                        }

                        LiquidGlassPill(
                            shape = CircleShape,
                            tint = if (uiState.videoFavoritesOnly) {
                                MaterialTheme.colorScheme.primary.copy(alpha = 0.22f)
                            } else {
                                Color.Unspecified
                            },
                            elevation = 4.dp,
                            modifier = Modifier
                                .size(46.dp)
                                .clickable(onClick = onToggleFavoritesOnly)
                                .testTag("video_favorites_filter")
                        ) {
                            Icon(
                                imageVector = Icons.Default.Favorite,
                                contentDescription = "Filter favorites",
                                tint = if (uiState.videoFavoritesOnly) {
                                    MaterialTheme.colorScheme.primary
                                } else {
                                    MaterialTheme.colorScheme.onSurfaceVariant
                                },
                                modifier = Modifier
                                    .align(Alignment.Center)
                                    .size(18.dp)
                            )
                        }
                    }
                }

                items(uiState.videos, key = { it.id }) { video ->
                    VideoGridCard(
                        item = video,
                        isActive = playbackState.currentItem?.id == video.id,
                        onClick = { onPlayVideo(video, uiState.videos) },
                        onToggleFavorite = { onToggleFavorite(video) },
                        onAddToQueue = { onAddToQueue(video) },
                        onAddToPlaylist = { onRequestAddToPlaylist(video) },
                        onRemove = { onRemoveVideo(video) }
                    )
                }
            }
        }
    }
}
