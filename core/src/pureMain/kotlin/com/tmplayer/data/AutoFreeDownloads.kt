package com.tmplayer.data

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.combine

/**
 * "Auto-free downloads at the limit": kept downloads hold at most the cache budget
 * ([capBytes]: 500 MB on a phone, 200 MB on a television), and when they pass it the oldest
 * watched ones go first, one by one, until the total is back under the cap.
 *
 * Downloads only. This works from the download index and nothing else, so a video that is merely
 * in the watch cache has nothing here to match and is never touched: the cache already makes way
 * for the next video on its own.
 *
 * Only watched downloads go, oldest watched first. An unwatched download is never deleted, even
 * when it alone holds the total over the cap: the viewer has not seen it yet, and freeing space is
 * not worth losing a film they meant to watch. A download still being fetched or moved, and the
 * one playing now, are left alone too. A file that would not go is left for the next change,
 * never retried in a loop: the next download, the next mark, or the next launch tries again.
 *
 * Each app runs one of these for the life of its process, beside [RemoveAfterWatching], which
 * deletes a download the moment it is marked watched; this one only deletes when the pile is
 * over the cap, so a watched download stays until the room is actually needed.
 *
 * @param downloads the download index, as a flow: a finished download, a deletion, or a mark
 *   all re-run the check.
 * @param busy whether a record's video is still being fetched or moved, which is left alone.
 * @param playing whether a record's video is playing now, which is left alone.
 * @param delete deletes one download's file and record; false when the file would not go.
 */
class AutoFreeDownloads(
    private val enabled: Flow<Boolean>,
    private val watched: Flow<Map<String, WatchedRecord>>,
    private val downloads: Flow<List<ResumeRecord>>,
    private val capBytes: Long,
    private val busy: (ResumeRecord) -> Boolean = { false },
    private val playing: (ResumeRecord) -> Boolean = { false },
    private val delete: suspend (ResumeRecord) -> Boolean,
) {

    /** Watches until cancelled. */
    suspend fun run() {
        combine(enabled, watched, downloads) { on, marks, records -> Triple(on, marks, records) }
            .collect { (on, marks, records) ->
                if (!on) return@collect
                for (record in due(capBytes, records, marks, busy, playing)) {
                    runCatching { delete(record) }.getOrDefault(false)
                }
            }
    }

    companion object {
        /** The downloads cap on this device: the cache budget, 500 MB on a phone, 200 MB on a television. */
        fun capBytes(television: Boolean): Long = CacheShelf.ceiling(0L, television)

        /**
         * The downloads to free, oldest watched first, only what the overage needs: nothing
         * when the total fits under [capBytes], and never an unwatched, busy or playing video.
         */
        fun due(
            capBytes: Long,
            records: List<ResumeRecord>,
            watched: Map<String, WatchedRecord>,
            busy: (ResumeRecord) -> Boolean = { false },
            playing: (ResumeRecord) -> Boolean = { false },
        ): List<ResumeRecord> {
            val total = records.sumOf { it.sizeBytes.coerceAtLeast(0L) }
            val over = total - capBytes
            if (over <= 0) return emptyList()
            val candidates = records
                .filter { it.sizeBytes > 0 && ProgressKeys.of(it.chatId, it.messageId) in watched }
                .filterNot { busy(it) || playing(it) }
                .distinctBy { ProgressKeys.of(it.chatId, it.messageId) }
                .sortedBy { watched.getValue(ProgressKeys.of(it.chatId, it.messageId)).watchedAt }
            val picked = mutableListOf<ResumeRecord>()
            var freed = 0L
            for (record in candidates) {
                if (freed >= over) break
                picked += record
                freed += record.sizeBytes
            }
            return picked
        }
    }
}
