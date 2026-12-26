package com.tmplayer.data

import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DownloadsEnrichmentTest {
    @Test
    fun `local rows publish first and a record that never answers does not hold enrichment`() = runBlocking {
        val published = mutableListOf<List<String>>()
        val result = DownloadsEnrichment.enrich(
            local = listOf("local-a", "stuck", "local-c"),
            timeoutMs = 50,
            publishLocal = { published += it },
        ) { item ->
            if (item == "stuck") delay(Long.MAX_VALUE)
            "$item-measured"
        }
        assertEquals(listOf(listOf("local-a", "stuck", "local-c")), published)
        assertEquals(listOf("local-a-measured", "stuck", "local-c-measured"), result)
        assertTrue(published.isNotEmpty())
    }

    @Test
    fun `one failing record keeps its local row`() = runBlocking {
        val result = DownloadsEnrichment.enrich(
            local = listOf("a", "bad"),
            timeoutMs = 50,
            publishLocal = {},
        ) { item ->
            if (item == "bad") error("corrupt")
            "$item-measured"
        }
        assertEquals(listOf("a-measured", "bad"), result)
    }
}
