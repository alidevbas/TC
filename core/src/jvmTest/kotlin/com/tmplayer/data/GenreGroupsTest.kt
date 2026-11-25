package com.tmplayer.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class GenreGroupsTest {
    private fun item(id: Long, title: String) = MediaItem(
        chatId = 1L,
        messageId = id,
        fileId = id.toInt(),
        title = title,
        sizeBytes = 100L,
        durationSec = 60,
        mimeType = "video/mp4",
        thumbnailFileId = 0,
        miniThumbnail = null,
        date = 1,
    )

    @Test
    fun `groups videos by genre`() {
        val groups = groupByGenre(
            listOf(
                item(1, "One") to listOf("Comedy"),
                item(2, "Two") to listOf("Drama"),
                item(3, "Three") to listOf("Comedy"),
            ),
        )
        assertEquals(listOf("Comedy", "Drama"), groups.map { it.name })
        assertEquals(listOf(1L, 3L), groups[0].videos.map { it.messageId })
        assertEquals(listOf(2L), groups[1].videos.map { it.messageId })
    }

    @Test
    fun `a video with two genres stands in both`() {
        val groups = groupByGenre(listOf(item(1, "One") to listOf("Comedy", "Drama")))
        assertEquals(listOf("Comedy", "Drama"), groups.map { it.name })
        assertTrue(groups.all { it.videos.map { video -> video.messageId } == listOf(1L) })
    }

    @Test
    fun `most videos first, ties by name`() {
        val groups = groupByGenre(
            listOf(
                item(1, "One") to listOf("Drama"),
                item(2, "Two") to listOf("Comedy"),
                item(3, "Three") to listOf("Comedy"),
                item(4, "Four") to listOf("Action"),
            ),
        )
        // Comedy has two, Action and Drama one each, and Action sorts before Drama.
        assertEquals(listOf("Comedy", "Action", "Drama"), groups.map { it.name })
    }

    @Test
    fun `blank genres are skipped and a video with none stands nowhere`() {
        val groups = groupByGenre(
            listOf(
                item(1, "One") to listOf(" ", "Comedy"),
                item(2, "Two") to emptyList(),
            ),
        )
        assertEquals(listOf("Comedy"), groups.map { it.name })
        assertEquals(listOf(1L), groups[0].videos.map { it.messageId })
    }

    @Test
    fun `empty input gives no groups and a repeated video stands once`() {
        assertTrue(groupByGenre(emptyList()).isEmpty())
        val groups = groupByGenre(
            listOf(
                item(1, "One") to listOf("Comedy"),
                item(1, "One") to listOf("Comedy"),
            ),
        )
        assertEquals(listOf(1L), groups.single().videos.map { it.messageId })
    }
}
