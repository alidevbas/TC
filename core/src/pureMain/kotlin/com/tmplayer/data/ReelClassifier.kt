package com.tmplayer.data

/**
 * A video message that may belong in the Reels feed: a short, vertical video.
 *
 * The Reels feed shows the videos of Saved Messages that are reels, so the feed maps the app's
 * video model onto this and asks [isReel]. A video sent as a file carries no dimensions and no
 * duration ([MediaItem] reads both as 0 for it), so it is never a reel.
 */
data class ReelCandidate(
    /** True for a video message; false for anything else, which is never a reel. */
    val isVideo: Boolean,
    /** The video's length in seconds, as Telegram states it. */
    val durationSeconds: Long,
    /** The picture's width in pixels as Telegram states it, or 0 where it does not. */
    val width: Int,
    /** The picture's height in pixels as Telegram states it, or 0 where it does not. */
    val height: Int,
)

/** A reel is a video of at most this many seconds, standing upright. */
const val MAX_REEL_DURATION_SECONDS = 90L

/**
 * Whether [candidate] is a reel: a video, between one second and [MAX_REEL_DURATION_SECONDS]
 * long, taller than it is wide. A duration of 0 or less means Telegram stated no length, and a
 * width or height of 0 means it stated no picture size, so neither can be a reel; a square
 * picture is not vertical either.
 */
fun isReel(candidate: ReelCandidate): Boolean =
    candidate.isVideo &&
        candidate.durationSeconds in 1..MAX_REEL_DURATION_SECONDS &&
        candidate.width > 0 && candidate.height > candidate.width

/**
 * This video as a [ReelCandidate] for the Reels feed. [ReelCandidate.isVideo] is whether the
 * mime type says video: a video sent as a file may carry another type, and the classifier then
 * keeps it out. The duration and the picture size are Telegram's own, 0 where it stated none.
 */
fun MediaItem.toReelCandidate(): ReelCandidate =
    ReelCandidate(
        isVideo = mimeType.startsWith("video/"),
        durationSeconds = durationSec.toLong(),
        width = width,
        height = height,
    )

/** The reels among [this], in the order the list came (newest first from history): the Reels feed. */
fun List<MediaItem>.reels(): List<MediaItem> = filter { isReel(it.toReelCandidate()) }
