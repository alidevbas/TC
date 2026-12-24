package com.tmplayer.data

import com.tmplayer.i18n.L
import java.io.File

/**
 * The last stage of a download: moving the finished file into the Downloads folder.
 *
 * A download left in TDLib's cache with no recorded path cannot be opened offline after a
 * restart: the stored file id belongs to the old TDLib session, re-resolving it asks Telegram,
 * and offline that ask never answers, so a whole file on the disk reads as not downloaded.
 * Moved into the Downloads folder and recorded by path, it plays straight from the file with
 * no connection and no TDLib round trip ([LocalDownloads.videoFor]).
 *
 * Run by [DownloadService] once TDLib says the file is whole, and by nothing else, so a video
 * reaches the Downloads list one way only. Kept free of the service, with TDLib behind a
 * parameter, so the order of what it does can be tested against real directories.
 *
 * The order is the point, the same one [LegacyDownloads] uses: the file moves first, then the
 * record is written with its path and the size it landed at, then the cache record goes, then
 * TDLib lets go. A crash before the record leaves a whole file in the cache for Try again.
 *
 * @param completePath where TDLib has a file, only once all of it is there.
 * @param maySave whether Telegram still lets this message be kept, asked just before the record.
 */
class DownloadFinisher(
    private val settings: SettingsStore,
    private val downloadsDir: () -> File,
    private val completePath: suspend (Int) -> String? = { Td.localFilePath(it) },
    private val maySave: suspend (chatId: Long, messageId: Long) -> Boolean = { chat, message ->
        Td.maySave(chat, message)
    },
    private val deleteTdFile: suspend (Int) -> Unit = { Td.deleteFile(it) },
) {
    /** How a finish ended. */
    sealed interface Outcome {
        /** In the Downloads folder, recorded by path, playable with no connection. */
        object Kept : Outcome

        /** Still in the cache, untouched, with [reason] for the row. Try again repeats the finish. */
        data class Failed(val reason: String) : Outcome
    }

    /** Moves a finished download into the Downloads folder and records it by path. */
    suspend fun finish(request: DownloadRequest): Outcome {
        val fileId = request.fileId
        // Asked again at the last moment, since a channel can turn on "restrict saving content"
        // while its video sits in the queue. Refused, the file stays where it is: TDLib's cache,
        // which treats it like any watched video and evicts it in time.
        if (!maySave(request.chatId, request.messageId)) {
            return Outcome.Failed(ContentProtection.NOT_SAVABLE)
        }

        // Finished once already (a retry, a second press): the recorded file is the download.
        val existing = runCatching { settings.downloadRecord(request.chatId, request.messageId) }.getOrNull()
        if (existing?.localPath != null && File(existing.localPath).isFile) return Outcome.Kept

        val path = runCatching { completePath(fileId) }.getOrNull()
            ?: return Outcome.Failed(NOT_FOUND)
        val source = File(path)
        if (!source.exists()) return Outcome.Failed(NOT_FOUND)

        val target = try {
            DownloadFiles.moveIntoDownloads(
                source,
                downloadsDir(),
                DownloadFiles.safeName(request.title, source.name),
            )
        } catch (failure: java.io.IOException) {
            return Outcome.Failed(failure.message ?: NOT_FOUND)
        }
        // Recorded at the size it landed at, which is what the file is checked against later:
        // the size a message advertises can be an estimate.
        val item = request.item().copy(sizeBytes = target.length())
        settings.noteDownload(item, request.chatTitle, localPath = target.absolutePath)
        com.tmplayer.data.SupportReminder.downloadFinished()
        // Played before it was downloaded: the cache's record of it would have the next play
        // delete a file that is now a download's.
        runCatching { settings.forgetCachedVideo(request.chatId, request.messageId) }
        runCatching { deleteTdFile(fileId) }
        return Outcome.Kept
    }

    companion object {
        val NOT_FOUND: String get() = L.downloadsFinishedFileMissing
    }
}
