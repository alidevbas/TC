package com.tmplayer.player

import kotlin.math.abs
import kotlin.math.floor

/**
 * Loudness windows for the audio ear: one RMS figure every tenth of a second, keyed by the
 * moment in the video it came from. The player feeds these from its audio output while a
 * video streams or plays from a download, so a subtitle can be lined up even when the
 * video carries no embedded subtitle track to compare against. Only the loudness figure
 * is kept, never the sound itself, and nothing leaves the device.
 *
 * Windows are keyed by moment rather than arrival order because seeking replays ground
 * already heard and buffering runs ahead of the picture: the same moment heard twice is
 * one window, and a seek leaves a gap the estimator must not read across. Not thread
 * safe on its own: the player synchronises on the instance, since its audio thread writes
 * and its main thread reads.
 */
class SubtitleEarLevels(private val maxWindows: Int = MAX_WINDOWS) {

    /** One unbroken run of windows: [levels] every tenth of a second from [startSec]. */
    data class Segment(val startSec: Double, val levels: List<Double>)

    private val windows = HashMap<Long, Double>()

    /** How many windows are held, gaps and all. */
    val size: Int get() = windows.size

    /** Files one window that starts at [atSec] with loudness [level]. Garbage is dropped. */
    fun add(atSec: Double, level: Double) {
        if (!atSec.isFinite() || !level.isFinite() || atSec < 0.0 || level < 0.0) return
        val index = floor(atSec * WINDOWS_PER_SECOND).toLong()
        val held = windows[index]
        // Heard again after a seek back: the same moment, so the louder reading stands.
        // A quieter second pass is the audio delay or a fold, not new information.
        if (held == null || level > held) windows[index] = level
        if (windows.size > maxWindows + PRUNE_SLACK) {
            val oldest = windows.keys.sorted().take(windows.size - maxWindows)
            oldest.forEach { windows.remove(it) }
        }
    }

    fun clear() = windows.clear()

    /**
     * The longest unbroken run of windows, the latest one on a tie, capped to its last
     * [MAX_SEGMENT_WINDOWS] so the correlation stays cheap on a low end stick.
     */
    fun longestSegment(): Segment? {
        if (windows.isEmpty()) return null
        val keys = windows.keys.sorted()
        var bestStart = keys.first()
        var bestLength = 1
        var runStart = keys.first()
        var previous = keys.first()
        for (key in keys.drop(1)) {
            if (key == previous + 1) {
                val length = (key - runStart + 1).toInt()
                if (length >= bestLength) {
                    bestStart = runStart
                    bestLength = length
                }
            } else {
                runStart = key
            }
            previous = key
        }
        val capped = minOf(bestLength, MAX_SEGMENT_WINDOWS)
        val from = bestStart + (bestLength - capped)
        val levels = (0 until capped).map { windows[from + it] ?: 0.0 }
        return Segment(from.toDouble() / WINDOWS_PER_SECOND, levels)
    }

    /**
     * One estimate of the subtitle's offset from the loudness held, or null while there
     * is too little sound or the correlation is not convincing. [speech] is the outside
     * subtitle's cue spans in its own timing.
     */
    fun estimate(speech: List<Pair<Double, Double>>): SubtitleSync.Correction? {
        val segment = longestSegment() ?: return null
        if (segment.levels.size < MIN_WINDOWS) return null
        return SubtitleSync.matchAudio(segment.levels, segment.startSec, near(segment, speech))
    }

    /**
     * The confirmed estimate: the segment split in two halves, each estimated on its own,
     * applied only when the halves agree. One loud scene can fool one estimate; it cannot
     * fool two separate stretches of the video the same way. Null until about two minutes
     * of unbroken sound is held, or when the halves disagree.
     */
    fun estimateConfirmed(speech: List<Pair<Double, Double>>): SubtitleSync.Correction? {
        val segment = longestSegment() ?: return null
        if (segment.levels.size < MIN_WINDOWS * 2) return null
        val half = segment.levels.size / 2
        val first = Segment(segment.startSec, segment.levels.subList(0, half))
        val second = Segment(
            segment.startSec + half.toDouble() / WINDOWS_PER_SECOND,
            segment.levels.subList(half, segment.levels.size),
        )
        val one = SubtitleSync.matchAudio(first.levels, first.startSec, near(first, speech))
            ?: return null
        val two = SubtitleSync.matchAudio(second.levels, second.startSec, near(second, speech))
            ?: return null
        if (abs(one.offsetSec - two.offsetSec) > AGREE_SEC) return null
        return SubtitleSync.Correction(
            offsetSec = (one.offsetSec + two.offsetSec) / 2.0,
            scale = 1.0,
            score = minOf(one.score, two.score),
            hits = one.hits + two.hits,
        )
    }

    /** The cue spans that could land on [segment] at any offset the ear searches. */
    private fun near(
        segment: Segment,
        speech: List<Pair<Double, Double>>,
    ): List<Pair<Double, Double>> {
        val from = segment.startSec - SEARCH_SEC
        val to = segment.startSec + segment.levels.size.toDouble() / WINDOWS_PER_SECOND + SEARCH_SEC
        return speech.filter { (start, end) -> end >= from && start <= to }
    }

    companion object {
        const val WINDOWS_PER_SECOND = 10

        /** Half an hour of windows: past that the oldest ground is let go. */
        const val MAX_WINDOWS = 18_000

        /** Ten minutes a segment: plenty to correlate, bounded work to do it. */
        const val MAX_SEGMENT_WINDOWS = 6_000

        /** A minute of unbroken sound before one estimate is even attempted. */
        const val MIN_WINDOWS = 600

        /** How far either way the ear searches, matching [SubtitleSync.matchAudio]. */
        const val SEARCH_SEC = 45.0

        /** Two estimates this close are the same answer. */
        const val AGREE_SEC = 0.4

        private const val PRUNE_SLACK = 1_000
    }
}
