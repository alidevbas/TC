package com.tmplayer.data

import org.junit.Assert.assertEquals
import org.junit.Test

class CategoriesTest {

    private fun chat(id: Long, kind: ChatKind) =
        ChatSummary(id = id, title = "Chat $id", miniThumbnail = null, photoFileId = 0, kind = kind)

    @Test
    fun `groups run channels then groups then people whatever the input order`() {
        val chats = listOf(
            chat(1, ChatKind.Direct),
            chat(2, ChatKind.Group),
            chat(3, ChatKind.Channel),
            chat(4, ChatKind.Saved),
            chat(5, ChatKind.Channel),
        )
        val groups = categorizeChats(chats)
        assertEquals(
            listOf(ChatCategory.Channels, ChatCategory.Groups, ChatCategory.People),
            groups.map { it.first },
        )
        assertEquals(listOf(3L, 5L), groups[0].second.map { it.id })
        assertEquals(listOf(2L), groups[1].second.map { it.id })
        assertEquals(listOf(1L, 4L), groups[2].second.map { it.id })
    }

    @Test
    fun `saved messages sits with the people`() {
        val groups = categorizeChats(listOf(chat(1, ChatKind.Saved)))
        assertEquals(listOf(ChatCategory.People), groups.map { it.first })
        assertEquals(listOf(1L), groups[0].second.map { it.id })
    }

    @Test
    fun `empty groups are left out`() {
        val groups = categorizeChats(listOf(chat(1, ChatKind.Group), chat(2, ChatKind.Group)))
        assertEquals(listOf(ChatCategory.Groups), groups.map { it.first })
    }

    @Test
    fun `no chats means no groups`() {
        assertEquals(emptyList<Pair<ChatCategory, List<ChatSummary>>>(), categorizeChats(emptyList()))
    }
}
