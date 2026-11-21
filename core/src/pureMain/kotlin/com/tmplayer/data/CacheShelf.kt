package com.tmplayer.data

import com.tmplayer.player.LowStorageWindow

/**
 * What playing a video is allowed to leave behind, and what has to go before the next one arrives.
 *
 * There are two kinds of video on this device and only one of them is this object's business.
 *
 * A video the viewer ticked and asked for by name is a download. It is theirs, it stays until they
 * delete it, and nothing here ever takes one away.
 *
 * A video that landed only because somebody pressed Play is the cache. The cached videos
 * together hold at most [VIDEO_CAP_BYTES] (375 MB) on a phone, and [TV_VIDEO_CAP_BYTES]
 * (150 MB) on a television, because a copy of last night's video that nobody asked to keep is
 * a gigabyte of somebody's device spent on nothing. A television stick is often 8 GB altogether,
 * so its whole budget is [TV_CACHE_CAP_BYTES] (200 MB) where a phone's is [CACHE_CAP_BYTES]
 * (500 MB). [WatchCacheRules] enforces the cap with [CacheRule.UnderCap], oldest played first,
 * and a download the viewer asked for is never counted against it. It is not a number the viewer
 * can raise: every value above the cap is a way to fill your own disk by accident. Pictures,
 * previews, documents and animations hold at most [NON_VIDEO_CAP_BYTES] (50 MB) on a phone and
 * [TV_NON_VIDEO_CAP_BYTES] (20 MB) on a television, the online posters and backdrops at most
 * [POSTER_CAP_BYTES] (50 MB) and [TV_POSTER_CAP_BYTES] (20 MB), and the online subtitles at most
 * [SUBTITLE_CAP_BYTES] (25 MB) and [TV_SUBTITLE_CAP_BYTES] (10 MB), so the four together never
 * pass their budget.
 *
 * Two things can force a deletion: the cache holding a different video, and the disk being full.
 * Both are answered before a single byte is fetched, so the viewer is told the video will not fit
 * instead of watching it stall two thirds of the way through. The arithmetic is all here, pure, so
 * it can be tested without a device or TDLib.
 */
object CacheShelf {

    /** Space left alone for TDLib's database, thumbnails and the system itself. */
    const val HEADROOM_BYTES = 400L * 1024 * 1024

    /** Below this what would be freed is scraps, and quoting it would only be noise. */
    const val WORTH_ASKING_BYTES = 64L * 1024 * 1024

    /**
     * What the app is allowed to keep on disk altogether: [CACHE_CAP_BYTES] on a phone,
     * [TV_CACHE_CAP_BYTES] on a television.
     *
     * A flat 500 MB on a phone, 200 MB on a television, not a share of the volume. The share used
     * to let a phone with room to spare keep up to 4 GB of thumbnails and previews, which is the
     * space this custom build is trying to save. Each budget is one budget shared by the four
     * trims, not one each: cached videos hold at most [VIDEO_CAP_BYTES] ([WatchCacheRules] with
     * [CacheRule.UnderCap]), pictures and previews at most [NON_VIDEO_CAP_BYTES] ([Td.trimStorage]),
     * the online posters and backdrops at most [POSTER_CAP_BYTES] ([MetadataCache]), and the online
     * subtitles at most [SUBTITLE_CAP_BYTES] ([SubtitleCache]), so the four together never pass
     * their budget. The size of the disk does not change the answer: a small stick and a large
     * phone both stop at their budget.
     */
    fun ceiling(totalBytes: Long, television: Boolean = false): Long =
        if (television) TV_CACHE_CAP_BYTES else CACHE_CAP_BYTES

    /** The whole cache budget: cached videos, pictures, posters and subtitles together stop here. */
    const val CACHE_CAP_BYTES = 500L * 1024 * 1024

    /** What cached videos hold at most: 375 MB, the larger share of the 500 MB budget. */
    const val VIDEO_CAP_BYTES = 375L * 1024 * 1024

    /** What pictures, previews, documents and animations hold at most: 50 MB of the 500 MB budget. */
    const val NON_VIDEO_CAP_BYTES = 50L * 1024 * 1024

    /** What the online posters and backdrops hold at most: 50 MB of the 500 MB budget. */
    const val POSTER_CAP_BYTES = 50L * 1024 * 1024

    /** What the online subtitles hold at most: 25 MB of the 500 MB budget. */
    const val SUBTITLE_CAP_BYTES = 25L * 1024 * 1024

    /** The whole cache budget on a television: 200 MB, the TMPlayer split that proved itself. */
    const val TV_CACHE_CAP_BYTES = 200L * 1024 * 1024

    /** What cached videos hold at most on a television: 150 MB of the 200 MB budget. */
    const val TV_VIDEO_CAP_BYTES = 150L * 1024 * 1024

    /** What pictures and previews hold at most on a television: 20 MB of the 200 MB budget. */
    const val TV_NON_VIDEO_CAP_BYTES = 20L * 1024 * 1024

    /** What the online posters hold at most on a television: 20 MB of the 200 MB budget. */
    const val TV_POSTER_CAP_BYTES = 20L * 1024 * 1024

    /** What the online subtitles hold at most on a television: 10 MB of the 200 MB budget. */
    const val TV_SUBTITLE_CAP_BYTES = 10L * 1024 * 1024

    /** The video share of the budget: 375 MB on a phone, 150 MB on a television. */
    fun videoCeiling(totalBytes: Long, television: Boolean = false): Long =
        if (television) TV_VIDEO_CAP_BYTES else VIDEO_CAP_BYTES

    /** The pictures and previews share of the budget: 50 MB on a phone, 20 MB on a television. */
    fun nonVideoCeiling(totalBytes: Long, television: Boolean = false): Long =
        if (television) TV_NON_VIDEO_CAP_BYTES else NON_VIDEO_CAP_BYTES

    /** The online posters share of the budget: 50 MB on a phone, 20 MB on a television. */
    fun posterCeiling(totalBytes: Long, television: Boolean = false): Long =
        if (television) TV_POSTER_CAP_BYTES else POSTER_CAP_BYTES

    /** The online subtitles share of the budget: 25 MB on a phone, 10 MB on a television. */
    fun subtitleCeiling(totalBytes: Long, television: Boolean = false): Long =
        if (television) TV_SUBTITLE_CAP_BYTES else SUBTITLE_CAP_BYTES

    /** What the app keeps at most, on a device with room to spare: the same 500 MB cap. */
    const val MAX_CEILING_BYTES = CACHE_CAP_BYTES

    /** Never less than this: the same 500 MB cap, so the floor cannot raise it again. */
    const val MIN_CEILING_BYTES = CACHE_CAP_BYTES

    /** One video already on this device: what it is, what it takes, and when it was last played. */
    data class Held(val fileId: Int, val bytes: Long, val updatedAt: Long = 0L)

    sealed interface Plan {
        /** Room for it as things stand. */
        data object Proceed : Plan

        /**
         * The cache has to go first. [reclaimBytes] is what comes back, which is the figure to
         * quote: it is what the device actually gets, not what it is holding altogether.
         */
        data class Evict(val fileIds: List<Int>, val reclaimBytes: Long) : Plan

        /**
         * It will not fit even with the cache emptied. [shortfallBytes] is how far short the device
         * is, and [reclaimBytes] what is sitting in downloads the viewer could delete by hand, so
         * the message can point somewhere rather than just refusing.
         */
        data class NotEnoughSpace(
            val shortfallBytes: Long,
            val reclaimBytes: Long,
            /**
             * Low storage mode is off, and with it on the video would stream: the refusal asks
             * whether to switch rather than only refusing. Never true for a download, which keeps
             * the whole file whatever the mode.
             */
            val fitsInLowStorage: Boolean = false,
        ) : Plan
    }

    /**
     * @param targetFileId the video about to play, which is never evicted: on a resumed watch it
     *   is the largest thing on the device, and deleting it would restart the download from zero.
     * @param targetSizeBytes what the whole file will take once it has landed
     * @param targetPartialBytes how much of it is already here from an earlier, unfinished watch
     * @param alreadyCached true when the whole file is already here, which nothing may disturb
     * @param cached what the watch cache is holding, which is at most one video and is given up
     *   without being asked about
     * @param keptBytes what the viewer's own downloads take. Not evictable, and quoted only so a
     *   refusal can say where the space went.
     * @param freeBytes free space on the volume TDLib writes to
     * @param lowStorage Low storage mode is on and applies to this video, which then needs room for
     *   its rolling window only ([LowStorageWindow.roomNeeded]), not for the whole file.
     * @param streaming the video is being played, not downloaded to keep: only a stream can be
     *   offered the mode, so only a stream's refusal says whether it would fit in it.
     */
    fun plan(
        targetFileId: Int,
        targetSizeBytes: Long,
        targetPartialBytes: Long,
        alreadyCached: Boolean,
        cached: List<Held>,
        keptBytes: Long = 0,
        freeBytes: Long,
        lowStorage: Boolean = false,
        streaming: Boolean = false,
    ): Plan {
        if (alreadyCached) return Plan.Proceed

        // Everything in the cache except the video being opened, which is not a candidate for its
        // own eviction. Deduplicated by file id: the same Telegram file forwarded into two chats
        // has two rows in the index and one copy on disk, and counting it twice would promise
        // space that deleting it does not return.
        val doomed = cached
            .filter { it.fileId != targetFileId }
            .distinctBy { it.fileId }
        val reclaim = doomed.sumOf { it.bytes }

        // The cache holds one video, so anything else in it goes whatever the sizes say. Some
        // documents arrive with no size at all, and there is no arithmetic to do for those: the
        // download itself can say whether it fits.
        if (targetSizeBytes <= 0) {
            return if (doomed.isEmpty()) Plan.Proceed else Plan.Evict(doomed.map { it.fileId }, reclaim)
        }

        val available = freeBytes + reclaim
        val remaining = (targetSizeBytes - targetPartialBytes).coerceAtLeast(0)
        // In Low storage mode a stream holds a window of the video, sized to the room there is.
        val windowNeeded = LowStorageWindow.roomNeeded(
            remainingBytes = remaining,
            windowBytes = LowStorageWindow.windowBytes(available, HEADROOM_BYTES),
        ) + HEADROOM_BYTES
        val needed = if (lowStorage) windowNeeded else remaining + HEADROOM_BYTES
        if (available < needed) {
            // Short even with the cache emptied. Nothing is deleted for a play that cannot happen:
            // giving up last night's video and failing anyway is the worst of both.
            return Plan.NotEnoughSpace(
                shortfallBytes = needed - available,
                reclaimBytes = keptBytes,
                fitsInLowStorage = !lowStorage && streaming && available >= windowNeeded,
            )
        }

        return if (doomed.isEmpty()) Plan.Proceed else Plan.Evict(doomed.map { it.fileId }, reclaim)
    }

    /** One of several videos asked for at once. [partialBytes] is what an earlier attempt left. */
    data class Candidate(
        val fileId: Int,
        val sizeBytes: Long,
        val partialBytes: Long = 0,
        /** Already on the device or already coming down, so it costs nothing and asks for nothing. */
        val alreadyHere: Boolean = false,
    )

    /**
     * Indices into the candidates given, so the caller keeps its own objects and their order.
     *
     * [reclaimFileIds] is the cache the batch is spending to make room, which the caller deletes
     * before it starts fetching. [outOfSpace] is true when at least one video was turned away for
     * want of room, which is the only thing that can turn one away.
     */
    data class Batch(
        val fits: List<Int>,
        val alreadyHere: List<Int>,
        val reclaimFileIds: List<Int>,
        val outOfSpace: Boolean,
    )

    /**
     * How much of a selection this device can actually take.
     *
     * Worked out before a byte is fetched, by running the single video decision above once per
     * candidate against a disk that shrinks as each is accepted. The rules therefore live in
     * exactly one place, and a batch is only ever what a sequence of ordinary downloads would
     * have been.
     *
     * The watch cache is fair game here and the viewer's own downloads are not. A video nobody
     * asked to keep should not be the reason a video somebody did ask for is refused, and equally,
     * ticking three videos is not permission to delete last week's.
     *
     * A refusal is not the end of the loop. A single large video in the middle of a selection can
     * be the only one that will not fit, and stopping there would refuse the small ones behind it
     * for no reason.
     */
    fun planBatch(
        candidates: List<Candidate>,
        cached: List<Held>,
        freeBytes: Long,
    ): Batch {
        // Spent up front rather than one video at a time: the cache is a single video, so the first
        // candidate that needs the room takes all of it, and the rest are planned against a disk
        // that already has it back.
        val reclaimable = cached.distinctBy { it.fileId }
        var free = freeBytes
        val fits = mutableListOf<Int>()
        val alreadyHere = mutableListOf<Int>()
        val reclaimed = mutableListOf<Int>()
        var outOfSpace = false

        for ((index, candidate) in candidates.withIndex()) {
            if (candidate.alreadyHere) {
                alreadyHere += index
                continue
            }
            // Anything still in the cache and not itself a candidate is offered as room.
            val offered = if (reclaimed.isEmpty()) {
                reclaimable.filter { held -> candidates.none { it.fileId == held.fileId } }
            } else {
                emptyList()
            }
            val plan = plan(
                targetFileId = candidate.fileId,
                targetSizeBytes = candidate.sizeBytes,
                targetPartialBytes = candidate.partialBytes,
                alreadyCached = false,
                cached = offered,
                freeBytes = free,
            )
            when (plan) {
                is Plan.NotEnoughSpace -> {
                    outOfSpace = true
                    continue
                }
                is Plan.Evict -> {
                    reclaimed += plan.fileIds
                    free += plan.reclaimBytes
                }
                Plan.Proceed -> Unit
            }
            fits += index
            free -= (candidate.sizeBytes - candidate.partialBytes).coerceAtLeast(0)
        }

        return Batch(
            fits = fits,
            alreadyHere = alreadyHere,
            reclaimFileIds = reclaimed,
            outOfSpace = outOfSpace,
        )
    }
}
