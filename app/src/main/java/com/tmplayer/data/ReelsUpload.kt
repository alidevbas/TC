package com.tmplayer.data

import android.content.ContentResolver
import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import com.tmplayer.i18n.L
import com.tmplayer.platform.Logger
import dev.g000sha256.tdl.TdlResult
import dev.g000sha256.tdl.dto.InputFileLocal
import dev.g000sha256.tdl.dto.InputMessageVideo
import dev.g000sha256.tdl.dto.InputVideo
import dev.g000sha256.tdl.dto.MessageSendOptions
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/** What sending one picked video to the viewer's own Saved Messages came to. */
sealed interface ReelUpload {
    data object Sent : ReelUpload

    /** [reason] is plain words for the viewer, never a stack trace. */
    data class Failed(val reason: String) : ReelUpload
}

/**
 * One video the viewer picked, sent to their own Saved Messages as a video message, so it shows
 * in the Reels feed when it is short and vertical ([isReel]). The send follows
 * [SavedMessagesBackup.send] exactly: the same session, the same chat with oneself, the same
 * send options, the same flood wait and the same wait for Telegram's own word that it arrived.
 *
 * The picked content is copied to a temp file first, because TDLib takes a file path
 * ([InputFileLocal]) and a content URI's grant ends with the activity. The copy checks the free
 * space before it starts, and the temp file is deleted once the send has settled. On a
 * confirmation timeout it stays: TDLib may still be uploading from it, and the next upload's
 * sweep clears it. Deleting it on a timeout killed the send itself, so a slow video failed
 * with a slow answer and never arrived.
 * A video longer than a reel still uploads: it is in Saved Messages, it only does not show in
 * the feed, which is the classifier's call, not the upload's.
 */
object ReelsUpload {

    /**
     * Copies [uri] and sends it to Saved Messages. Never throws except on cancellation: every
     * other failure comes back as [ReelUpload.Failed] with the reason to show.
     */
    suspend fun send(appContext: Context, uri: Uri): ReelUpload {
        val session = Td.awaitConnectedSessionOrNull(SESSION_TIMEOUT_MS) ?: return ReelUpload.Failed(L.errorsOffline)
        val folder = File(appContext.cacheDir, "reels").apply { mkdirs() }
        sweep(folder)
        val resolver = appContext.contentResolver
        val displayName = resolver.displayNameOf(uri)
        val extension = displayName
            ?.substringAfterLast('.', "")
            ?.takeIf { it.isNotEmpty() && it.length <= 5 && it.all { c -> c.isLetterOrDigit() } }
            ?: "mp4"
        val temp = File(folder, "reel-${System.currentTimeMillis()}.$extension")
        // Set on a confirmation timeout only: the file may still be uploading in TDLib.
        var keepTemp = false
        return try {
            val size = resolver.sizeOf(uri)
            val free = DiskInfo.of(folder).freeBytes
            if (size != null && size > free) return ReelUpload.Failed(L.errorsNoSpace)
            // No stated size: the copy stops once it has written more than was free, so a
            // stream that never ends cannot fill the disk.
            if (!copyInto(resolver, uri, temp, capBytes = if (size == null) free else null)) {
                return ReelUpload.Failed(L.errorsNoSpace)
            }
            val probe = probe(temp)
            val td = session.client
            val myId = Td.myId().takeIf { it != 0L } ?: return ReelUpload.Failed(L.errorsOffline)
            val chat = td.createPrivateChat(myId, false).valueOrNull?.id ?: myId
            val content = InputMessageVideo(
                InputVideo(
                    InputFileLocal(temp.absolutePath),
                    null,
                    null,
                    0,
                    intArrayOf(),
                    probe.durationSec,
                    probe.width,
                    probe.height,
                    true,
                ),
                null,
                false,
                null,
                false,
            )
            val options = MessageSendOptions(null, true, false, false, false, 0L, false, null, 0L, 0, false)
            // Telegram's own word that the video arrived, by the temporary id the send gave: no
            // clock is compared, so a device whose clock is wrong confirms like any other.
            // Subscribed before the send, so an answer that beats the send's own reply is not missed.
            val results = java.util.concurrent.ConcurrentHashMap<Long, ReelUpload>()
            coroutineScope {
                val ok = launch(start = CoroutineStart.UNDISPATCHED) {
                    td.messageSendSucceededUpdates.collect { results[it.oldMessageId] = ReelUpload.Sent }
                }
                val failed = launch(start = CoroutineStart.UNDISPATCHED) {
                    td.messageSendFailedUpdates.collect { results[it.oldMessageId] = ReelUpload.Failed(Failures.humanise(it.error.message)) }
                }
                try {
                    val sent = waitingOutFlood(3, 60, { r: TdlResult<*> -> (r as? TdlResult.Failure)?.let { Failures.floodWaitSeconds(it.message) } }) {
                        td.sendMessage(chat, null, null, options, null, content)
                    }
                    if (sent !is TdlResult.Success) return@coroutineScope ReelUpload.Failed(Failures.humanise(sent.errorMessage ?: "send"))
                    val id = sent.result.id
                    // Already past "sending" in the reply itself: nothing to wait for.
                    if (sent.result.sendingState == null) return@coroutineScope ReelUpload.Sent
                    repeat(CONFIRM_TRIES) {
                        results[id]?.let { return@coroutineScope it }
                        delay(CONFIRM_STEP_MS)
                    }
                    // No word from Telegram yet. The file may still be uploading in TDLib,
                    // so the copy stays on disk for it: deleting it here would kill the send
                    // we just gave up waiting for.
                    keepTemp = true
                    results[id] ?: ReelUpload.Failed(L.commonSlowAnswer)
                } finally {
                    ok.cancel()
                    failed.cancel()
                }
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Logger.w("ReelsUpload", "Sending the reel failed", e)
            ReelUpload.Failed(Failures.humanise(e))
        } finally {
            // The copy goes once the send has settled. On a confirmation timeout it stays, so
            // TDLib can finish uploading from it, and the next upload's sweep clears it.
            if (!keepTemp) runCatching { temp.delete() }
        }
    }

    /** Leftovers of an upload that never finished: cleared by the next upload, once they are
     * old enough that TDLib cannot still be uploading from them. A fresh leftover may be a
     * timed-out send that is still going up, so only files older than an hour are cleared. */
    private fun sweep(folder: File) {
        runCatching {
            val cutoff = System.currentTimeMillis() - SWEEP_AGE_MS
            folder.listFiles()
                ?.filter { it.isFile && it.name.startsWith(FILE_PREFIX) && it.lastModified() < cutoff }
                ?.forEach { it.delete() }
        }
    }

    /**
     * The picked stream into [out], in chunks. False when the stream could not be opened, the
     * copy failed, or [capBytes] was passed: the caller deletes the partial file.
     */
    private fun copyInto(resolver: ContentResolver, uri: Uri, out: File, capBytes: Long?): Boolean {
        val input = try {
            resolver.openInputStream(uri)
        } catch (_: Exception) {
            null
        } ?: return false
        return try {
            input.use { stream ->
                out.outputStream().use { output ->
                    val chunk = ByteArray(COPY_CHUNK)
                    var written = 0L
                    var over = false
                    while (!over) {
                        val read = stream.read(chunk)
                        if (read < 0) break
                        output.write(chunk, 0, read)
                        written += read
                        if (capBytes != null && written > capBytes) over = true
                    }
                    !over
                }
            }
        } catch (_: Exception) {
            false
        }
    }

    /** The picked file's stated size in bytes, or null where the picker states none. */
    private fun ContentResolver.sizeOf(uri: Uri): Long? = runCatching {
        query(uri, arrayOf(OpenableColumns.SIZE), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getLong(0).takeIf { it > 0 } else null
        }
    }.getOrNull()

    /** The picked file's display name, or null where the picker states none. */
    private fun ContentResolver.displayNameOf(uri: Uri): String? = runCatching {
        query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { cursor ->
            if (cursor.moveToFirst()) cursor.getString(0) else null
        }
    }.getOrNull()?.takeIf { it.isNotBlank() } ?: uri.lastPathSegment?.substringAfterLast('/')

    /**
     * The video's length in seconds and picture size, as the file itself states them, 0 where
     * it states none. A portrait video stored on its side (rotation 90 or 270) reports its
     * stored size, so the two are swapped to the size the viewer sees.
     */
    private fun probe(file: File): VideoProbe {
        val retriever = MediaMetadataRetriever()
        return try {
            retriever.setDataSource(file.absolutePath)
            val durationMs = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: 0L
            var width = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)?.toIntOrNull() ?: 0
            var height = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val rotation = retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)?.toIntOrNull() ?: 0
            if (rotation == 90 || rotation == 270) {
                val storedWidth = width
                width = height
                height = storedWidth
            }
            // Coerced into an Int first, so the conversion cannot wrap on an absurd value.
            VideoProbe(
                durationSec = (durationMs / 1_000).coerceIn(0L, Int.MAX_VALUE.toLong()).toInt(),
                width = width.coerceAtLeast(0),
                height = height.coerceAtLeast(0),
            )
        } catch (_: Exception) {
            VideoProbe(0, 0, 0)
        } finally {
            runCatching { retriever.release() }
        }
    }

    private data class VideoProbe(val durationSec: Int, val width: Int, val height: Int)

    private const val FILE_PREFIX = "reel-"
    private const val COPY_CHUNK = 64 * 1024
    /**
     * How long Telegram's own word is waited for. A video file uploads in TDLib behind the
     * send, so a short video on a slow connection takes minutes: 300 waits of 2 seconds is
     * 10 minutes. The tiny backup's 30 seconds gave up while the file was still going up.
     */
    private const val CONFIRM_TRIES = 300
    private const val CONFIRM_STEP_MS = 2_000L
    /** A leftover copy younger than this may still be uploading in TDLib, so sweep leaves it. */
    private const val SWEEP_AGE_MS = 3_600_000L

    /** How long a connection is waited for before the send says it is offline. */
    private const val SESSION_TIMEOUT_MS = 5_000L
}
