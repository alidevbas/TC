package com.tmplayer.data

import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNull

class ViewerProfilesTest {

    private fun profile(id: String, name: String = "One", color: Int = 0, chats: Set<Long>? = null) =
        ViewerProfile(id = id, name = name, colorIndex = color, allowedChatIds = chats)

    @Test
    fun `a profile survives a round trip, with chats and without`() {
        val profiles = listOf(
            profile("p1", "Ahmed", 2, setOf(-100L, 42L)),
            profile("p2", "Sara", 5),
            profile("p3", "Kids", 1, emptySet()),
        )
        val decoded = ViewerProfiles.decode(ViewerProfiles.encode(profiles))
        assertEquals(profiles, decoded)
        // Null stays null (every chat) and an empty set stays empty (no chat): the two are
        // different answers, and the round trip keeps them apart.
        assertNull(decoded[1].allowedChatIds)
        assertEquals(emptySet(), decoded[2].allowedChatIds)
    }

    @Test
    fun `garbage reads as empty, and a bad entry is skipped with the good ones kept`() {
        assertEquals(emptyList(), ViewerProfiles.decode(null))
        assertEquals(emptyList(), ViewerProfiles.decode(""))
        assertEquals(emptyList(), ViewerProfiles.decode("not json at all"))
        assertEquals(emptyList(), ViewerProfiles.decode("x".repeat(200 * 1024)))
        val mixed = """{"v":1,"profiles":[
            {"id":"good","name":"Good","color":1,"chats":[7]},
            {"id":"","name":"No id","color":0},
            {"id":"blank","name":"   ","color":0},
            {"id":"wrong-chats","name":"Wrong","color":0,"chats":"seven"},
            {"id":"good","name":"Twice","color":3}
        ]}"""
        assertEquals(listOf(profile("good", "Good", 1, setOf(7L))), ViewerProfiles.decode(mixed))
    }

    @Test
    fun `the gate is the overlap, and null on either side narrows nothing`() {
        assertNull(ViewerProfiles.effectiveAllowed(null, null))
        assertEquals(setOf(1L, 2L), ViewerProfiles.effectiveAllowed(setOf(1L, 2L), null))
        assertEquals(setOf(1L, 2L), ViewerProfiles.effectiveAllowed(null, setOf(1L, 2L)))
        assertEquals(setOf(2L), ViewerProfiles.effectiveAllowed(setOf(1L, 2L), setOf(2L, 3L)))
        assertEquals(emptySet(), ViewerProfiles.effectiveAllowed(setOf(1L), setOf(2L)))
        assertEquals(emptySet(), ViewerProfiles.effectiveAllowed(emptySet(), setOf(1L)))
    }

    @Test
    fun `a colour out of range is brought back inside, on read and on use`() {
        val decoded = ViewerProfiles.decode(
            """{"v":1,"profiles":[{"id":"a","name":"A","color":99},{"id":"b","name":"B","color":-4}]}""",
        )
        assertEquals(ViewerProfiles.PALETTE.lastIndex, decoded[0].colorIndex)
        assertEquals(0, decoded[1].colorIndex)
        assertEquals(ViewerProfiles.PALETTE[0], ViewerProfiles.colorFor(-1))
        assertEquals(ViewerProfiles.PALETTE.last(), ViewerProfiles.colorFor(1_000))
    }

    @Test
    fun `no more than eight profiles are read`() {
        val many = (1..9).map { profile("p$it", "P$it") }
        val decoded = ViewerProfiles.decode(ViewerProfiles.encode(many))
        assertEquals(8, decoded.size)
        assertEquals((1..8).map { "p$it" }, decoded.map { it.id })
    }

    @Test
    fun `ids are unique across the profiles already there`() {
        // 1000 in base 36 is "rs", so the plain id is "prs"; a clash takes the next suffix.
        assertEquals("prs", ViewerProfiles.newId(emptySet(), 1_000L))
        assertEquals("prs-2", ViewerProfiles.newId(setOf("prs"), 1_000L))
        assertEquals("prs-3", ViewerProfiles.newId(setOf("prs", "prs-2"), 1_000L))
    }

    @Test
    fun `the active profile is the one named, and none while the id names nothing`() {
        val profiles = listOf(profile("a"), profile("b"))
        assertEquals(profile("b"), ViewerProfiles.active(profiles, "b"))
        assertNull(ViewerProfiles.active(profiles, "c"))
        assertNull(ViewerProfiles.active(profiles, null))
        assertNull(ViewerProfiles.active(profiles, ""))
    }
}
