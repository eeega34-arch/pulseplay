package com.example.ui.util

import java.util.Locale

fun formatDuration(durationMs: Long): String {
    if (durationMs <= 0L) return "0:00"
    val totalSeconds = durationMs / 1000L
    val hours = totalSeconds / 3600L
    val minutes = (totalSeconds % 3600L) / 60L
    val seconds = totalSeconds % 60L
    return if (hours > 0L) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}

fun formatFileSize(bytes: Long): String {
    if (bytes <= 0L) return ""
    val kb = bytes / 1024.0
    val mb = kb / 1024.0
    val gb = mb / 1024.0
    return when {
        gb >= 1.0 -> String.format(Locale.US, "%.1f GB", gb)
        mb >= 1.0 -> String.format(Locale.US, "%.1f MB", mb)
        else -> String.format(Locale.US, "%.0f KB", kb)
    }
}

fun formatResolutionBadge(width: Int, height: Int): String? {
    val shortSide = minOf(width, height)
    if (shortSide <= 0) return null
    return when {
        shortSide >= 2160 -> "4K"
        shortSide >= 1440 -> "2K"
        shortSide >= 1080 -> "1080p"
        shortSide >= 720 -> "720p"
        shortSide >= 480 -> "480p"
        else -> "${shortSide}p"
    }
}

fun formatCodecExtension(mimeType: String): String {
    val sub = mimeType.substringAfter('/', "").uppercase(Locale.US)
    return when {
        sub.contains("MPEG") -> "MP3"
        sub.contains("MP4") -> "MP4"
        sub.contains("MATROSKA") -> "MKV"
        sub.contains("QUICKTIME") -> "MOV"
        sub.contains("FLAC") -> "FLAC"
        sub.contains("WAV") || sub.contains("X-WAV") -> "WAV"
        sub.contains("OGG") -> "OGG"
        sub.contains("WEBM") -> "WEBM"
        sub.contains("AAC") -> "AAC"
        sub.isNotBlank() && sub.length <= 5 -> sub
        else -> "MEDIA"
    }
}
