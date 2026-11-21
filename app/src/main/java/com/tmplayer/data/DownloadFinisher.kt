package com.tmplayer.data

import com.tmplayer.i18n.L
import java.io.File

/**
 * The last stage of a download: keeping the finished file where it is, inside the app.
 *
 * A download stays in TDLib's cache, and the record says so by having no path: the download
 * list reads it through TDLib, the watch cache spares it because the download history names
 * it, and nothing but the viewer deletes it. The picked folder is only for copies the viewer
 * saves out of the app ("Save to folder"), never for a download itself.
 *
 * Run by [DownloadService] once TDLib says the file is whole, and by nothing else, so a video
 * reaches the Downloads list one way only. Kept free of the service, with TDLib behind a
 * parameter, so the order of what it does can be tested against real directories.
 *
 * The order is the point. The record is written first, with the size the file landed at; the
 * cache record goes after that, so the next play cannot delete a file that is now a download.
 * A crash before the record leaves a whole file in the cache for Try again; a crash after it
 * leaves a download that is already there.
 *
 * @param completePath where TDLib has a file, only once all of it is there.
 * @param maySave whether Telegram still lets this message be kept, asked just before the record.
 */
class DownloadFinisher(
    private val settings: SettingsStore,
    private val completePath: suspend (Int) -> String? = { Td.localFilePath(it) },
    private val maySave: suspend (chatId: Long, messageId: Long) -> Boolean = { chat, message ->
        Td.maySave(chat, message)
    },
) {
    /** How a finish ended. */
    sealed interface Outcome {
        /** Kept in the app, and recorded there with no path. */
        object Kept : Outcome

        /** Still in the cache, untouched, with [reason] for the row. Try again repeats the finish. */
        data class Failed(val reason: String) : Outcome
    }

    /**
     * Records a finished download in place.
     *
     * Nothing moves: a player watching the file keeps watching it, and the file is already
     * where the download list reads it from.
     */
    suspend fun finish(request: DownloadRequest): Outcome {
        val fileId = request.fileId
        // Asked again at the last moment, since a channel can turn on "restrict saving content"
        // while its video sits in the queue. Refused, the file stays where it is: TDLib's cache,
        // which treats it like any watched video and evicts it in time.
        if (!maySave(request.chatId, request.messageId)) {
            return Outcome.Failed(ContentProtection.NOT_SAVABLE)
        }

        val path = runCatching { completePath(fileId) }.getOrNull()
            ?: return Outcome.Failed(NOT_FOUND)
        val source = File(path)
        if (!source.exists()) return Outcome.Failed(NOT_FOUND)

        // Recorded at the size it landed at, which is what the file is checked against later:
        // the size a message advertises can be an estimate. No path: the file stays in the app.
        val item = request.item().copy(sizeBytes = source.length())
        settings.noteDownload(item, request.chatTitle)
        com.tmplayer.data.SupportReminder.downloadFinished()
        // Played before it was downloaded: the cache's record of it would have the next play
        // delete a file that is now a download's.
        runCatching { settings.forgetCachedVideo(request.chatId, request.messageId) }
        return Outcome.Kept
    }

    companion object {
        val NOT_FOUND: String get() = L.downloadsFinishedFileMissing
    }
}
