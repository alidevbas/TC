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
 * The last stage of a download: a finished file moves into the Downloads folder and is
 * recorded by path, so it opens offline after a restart with no Telegram round trip.
 */
class DownloadFinisherTest {

    @get:Rule
    val folder = TemporaryFolder()

    private val settings by lazy {
        SettingsStore(SettingsStore.openDataStore(File(folder.root, "prefs/${SettingsStore.FILE_NAME}")))
    }
    private val cache by lazy { File(folder.root, "cache/videos").apply { mkdirs() } }
    private val downloads by lazy { File(folder.root, "downloads") }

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
    fun `a finished file moves into Downloads, is recorded by path, and the cache record goes`() = runBlocking {
        val source = cached(1)
        settings.rememberCachedVideo(request(1).item(), "Chat")

        val outcome = DownloadFinisher(settings, { downloads }, { source.path }).finish(request(1))

        assertEquals(DownloadFinisher.Outcome.Kept, outcome)
        assertTrue(!source.exists())
        val record = settings.downloadRecord(-100L, 1L)!!
        assertTrue(record.localPath!!.startsWith(downloads.absolutePath))
        assertTrue(File(record.localPath!!).isFile)
        assertEquals(64L, record.sizeBytes)
        assertTrue(settings.cachedVideosNow().none { it.messageId == 1L })
    }

    @Test
    fun `a file TDLib cannot find is a failure that leaves nothing recorded`() = runBlocking {
        val outcome = DownloadFinisher(settings, { downloads }, { null }).finish(request(3))

        assertEquals(DownloadFinisher.Outcome.Failed(DownloadFinisher.NOT_FOUND), outcome)
        assertNull(settings.downloadRecord(-100L, 3L))
    }

    @Test
    fun `a path to a file that is gone is a failure that leaves nothing recorded`() = runBlocking {
        val outcome = DownloadFinisher(settings, { downloads }, { File(cache, "gone.mkv").path }).finish(request(4))

        assertEquals(DownloadFinisher.Outcome.Failed(DownloadFinisher.NOT_FOUND), outcome)
        assertNull(settings.downloadRecord(-100L, 4L))
    }

    @Test
    fun `a refused download leaves the file in the cache and nothing recorded`() = runBlocking {
        val source = cached(5)

        val outcome = DownloadFinisher(settings, { downloads }, { source.path }, { _, _ -> false }).finish(request(5))

        assertEquals(DownloadFinisher.Outcome.Failed(ContentProtection.NOT_SAVABLE), outcome)
        assertTrue(source.isFile)
        assertNull(settings.downloadRecord(-100L, 5L))
    }

    @Test
    fun `finishing twice records the same download once`() = runBlocking {
        val source = cached(6)
        val finisher = DownloadFinisher(settings, { downloads }, { source.path })

        assertEquals(DownloadFinisher.Outcome.Kept, finisher.finish(request(6)))
        assertEquals(DownloadFinisher.Outcome.Kept, finisher.finish(request(6)))

        val record = settings.downloadRecord(-100L, 6L)!!
        assertTrue(File(record.localPath!!).isFile)
        assertEquals(64L, record.sizeBytes)
    }
}
