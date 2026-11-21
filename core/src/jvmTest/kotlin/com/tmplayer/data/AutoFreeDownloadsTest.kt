package com.tmplayer.data

import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCoroutinesApi::class)
class AutoFreeDownloadsTest {

    private val mb = 1024L * 1024

    private fun download(messageId: Long, sizeMb: Long) = ResumeRecord(
        chatId = -100L, messageId = messageId, fileId = messageId.toInt(), title = "Ep $messageId",
        chatTitle = "Show", sizeBytes = sizeMb * mb, durationSec = 1_400, positionMs = 0,
        durationMs = 0, updatedAt = 0,
    )

    private fun mark(messageId: Long, watchedAt: Long = messageId) = WatchedRecord(
        chatId = -100L, messageId = messageId, fileId = messageId.toInt(), title = "Ep $messageId",
        chatTitle = "Show", sizeBytes = 1_000, durationSec = 1_400, watchedAt = watchedAt, manual = true,
    )

    private fun marks(vararg ids: Long) = ids.associate { mark(it).key to mark(it) }

    /** A running watcher over fake flows, recording what it deleted. */
    private class Rig(
        on: Boolean,
        initial: Map<String, WatchedRecord>,
        initialDownloads: List<ResumeRecord>,
        var deleteWorks: Boolean = true,
        var busy: Set<Long> = emptySet(),
        var playing: Set<Long> = emptySet(),
    ) {
        val enabled = MutableStateFlow(on)
        val watched = MutableStateFlow(initial)
        val downloads = MutableStateFlow(initialDownloads)
        val deleted = mutableListOf<Long>()
        val watcher = AutoFreeDownloads(
            enabled = enabled,
            watched = watched,
            downloads = downloads,
            capBytes = 500 * 1024L * 1024,
            busy = { it.messageId in busy },
            playing = { it.messageId in playing },
            delete = { record ->
                if (deleteWorks) {
                    deleted += record.messageId
                    downloads.value = downloads.value - record
                }
                deleteWorks
            },
        )
    }

    @Test
    fun `under the cap nothing is deleted`() = runTest {
        val rig = Rig(on = true, initial = marks(1, 2), initialDownloads = listOf(download(1, 200), download(2, 200)))
        val job = launch { rig.watcher.run() }
        runCurrent()
        assertTrue(rig.deleted.isEmpty())
        job.cancel()
    }

    @Test
    fun `over the cap the oldest watched goes first, only what the overage needs`() = runTest {
        val rig = Rig(
            on = true, initial = marks(1, 2, 3),
            initialDownloads = listOf(download(1, 300), download(2, 300), download(3, 100)),
        )
        val job = launch { rig.watcher.run() }
        runCurrent()
        assertEquals(listOf(1L), rig.deleted)
        job.cancel()
    }

    @Test
    fun `the oldest watched is picked even when it is not first in the list`() {
        val watched = listOf(mark(1, watchedAt = 2), mark(2, watchedAt = 1)).associateBy { it.key }
        val due = AutoFreeDownloads.due(
            capBytes = 500 * mb,
            records = listOf(download(1, 300), download(2, 300)),
            watched = watched,
        )
        assertEquals(listOf(2L), due.map { it.messageId })
    }

    @Test
    fun `an unwatched download is never deleted, even when it alone is over the cap`() {
        val due = AutoFreeDownloads.due(
            capBytes = 500 * mb,
            records = listOf(download(1, 600)),
            watched = emptyMap(),
        )
        assertTrue(due.isEmpty())
    }

    @Test
    fun `a download still being fetched or playing now is kept`() {
        val watched = marks(1)
        val records = listOf(download(1, 600))
        assertTrue(AutoFreeDownloads.due(500 * mb, records, watched, busy = { true }).isEmpty())
        assertTrue(AutoFreeDownloads.due(500 * mb, records, watched, playing = { true }).isEmpty())
    }

    @Test
    fun `nothing is deleted while the setting is off`() = runTest {
        val rig = Rig(on = false, initial = marks(1), initialDownloads = listOf(download(1, 600)))
        val job = launch { rig.watcher.run() }
        runCurrent()
        assertTrue(rig.deleted.isEmpty())
        job.cancel()
    }

    @Test
    fun `a file that would not go is left for the next change`() = runTest {
        val rig = Rig(on = true, initial = marks(1), initialDownloads = listOf(download(1, 600)), deleteWorks = false)
        val job = launch { rig.watcher.run() }
        runCurrent()
        assertTrue(rig.deleted.isEmpty())
        rig.deleteWorks = true
        rig.watched.value = marks(1, 2)
        runCurrent()
        assertEquals(listOf(1L), rig.deleted)
        job.cancel()
    }

    @Test
    fun `the cap is the cache budget, 500 MB on a phone and 200 MB on a television`() {
        assertEquals(500 * mb, AutoFreeDownloads.capBytes(false))
        assertEquals(200 * mb, AutoFreeDownloads.capBytes(true))
    }
}
