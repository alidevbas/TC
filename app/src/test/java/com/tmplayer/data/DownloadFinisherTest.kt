package com.tmplayer.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.File

/**
 * The last stage of a download: a finished file stays in the app, is recorded with no path,
 * and nothing moves it anywhere.
 */
class DownloadFinisherTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val settings by lazy {
        SettingsStore(SettingsStore.openDataStore(File(folder.root, "prefs/${SettingsStore.FILE_NAME}")))
    }
    private val cache by lazy { File(folder.root, "cache/videos").apply { mkdirs() } }

    private fun request(fileId: Int, title: String = "Episode $fileId") = DownloadRequest(
        fileId = fileId,
        title = title,
        sizeBytes = 0,
        chatId = -100L,
        messageId = fileId.toLong(),
        chatTitle = "Chat",
        durationSec = 60,
        mimeType = "video/x-matroska",
        fileName = "Episode.$fileId.mkv",
    )

    private fun cached(fileId: Int, bytes: Int = 64): File =
        File(cache, "$fileId.mkv").apply { writeBytes(ByteArray(bytes) { it.toByte() }) }

    @Test
    fun `a finished file stays in the app, is recorded with no path, and the cache record goes`() = runBlocking {
        val source = cached(1)
        settings.rememberCachedVideo(request(1).item(), "Chat")

        val outcome = DownloadFinisher(settings, { source.path }).finish(request(1))

        assertEquals(DownloadFinisher.Outcome.Kept, outcome)
        assertTrue(source.isFile)
        val record = settings.downloadRecord(-100L, 1L)!!
        assertNull(record.localPath)
        assertEquals(64L, record.sizeBytes)
        assertTrue(settings.cachedVideosNow().none { it.messageId == 1L })
    }

    @Test
    fun `a file TDLib cannot find is a failure that leaves nothing recorded`() = runBlocking {
        val outcome = DownloadFinisher(settings, { null }).finish(request(3))

        assertEquals(DownloadFinisher.Outcome.Failed(DownloadFinisher.NOT_FOUND), outcome)
        assertNull(settings.downloadRecord(-100L, 3L))
    }

    @Test
    fun `a path to a file that is gone is a failure that leaves nothing recorded`() = runBlocking {
        val outcome = DownloadFinisher(settings, { File(cache, "gone.mkv").path }).finish(request(4))

        assertEquals(DownloadFinisher.Outcome.Failed(DownloadFinisher.NOT_FOUND), outcome)
        assertNull(settings.downloadRecord(-100L, 4L))
    }

    @Test
    fun `a refused download leaves the file in the cache and nothing recorded`() = runBlocking {
        val source = cached(5)

        val outcome = DownloadFinisher(settings, { source.path }, { _, _ -> false }).finish(request(5))

        assertEquals(DownloadFinisher.Outcome.Failed(ContentProtection.NOT_SAVABLE), outcome)
        assertTrue(source.isFile)
        assertNull(settings.downloadRecord(-100L, 5L))
    }

    @Test
    fun `finishing twice records the same download once`() = runBlocking {
        val source = cached(6)
        val finisher = DownloadFinisher(settings, { source.path })

        assertEquals(DownloadFinisher.Outcome.Kept, finisher.finish(request(6)))
        assertEquals(DownloadFinisher.Outcome.Kept, finisher.finish(request(6)))

        val record = settings.downloadRecord(-100L, 6L)!!
        assertNull(record.localPath)
        assertEquals(64L, record.sizeBytes)
    }
}
