package com.tmplayer.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TrackClassifierTest {

    private fun candidate(
        isAudio: Boolean = true,
        durationSeconds: Long = 215,
    ) = TrackCandidate(isAudio, durationSeconds)

    private fun item(
        title: String = "Song",
        fileName: String = "Band - Song.mp3",
        durationSec: Int = 215,
        mimeType: String = "audio/mpeg",
    ) = MediaItem(
        chatId = 1,
        messageId = 2,
        fileId = 3,
        title = title,
        sizeBytes = 1000,
        durationSec = durationSec,
        mimeType = mimeType,
        thumbnailFileId = 0,
        miniThumbnail = null,
        date = 0,
        fileName = fileName,
    )

    @Test
    fun `an audio file with a length is a track`() {
        assertTrue(isTrack(candidate()))
    }

    @Test
    fun `a 0 second audio file is not a track`() {
        assertFalse(isTrack(candidate(durationSeconds = 0)))
    }

    @Test
    fun `a negative duration is not a track`() {
        assertFalse(isTrack(candidate(durationSeconds = -5)))
    }

    @Test
    fun `a non-audio file is not a track even with a length`() {
        assertFalse(isTrack(candidate(isAudio = false, durationSeconds = 215)))
    }

    @Test
    fun `an audio ogg item is a track by mime and duration`() {
        // A voice note arrives as audio/ogg too: the classifier cannot tell it from music, and
        // does not try. The mapper is what keeps voice notes out, by mapping only MessageAudio.
        assertTrue(isTrack(item(mimeType = "audio/ogg", durationSec = 12, fileName = "Voice.ogg").toTrackCandidate()))
    }

    @Test
    fun `a video is not a track`() {
        assertFalse(isTrack(item(mimeType = "video/mp4").toTrackCandidate()))
    }

    @Test
    fun `a file of another kind is not a track`() {
        assertFalse(isTrack(item(mimeType = "application/octet-stream").toTrackCandidate()))
    }

    @Test
    fun `an uppercase audio mime type is not a track`() {
        // The mime type is Telegram's own, lower case, and the check reads it as it comes.
        assertFalse(isTrack(item(mimeType = "Audio/MPEG").toTrackCandidate()))
    }

    @Test
    fun `tracks keeps only the tracks, newest first as the list came`() {
        val track = item(fileName = "Band - Song.mp3")
        val video = item(title = "clip.mp4", fileName = "clip.mp4", mimeType = "video/mp4")
        val older = item(title = "Old", fileName = "Band - Old.mp3", durationSec = 180)
        val kept = listOf(track, video, older).tracks()
        assertEquals(listOf(track, older), kept)
    }

    @Test
    fun `tracks of a list with no tracks is empty`() {
        val video = item(title = "clip.mp4", fileName = "clip.mp4", mimeType = "video/mp4")
        assertTrue(listOf(video).tracks().isEmpty())
    }

    @Test
    fun `performer comes from the file name before the dash`() {
        assertEquals("Band", item().trackPerformer())
    }

    @Test
    fun `title comes from the file name after the dash, without the extension`() {
        assertEquals("Song", item().trackTitle())
    }

    @Test
    fun `no dash in the name means no performer and the name is the title`() {
        val only = item(fileName = "Song.mp3", title = "Song.mp3")
        assertEquals("", only.trackPerformer())
        assertEquals("Song", only.trackTitle())
    }

    @Test
    fun `performer and title come from the title when the file name names none`() {
        val named = item(title = "Band - Song", fileName = "audio_123.ogg")
        assertEquals("Band", named.trackPerformer())
        assertEquals("Song", named.trackTitle())
    }

    @Test
    fun `an en dash separates performer and title too`() {
        val dashed = item(fileName = "Band \u2013 Song.mp3", title = "Band \u2013 Song.mp3")
        assertEquals("Band", dashed.trackPerformer())
        assertEquals("Song", dashed.trackTitle())
    }

    @Test
    fun `a title of its own beats a made-up file name`() {
        val titled = item(title = "Song (Remastered)", fileName = "audio_123.mp3")
        assertEquals("Song (Remastered)", titled.trackTitle())
    }

    @Test
    fun `an unknown extension is kept on the title`() {
        val kept = item(fileName = "Song.backup", title = "Song.backup")
        assertEquals("Song.backup", kept.trackTitle())
    }

    @Test
    fun `a track matches a word in its title, performer or file name`() {
        val track = item()
        assertTrue(track.matchesMusicQuery("song"))
        assertTrue(track.matchesMusicQuery("BAND"))
        assertTrue(track.matchesMusicQuery("mp3"))
        assertFalse(track.matchesMusicQuery("other"))
        assertFalse(track.matchesMusicQuery("flac"))
    }
}
