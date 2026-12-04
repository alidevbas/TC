package com.tmplayer.data

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReelClassifierTest {

    private fun candidate(
        isVideo: Boolean = true,
        durationSeconds: Long = 30,
        width: Int = 1080,
        height: Int = 1920,
    ) = ReelCandidate(isVideo, durationSeconds, width, height)

    @Test
    fun `a 90 second vertical video is a reel`() {
        assertTrue(isReel(candidate(durationSeconds = 90)))
    }

    @Test
    fun `a 91 second vertical video is not a reel`() {
        assertFalse(isReel(candidate(durationSeconds = 91)))
    }

    @Test
    fun `a 1 second vertical video is a reel`() {
        assertTrue(isReel(candidate(durationSeconds = 1)))
    }

    @Test
    fun `a 0 second video is not a reel`() {
        assertFalse(isReel(candidate(durationSeconds = 0)))
    }

    @Test
    fun `a negative duration is not a reel`() {
        assertFalse(isReel(candidate(durationSeconds = -5)))
    }

    @Test
    fun `vertical 1080 by 1920 is a reel`() {
        assertTrue(isReel(candidate(width = 1080, height = 1920)))
    }

    @Test
    fun `square 1080 by 1080 is not a reel`() {
        assertFalse(isReel(candidate(width = 1080, height = 1080)))
    }

    @Test
    fun `landscape 1920 by 1080 is not a reel`() {
        assertFalse(isReel(candidate(width = 1920, height = 1080)))
    }

    @Test
    fun `a non-video is not a reel even when short and vertical`() {
        assertFalse(isReel(candidate(isVideo = false, durationSeconds = 10)))
    }

    @Test
    fun `a 90 second landscape video is not a reel`() {
        assertFalse(isReel(candidate(durationSeconds = 90, width = 1920, height = 1080)))
    }

    @Test
    fun `a 91 second square video is not a reel`() {
        assertFalse(isReel(candidate(durationSeconds = 91, width = 1080, height = 1080)))
    }

    @Test
    fun `no stated picture size is not a reel`() {
        assertFalse(isReel(candidate(width = 0, height = 1920)))
        assertFalse(isReel(candidate(width = 1080, height = 0)))
        assertFalse(isReel(candidate(width = 0, height = 0)))
    }

    @Test
    fun `a video sent as a file maps to a non-reel candidate`() {
        // A document video carries no duration and no dimensions: see MediaItem.
        val item = MediaItem(
            chatId = 1,
            messageId = 2,
            fileId = 3,
            title = "clip.mp4",
            sizeBytes = 1000,
            durationSec = 0,
            mimeType = "video/mp4",
            thumbnailFileId = 0,
            miniThumbnail = null,
            date = 0,
        )
        assertFalse(isReel(item.toReelCandidate()))
    }

    @Test
    fun `a short vertical MediaItem maps to a reel`() {
        val item = MediaItem(
            chatId = 1,
            messageId = 2,
            fileId = 3,
            title = "clip.mp4",
            sizeBytes = 1000,
            durationSec = 45,
            mimeType = "video/mp4",
            thumbnailFileId = 0,
            miniThumbnail = null,
            date = 0,
            width = 720,
            height = 1280,
        )
        assertTrue(isReel(item.toReelCandidate()))
    }

    @Test
    fun `a MediaItem whose mime type is not video maps to a non-reel`() {
        val item = MediaItem(
            chatId = 1,
            messageId = 2,
            fileId = 3,
            title = "clip.mp4",
            sizeBytes = 1000,
            durationSec = 45,
            mimeType = "application/octet-stream",
            thumbnailFileId = 0,
            miniThumbnail = null,
            date = 0,
            width = 720,
            height = 1280,
        )
        assertFalse(isReel(item.toReelCandidate()))
    }

    @Test
    fun `reels keeps only the reels, newest first as the list came`() {
        val reel = MediaItem(
            chatId = 1, messageId = 3, fileId = 3, title = "reel.mp4", sizeBytes = 1000,
            durationSec = 45, mimeType = "video/mp4", thumbnailFileId = 0, miniThumbnail = null,
            date = 0, width = 720, height = 1280,
        )
        val long = MediaItem(
            chatId = 1, messageId = 2, fileId = 2, title = "long.mp4", sizeBytes = 1000,
            durationSec = 600, mimeType = "video/mp4", thumbnailFileId = 0, miniThumbnail = null,
            date = 0, width = 720, height = 1280,
        )
        val olderReel = MediaItem(
            chatId = 1, messageId = 1, fileId = 1, title = "old.mp4", sizeBytes = 1000,
            durationSec = 10, mimeType = "video/mp4", thumbnailFileId = 0, miniThumbnail = null,
            date = 0, width = 720, height = 1280,
        )
        val kept = listOf(reel, long, olderReel).reels()
        assertTrue(kept.size == 2)
        assertTrue(kept.firstOrNull() == reel)
        assertTrue(kept.lastOrNull() == olderReel)
    }

    @Test
    fun `reels of a list with no reels is empty`() {
        val long = MediaItem(
            chatId = 1, messageId = 2, fileId = 2, title = "long.mp4", sizeBytes = 1000,
            durationSec = 600, mimeType = "video/mp4", thumbnailFileId = 0, miniThumbnail = null,
            date = 0, width = 720, height = 1280,
        )
        assertTrue(listOf(long).reels().isEmpty())
    }
}
