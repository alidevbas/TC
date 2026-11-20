package com.tmplayer.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class HomeSectionTest {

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

    private fun saved(item: MediaItem, series: String = "") = WatchLaterRecord(
        chatId = item.chatId,
        messageId = item.messageId,
        fileId = 1,
        title = item.title,
        fileName = item.fileName,
        chatTitle = "",
        sizeBytes = 1,
        durationSec = 60,
        mimeType = "video/mp4",
        addedAt = 0,
        series = series,
    )

    @Test
    fun `all leaves a row alone`() {
        val row = HomeRow.Recent(listOf(ShelfEntry.File(film(1))), loaded = true)
        assertEquals(row, row.filteredFor(HomeSection.All))
    }

    @Test
    fun `movies keeps films and drops shows episodes and clips`() {
        val filmItem = film(1)
        val row = HomeRow.Recent(
            listOf(ShelfEntry.File(filmItem), show(1), ShelfEntry.File(episode(1)), ShelfEntry.File(clip(1))),
            loaded = true,
        )
        val movies = row.filteredFor(HomeSection.Movies) as HomeRow.Recent
        assertEquals(listOf("media-${filmItem.id}"), movies.entries.map { it.key })
        val series = row.filteredFor(HomeSection.Series) as HomeRow.Recent
        assertEquals(2, series.entries.size)
        assertTrue(series.entries.any { it is ShelfEntry.Show })
        assertTrue(series.entries.any { it is ShelfEntry.File && it.item.fileName.contains("S01E01") })
    }

    @Test
    fun `continue keeps only its section by title`() {
        val filmItem = film(1)
        val episodeItem = episode(1)
        val clipItem = clip(1)
        val row = HomeRow.Continue(listOf(resume(filmItem), resume(episodeItem), resume(clipItem)))
        val movies = row.filteredFor(HomeSection.Movies) as HomeRow.Continue
        assertEquals(listOf(filmItem.messageId), movies.records.map { it.messageId })
        val series = row.filteredFor(HomeSection.Series) as HomeRow.Continue
        assertEquals(listOf(episodeItem.messageId), series.records.map { it.messageId })
    }

    @Test
    fun `new episodes belong to series only`() {
        val row = HomeRow.NewEpisodes(listOf(NewEpisode(episode(1), "Show Name", "S01E01")))
        assertNull(row.filteredFor(HomeSection.Movies))
        assertEquals(row, row.filteredFor(HomeSection.Series))
    }

    @Test
    fun `watch later keeps a whole show in series and a film in movies`() {
        val filmItem = film(1)
        val episodeItem = episode(1)
        val clipItem = clip(1)
        val row = HomeRow.WatchLater(listOf(saved(filmItem), saved(episodeItem, series = "show-name"), saved(clipItem)))
        val movies = row.filteredFor(HomeSection.Movies) as HomeRow.WatchLater
        assertEquals(listOf(filmItem.messageId), movies.records.map { it.messageId })
        val series = row.filteredFor(HomeSection.Series) as HomeRow.WatchLater
        assertEquals(listOf(episodeItem.messageId), series.records.map { it.messageId })
    }

    @Test
    fun `a loading chat row keeps its placeholder in any section`() {
        val row = HomeRow.Chat(1, "Chat", emptyList(), loaded = false)
        assertEquals(row, row.filteredFor(HomeSection.Movies))
        assertEquals(row, row.filteredFor(HomeSection.Series))
    }

    @Test
    fun `a row with nothing for the section disappears`() {
        val row = HomeRow.Chat(1, "Chat", listOf(ShelfEntry.File(clip(1))), loaded = true)
        assertNull(row.filteredFor(HomeSection.Movies))
        assertNull(row.filteredFor(HomeSection.Series))
    }

    @Test
    fun `a film named without a year belongs to all only`() {
        val unnamed = video(1, "Dune.mp4")
        val row = HomeRow.Recent(listOf(ShelfEntry.File(unnamed)), loaded = true)
        assertNull(row.filteredFor(HomeSection.Movies))
        assertNull(row.filteredFor(HomeSection.Series))
        assertEquals(row, row.filteredFor(HomeSection.All))
    }
}
