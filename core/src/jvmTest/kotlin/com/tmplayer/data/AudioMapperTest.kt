package com.tmplayer.data

import dev.g000sha256.tdl.dto.Audio
import dev.g000sha256.tdl.dto.Document
import dev.g000sha256.tdl.dto.File
import dev.g000sha256.tdl.dto.FormattedText
import dev.g000sha256.tdl.dto.LocalFile
import dev.g000sha256.tdl.dto.Message
import dev.g000sha256.tdl.dto.MessageAudio
import dev.g000sha256.tdl.dto.MessageContent
import dev.g000sha256.tdl.dto.MessageDocument
import dev.g000sha256.tdl.dto.MessageSenderUser
import dev.g000sha256.tdl.dto.MessageVoiceNote
import dev.g000sha256.tdl.dto.RemoteFile
import dev.g000sha256.tdl.dto.SelfDestructTypeImmediately
import dev.g000sha256.tdl.dto.VoiceNote
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/**
 * The music library's way in: only a TDLib audio message becomes a track. A voice note never
 * does, and neither does an audio file sent as a document, so the library holds music and
 * nothing else. The video lists keep dropping both ([VideosOnlyTest]); this pins the other
 * side of that line, in [MediaMapper.fromAudioMessage].
 *
 * This is a Gradle test, not a harness one: the mapper lives in commonMain, which the offline
 * harness does not compile.
 */
class AudioMapperTest {

    private val caption = FormattedText("", emptyArray())

    private fun file(id: Int) = File(id, 1_000_000, 1_000_000, LocalFile("", true, false, false, false, 0, 0, 0), RemoteFile("r$id", "u$id", false, true, 1_000_000))

    private fun message(id: Long, content: MessageContent, selfDestruct: Boolean = false) = Message(
        id = id, senderId = MessageSenderUser(1), receiverId = null, chatId = 7, sendingState = null, schedulingState = null,
        isOutgoing = false, isPinned = false, isFromOffline = false, canBeSaved = true, hasTimestampedMedia = false,
        isChannelPost = true, isPaidStarSuggestedPost = false, isPaidGramSuggestedPost = false, containsUnreadMention = false,
        containsUnreadPollVotes = false, date = 1_700_000_000, editDate = 0, forwardInfo = null, importInfo = null,
        interactionInfo = null, unreadReactions = emptyArray(), factCheck = null, suggestedPostInfo = null, replyTo = null,
        topicId = null, selfDestructType = if (selfDestruct) SelfDestructTypeImmediately() else null, selfDestructIn = 0.0, autoDeleteIn = 0.0, viaBotUserId = 0,
        guestBotCallerId = null, senderBusinessBotUserId = 0, senderBoostCount = 0, senderTag = "", paidMessageStarCount = 0,
        authorSignature = "", mediaAlbumId = 0, effectId = 0, restrictionInfo = null, summaryLanguageCode = "",
        content = content, ephemeralContent = null, replyMarkup = null, ephemeralMessageId = 0, chatInstance = 0,
    )

    private fun music(
        title: String = "Song",
        name: String = "Band - Song.mp3",
        mime: String = "audio/mpeg",
    ) = MessageAudio(Audio(215, title, "Band", name, mime, null, null, emptyArray(), file(11)), caption)

    private fun voice() = MessageVoiceNote(VoiceNote(12, ByteArray(0), "audio/ogg", null, file(12)), caption, false)

    private fun document(name: String, mime: String, id: Int = 13) = MessageDocument(Document(name, mime, null, null, file(id)), caption)

    @Test
    fun `a music message maps to a track with its own title and length`() {
        val item = MediaMapper.fromAudioMessage(message(1, music()))!!
        assertEquals(7L, item.chatId)
        assertEquals(1L, item.messageId)
        assertEquals(11, item.fileId)
        assertEquals("Song", item.title)
        assertEquals("Band - Song.mp3", item.fileName)
        assertEquals(215, item.durationSec)
        assertEquals("audio/mpeg", item.mimeType)
    }

    @Test
    fun `a voice note never maps to a track`() {
        assertNull(MediaMapper.fromAudioMessage(message(2, voice())))
    }

    @Test
    fun `an audio file sent as a document never maps to a track`() {
        assertNull(MediaMapper.fromAudioMessage(message(3, document("Lecture 3.mp3", "audio/mpeg"))))
    }

    @Test
    fun `a music message with no title of its own takes its file name`() {
        val item = MediaMapper.fromAudioMessage(message(4, music(title = "", name = "Band - Song.mp3")))!!
        assertEquals("Band - Song.mp3", item.title)
    }

    @Test
    fun `a self-destructing music message never maps`() {
        assertNull(MediaMapper.fromAudioMessage(message(5, music(), selfDestruct = true)))
    }

    @Test
    fun `a mixed page keeps only the music, in order`() {
        val page = listOf(
            message(1, music()),
            message(2, voice()),
            message(3, document("Lecture 3.mp3", "audio/mpeg")),
            message(4, music(title = "Second", name = "Band - Second.mp3")),
        )
        val kept = MediaMapper.audioItems(page, chatProtected = false)
        assertEquals(listOf(1L, 4L), kept.map { it.messageId })
        assertEquals(listOf("Song", "Second"), kept.map { it.title })
    }
}
