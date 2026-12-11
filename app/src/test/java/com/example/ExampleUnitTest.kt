package com.example

import com.example.ui.util.formatCodecExtension
import com.example.ui.util.formatDuration
import com.example.ui.util.formatFileSize
import com.example.ui.util.formatResolutionBadge
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ExampleUnitTest {
    @Test
    fun formatDuration_formatsMinutesAndHours() {
        assertEquals("0:00", formatDuration(0L))
        assertEquals("0:45", formatDuration(45_000L))
        assertEquals("3:05", formatDuration(185_000L))
        assertEquals("1:02:03", formatDuration(3_723_000L))
    }

    @Test
    fun formatResolutionBadge_returnsExpectedLabels() {
        assertNull(formatResolutionBadge(0, 0))
        assertEquals("720p", formatResolutionBadge(1280, 720))
        assertEquals("1080p", formatResolutionBadge(1920, 1080))
        assertEquals("4K", formatResolutionBadge(3840, 2160))
    }

    @Test
    fun formatCodecAndSize_returnsReadableLabels() {
        assertEquals("MP3", formatCodecExtension("audio/mpeg"))
        assertEquals("MP4", formatCodecExtension("video/mp4"))
        assertEquals("FLAC", formatCodecExtension("audio/flac"))
        assertEquals("1.5 MB", formatFileSize((1.5 * 1024 * 1024).toLong()))
    }
}
