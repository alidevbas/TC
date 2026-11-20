package com.tmplayer.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeShelvesTest {

    private var nextId = 1L

    private fun video(chatId: Long, fileName: String, date: Int = nextId.toInt()) = MediaItem(
        chatId = chatId,
        messageId = nextId++,
        fileId = 1,
        title = fileName,
        sizeBytes = 1,
        durationSec = 60,
        mimeType = "video/mp4",
        thumbnailFileId = 0,
        miniThumbnail = null,
        date = date,
        fileName = fileName,
    )

    private fun film(chatId: Long) = video(chatId, "Dune (2021).mp4")

    private fun episode(chatId: Long) = video(chatId, "Show Name S01E01.mp4")

    private fun clip(chatId: Long) = video(chatId, "Holiday aa.mp4")

    private fun show(chatId: Long): ShelfEntry.Show {
        val ep = episode(chatId)
        return ShelfEntry.Show(
            Series("show-name", "Show Name", listOf(SeriesSeason(1, listOf(SeriesEpisode(ep, 1, 1))))),
        )
    }

    private fun resume(item: MediaItem) = ResumeRecord(
        chatId = item.chatId,
        messageId = item.messageId,
        fileId = 1,
        title = item.title,
        chatTitle = "",
        sizeBytes = 1,
        durationSec = 60,
        positionMs = 10_000,
        durationMs = 60_000,
        updatedAt = 0,
    )

    @Test
    fun `collect gathers a section across rows with each card once`() {
        val filmOne = film(1)
        val filmTwo = film(2)
        val rows = listOf(
            HomeRow.Chat(1, "One", listOf(ShelfEntry.File(filmOne), ShelfEntry.File(clip(1))), loaded = true),
            HomeRow.Chat(2, "Two", listOf(ShelfEntry.File(filmTwo), show(2)), loaded = true),
            HomeRow.Recent(listOf(ShelfEntry.File(filmOne), ShelfEntry.File(filmTwo)), loaded = true),
        )
        val movies = HomeSection.Movies.collect(rows)
        assertEquals(listOf("media-${filmOne.id}", "media-${filmTwo.id}"), movies.map { it.key })
        val series = HomeSection.Series.collect(rows)
        assertEquals(1, series.size)
        assertTrue(series.single() is ShelfEntry.Show)
    }

    @Test
    fun `collect all returns nothing and clips belong to neither shelf`() {
        val rows = listOf(
            HomeRow.Recent(listOf(ShelfEntry.File(clip(1))), loaded = true),
        )
        assertTrue(HomeSection.All.collect(rows).isEmpty())
        assertTrue(HomeSection.Movies.collect(rows).isEmpty())
        assertTrue(HomeSection.Series.collect(rows).isEmpty())
    }

    @Test
    fun `forChat keeps only that chat across row kinds`() {
        val filmOne = film(1)
        val filmTwo = film(2)
        val chatOne = HomeRow.Chat(1, "One", listOf(ShelfEntry.File(filmOne)), loaded = true)
        val chatTwo = HomeRow.Chat(2, "Two", listOf(ShelfEntry.File(filmTwo)), loaded = true)
        assertEquals(chatOne, chatOne.forChat(1))
        assertNull(chatOne.forChat(2))
        assertNull(chatTwo.forChat(1))
        val recent = HomeRow.Recent(
            listOf(ShelfEntry.File(filmOne), ShelfEntry.File(filmTwo), show(2)),
            loaded = true,
        )
        val kept = recent.forChat(2) as HomeRow.Recent
        assertEquals(listOf("media-${filmTwo.id}", "series-show-name"), kept.entries.map { it.key })
        val continued = HomeRow.Continue(listOf(resume(filmOne), resume(filmTwo)))
        val keptContinue = continued.forChat(1) as HomeRow.Continue
        assertEquals(listOf(filmOne.messageId), keptContinue.records.map { it.messageId })
        assertNull(continued.forChat(3))
    }

    @Test
    fun `forChat keeps a show whose episodes are in the chat`() {
        val row = HomeRow.Recent(listOf(show(2), ShelfEntry.File(film(1))), loaded = true)
        val kept = row.forChat(2) as HomeRow.Recent
        assertEquals(listOf("series-show-name"), kept.entries.map { it.key })
        assertNull(row.forChat(3))
    }

    @Test
    fun `categories list chats with videos or still loading`() {
        val rows = listOf(
            HomeRow.Chat(1, "One", listOf(ShelfEntry.File(film(1))), loaded = true),
            HomeRow.Chat(2, "Two", emptyList(), loaded = false),
            HomeRow.Chat(3, "Three", emptyList(), loaded = true),
            HomeRow.Recent(listOf(ShelfEntry.File(film(1))), loaded = true),
        )
        assertEquals(listOf(1L to "One", 2L to "Two"), categoriesOf(rows))
    }
}
