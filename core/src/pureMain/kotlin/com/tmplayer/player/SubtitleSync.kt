package com.tmplayer.player

import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.round
import kotlin.math.sqrt

/**
 * Automatic subtitle timing correction: how far an outside subtitle file sits from this exact
 * video, found by lining up the moments its lines start against a reference from the video
 * itself (an embedded track's line starts, another language's subtitle, lines heard live, or
 * the loudness of the sound). Pure arithmetic, no platform and no network, so every rule is a
 * unit test.
 *
 * The answer is a [Correction]: a line written at time t is shown at t times scale plus offset.
 * The scale is what fixes a subtitle timed for another frame rate, which drifts further out
 * the longer the video runs; the offset is the plain shift. When the evidence is weak the
 * answer is null and the viewer keeps the manual timing: a guessed correction is worse than
 * none, because it looks deliberate.
 */
object SubtitleSync {

    /** A timing correction: shown at cue time times [scale] plus [offsetSec]. */
    data class Correction(
        val offsetSec: Double,
        val scale: Double = 1.0,
        /** Share of the shorter line list that lined up, 0 to 1. */
        val score: Double = 0.0,
        /** How many lines lined up. */
        val hits: Int = 0,
    ) {
        /** The moment a cue written at [cueSec] is shown. */
        fun shownAt(cueSec: Double): Double = cueSec * scale + offsetSec

        val isIdentity: Boolean get() = abs(offsetSec) < 0.005 && abs(scale - 1.0) < 0.00005
    }

    /** How far out a subtitle may sit and still be found, in seconds either way. */
    const val MAX_OFFSET_SEC = 120.0

    /** The frame rates a subtitle is commonly timed for, as scales against each other. */
    val FPS_SCALES = listOf(
        1.0,
        25.0 / 23.976,
        23.976 / 25.0,
        25.0 / 24.0,
        24.0 / 25.0,
        24.0 / 23.976,
        23.976 / 24.0,
    )

    private const val BIN_SEC = 0.1
    private const val ACCEPT_SCORE = 0.42
    private const val ACCEPT_CLEAR = 1.7
    private const val ACCEPT_HITS = 8

    /**
     * Lines [external] up against [reference], both cue start times in seconds. A histogram of
     * every difference between a reference start and a scaled external start, within
     * [MAX_OFFSET_SEC], is built for each frame rate scale; the tallest bin is the offset the
     * two agree on. Accepted only when enough lines agree ([ACCEPT_SCORE] of the shorter list,
     * at least [ACCEPT_HITS]) and the winning bin stands clear of the rest ([ACCEPT_CLEAR]
     * times the next peak), so an unrelated subtitle is refused instead of shifted at random.
     * Scale 1 wins ties in spirit: it is taken whenever it reaches nine tenths of the best
     * scale's hits, because most subtitles need no frame rate correction at all.
     */
    fun match(external: List<Double>, reference: List<Double>): Correction? {
        val ext = clean(external)
        val ref = clean(reference)
        if (ext.size < ACCEPT_HITS || ref.size < ACCEPT_HITS) return null
        var best: Candidate? = null
        var plain: Candidate? = null
        for (scale in FPS_SCALES) {
            val candidate = candidateAt(ext, ref, scale) ?: continue
            if (scale == 1.0) plain = candidate
            if (best == null || candidate.hits > best.hits) best = candidate
        }
        val winner = when {
            best == null -> return null
            plain != null && plain.hits * 10 >= best.hits * 9 -> plain
            else -> best
        }
        val score = winner.hits.toDouble() / minOf(ext.size, ref.size)
        if (score < ACCEPT_SCORE || winner.clear < ACCEPT_CLEAR || winner.hits < ACCEPT_HITS) return null
        return Correction(winner.offsetSec, winner.scale, score, winner.hits)
    }

    private class Candidate(val offsetSec: Double, val scale: Double, val hits: Int, val clear: Double)

    private fun candidateAt(ext: List<Double>, ref: List<Double>, scale: Double): Candidate? {
        val bins = HashMap<Int, Int>()
        for (start in ext) {
            val scaled = start * scale
            // Only reference starts within reach of this line can vote for an offset.
            var at = lowerBound(ref, scaled - MAX_OFFSET_SEC)
            while (at < ref.size && ref[at] <= scaled + MAX_OFFSET_SEC) {
                val bin = round((ref[at] - scaled) / BIN_SEC).toInt()
                bins[bin] = (bins[bin] ?: 0) + 1
                at++
            }
        }
        if (bins.isEmpty()) return null
        val peak = bins.entries.maxByOrNull { it.value } ?: return null
        val peakOffset = peak.key * BIN_SEC
        // The next peak away from the winner: neighbours of the winner are the same answer
        // smeared over bins, not a rival.
        val rival = bins.entries
            .filter { abs(it.key - peak.key) > 5 }
            .maxOfOrNull { it.value } ?: 0
        val clear = if (rival == 0) Double.MAX_VALUE else peak.value.toDouble() / rival
        // Count each external line once, at its nearest reference start to the winning offset,
        // and average the true differences there for an offset finer than the bin.
        var hits = 0
        var sum = 0.0
        for (start in ext) {
            val wanted = start * scale + peakOffset
            val near = nearest(ref, wanted) ?: continue
            val diff = near - start * scale
            if (abs(diff - peakOffset) <= 0.2) {
                hits++
                sum += diff
            }
        }
        if (hits == 0) return null
        return Candidate(sum / hits, scale, hits, clear)
    }

    /**
     * The live version, for the few reference lines heard while playing: from six heard starts
     * up, the offset most of them agree on, with a significance check against the agreement
     * chance alone would produce. No scale: a handful of lines cannot tell drift from shift.
     */
    fun matchHeard(external: List<Double>, heard: List<Double>): Correction? {
        val ext = clean(external)
        val ref = clean(heard)
        if (ext.size < 6 || ref.size < 6) return null
        val binSec = 0.12
        val bins = HashMap<Int, MutableList<Double>>()
        for (start in ext) {
            var at = lowerBound(ref, start - MAX_OFFSET_SEC)
            while (at < ref.size && ref[at] <= start + MAX_OFFSET_SEC) {
                val diff = ref[at] - start
                bins.getOrPut(round(diff / binSec).toInt()) { mutableListOf() } += diff
                at++
            }
        }
        val peak = bins.entries.maxByOrNull { it.value.size } ?: return null
        val hits = peak.value.size
        if (hits < 6) return null
        // What chance would put in one bin: every pair spread over the whole search range,
        // each bin 0.24 seconds of tolerance wide. The winner must beat it three times over.
        val expected = ext.size.toDouble() * ref.size * 0.24 / (2 * MAX_OFFSET_SEC)
        if (hits < expected * 3) return null
        val rival = bins.entries.filter { abs(it.key - peak.key) > 4 }.maxOfOrNull { it.value.size } ?: 0
        if (rival > 0 && hits.toDouble() / rival < ACCEPT_CLEAR) return null
        val sorted = peak.value.sorted()
        val median = if (sorted.size % 2 == 1) sorted[sorted.size / 2]
        else (sorted[sorted.size / 2 - 1] + sorted[sorted.size / 2]) / 2
        return Correction(median, 1.0, hits.toDouble() / minOf(ext.size, ref.size), hits)
    }

    /**
     * The last resort, when no reference lines exist at all: the loudness of the sound against
     * the moments the subtitle says someone is speaking. [levels] is one loudness figure every
     * tenth of a second from [levelsStartSec]; [speech] is the subtitle's cue spans. Every
     * offset within 45 seconds is scored by correlation, and the winner must be strong, stand
     * out from the whole field, and lead the next peak: the caller still asks twice and only
     * applies two answers that agree, because one loud scene can fool this once.
     */
    fun matchAudio(
        levels: List<Double>,
        levelsStartSec: Double,
        speech: List<Pair<Double, Double>>,
    ): Correction? {
        if (levels.size < 300 || speech.size < ACCEPT_HITS) return null
        val step = 0.1
        val mean = levels.average()
        val spread = sqrt(levels.sumOf { (it - mean) * (it - mean) } / levels.size)
        if (spread <= 0.0) return null
        val norm = levels.map { (it - mean) / spread }
        val scores = ArrayList<Pair<Double, Double>>()
        var offset = -45.0
        while (offset <= 45.0) {
            var sum = 0.0
            var speaking = 0
            for ((from, to) in speech) {
                var at = from + offset
                while (at < to + offset) {
                    val index = round((at - levelsStartSec) / step).toInt()
                    if (index in norm.indices) {
                        sum += norm[index]
                        speaking++
                    }
                    at += step
                }
            }
            if (speaking >= 100) {
                // Mean loudness while the subtitle says speech, in spread units. Silence in
                // the gaps is the other half of the correlation and is folded in by the
                // normalising: speech moments louder than average score above zero.
                scores += offset to sum / speaking
            }
            offset += step
        }
        if (scores.size < 10) return null
        val best = scores.maxByOrNull { it.second } ?: return null
        val fieldMean = scores.sumOf { it.second } / scores.size
        val fieldSpread = sqrt(scores.sumOf { (it.second - fieldMean) * (it.second - fieldMean) } / scores.size)
        if (fieldSpread <= 0.0) return null
        val z = (best.second - fieldMean) / fieldSpread
        val rival = scores.filter { abs(it.first - best.first) > 1.0 }.maxOfOrNull { it.second } ?: return null
        val lead = best.second - rival
        if (best.second <= 0.24 || z <= 4.2 || lead <= 0.07) return null
        return Correction(best.first, 1.0, best.second.coerceIn(0.0, 1.0), speech.size)
    }

    /** One tap of "sync by lines": the line written at [cueSec], tapped as it was heard at [heardSec]. */
    data class Tap(val cueSec: Double, val heardSec: Double)

    /**
     * The manual answer from one or two taps. One tap fixes the offset. A second tap more than
     * four minutes later also fixes the scale, so a subtitle that drifts is corrected along
     * its whole length; a scale outside a tenth either way is refused as a mistap.
     */
    fun fromTaps(first: Tap, second: Tap? = null): Correction? {
        if (second == null || second.cueSec - first.cueSec <= 240.0) {
            return Correction(first.heardSec - first.cueSec, 1.0, 1.0, 1)
        }
        val scale = (second.heardSec - first.heardSec) / (second.cueSec - first.cueSec)
        if (scale < 0.9 || scale > 1.1) return null
        return Correction(first.heardSec - first.cueSec * scale, scale, 1.0, 2)
    }

    /**
     * How well one offered subtitle fits this exact video, before any timing is checked: the
     * file hash and an identical release name are worth most, and the known wrong kinds are
     * pushed down. The search already ranks by title; this is the tie break that puts the
     * release that needs no correction first.
     */
    fun fitScore(
        hashMatch: Boolean,
        releaseName: String,
        videoName: String,
        forced: Boolean = false,
        wrongEpisode: Boolean = false,
        machine: Boolean = false,
        hearingImpaired: Boolean = false,
        fpsMismatch: Boolean = false,
        downloads: Int = 0,
    ): Int {
        var score = 0
        if (hashMatch) score += 200
        if (releaseName.isNotBlank() && normaliseName(releaseName) == normaliseName(videoName)) score += 160
        if (forced) score -= 220
        if (wrongEpisode) score -= 400
        if (machine) score -= 18
        if (hearingImpaired) score -= 30
        if (fpsMismatch) score -= 24
        if (downloads > 0) score += minOf(20, (ln(downloads.toDouble() + 1) * 3).toInt())
        return score
    }

    private fun normaliseName(name: String): String =
        name.substringBeforeLast('.').lowercase().filter { it.isLetterOrDigit() }

    private fun clean(starts: List<Double>): List<Double> =
        starts.filter { it.isFinite() && it >= 0.0 }.sorted().distinct()

    private fun lowerBound(sorted: List<Double>, value: Double): Int {
        var low = 0
        var high = sorted.size
        while (low < high) {
            val mid = (low + high) / 2
            if (sorted[mid] < value) low = mid + 1 else high = mid
        }
        return low
    }

    private fun nearest(sorted: List<Double>, value: Double): Double? {
        if (sorted.isEmpty()) return null
        val at = lowerBound(sorted, value)
        val after = sorted.getOrNull(at)
        val before = sorted.getOrNull(at - 1)
        return when {
            after == null -> before
            before == null -> after
            value - before <= after - value -> before
            else -> after
        }
    }
}

/**
 * Corrections remembered between viewings, keyed by the title and the subtitle, each carrying
 * the fingerprint of the video release it was found against. A correction is only handed back
 * for the same release: the next copy of the same film may be timed differently, and applying
 * the old shift to it would break a subtitle that was fine. Shared by every profile, because
 * the timing belongs to the files, not the viewer. Bounded at [MAX_ENTRIES], oldest out first.
 */
class SubtitleSyncMemory(private val entries: List<Entry> = emptyList()) {

    data class Entry(
        val key: String,
        val offsetSec: Double,
        val scale: Double,
        val fingerprint: String,
    )

    /** The remembered correction for [key], only when [fingerprint] is the release it was found on. */
    fun correctionFor(key: String, fingerprint: String): SubtitleSync.Correction? =
        entries.firstOrNull { it.key == key && it.fingerprint == fingerprint }
            ?.let { SubtitleSync.Correction(it.offsetSec, it.scale, 1.0, 0) }

    /** This memory with [correction] kept for [key] against [fingerprint], newest first. */
    fun with(key: String, fingerprint: String, correction: SubtitleSync.Correction): SubtitleSyncMemory {
        if (key.isBlank() || fingerprint.isBlank()) return this
        val kept = entries.filterNot { it.key == key }
        val entry = Entry(key, correction.offsetSec, correction.scale, fingerprint)
        return SubtitleSyncMemory((listOf(entry) + kept).take(MAX_ENTRIES))
    }

    /** One line per entry, tab separated, text escaped so a title can hold anything. */
    fun encode(): String = entries.joinToString("\n") { entry ->
        listOf(
            escape(entry.key),
            entry.offsetSec.toString(),
            entry.scale.toString(),
            escape(entry.fingerprint),
        ).joinToString("\t")
    }

    companion object {
        const val MAX_ENTRIES = 200

        /** Whatever was stored, read back; a line that does not parse is skipped, never fatal. */
        fun decode(encoded: String?): SubtitleSyncMemory {
            if (encoded.isNullOrBlank()) return SubtitleSyncMemory()
            val entries = encoded.lineSequence().mapNotNull { line ->
                val parts = line.split('\t')
                if (parts.size != 4) return@mapNotNull null
                val offset = parts[1].toDoubleOrNull()?.takeIf { it.isFinite() } ?: return@mapNotNull null
                val scale = parts[2].toDoubleOrNull()?.takeIf { it.isFinite() && it in 0.5..2.0 }
                    ?: return@mapNotNull null
                Entry(unescape(parts[0]), offset, scale, unescape(parts[3]))
                    .takeIf { it.key.isNotBlank() && it.fingerprint.isNotBlank() }
            }.take(MAX_ENTRIES).toList()
            return SubtitleSyncMemory(entries)
        }

        /**
         * What names one release of a video: its file name and size, the tail of the name kept
         * where the release group usually sits. Two copies of one film differ here; the same
         * copy reopened does not.
         */
        fun fingerprintOf(fileName: String, sizeBytes: Long): String {
            val name = fileName.trim().lowercase().takeLast(140)
            return if (sizeBytes > 0) "$name|$sizeBytes" else name
        }

        private fun escape(text: String): String = text
            .replace("%", "%25").replace("\t", "%09").replace("\n", "%0A").replace("\r", "%0D")

        private fun unescape(text: String): String = text
            .replace("%09", "\t").replace("%0A", "\n").replace("%0D", "\r").replace("%25", "%")
    }
}
