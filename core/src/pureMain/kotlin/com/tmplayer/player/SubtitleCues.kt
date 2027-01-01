package com.tmplayer.player

import kotlin.math.roundToLong

/**
 * A subtitle file read as lines with times, and the same file written back with its times
 * moved: what automatic sync needs from SRT, WebVTT and ASS files without asking the player.
 * Pure text work, garbage in and empty out, because subtitle files are outside data.
 *
 * Retiming rewrites only the timestamps and leaves every other byte of the file alone, so
 * styling, positions and signs survive exactly as the file carried them. That is also why it
 * is safe for ASS, whose look the player honours: the words keep their dress, only their
 * moment moves.
 */
object SubtitleCues {

    /** One line: shown from [startSec] to [endSec], [top] when the file puts it at the top. */
    data class Cue(val startSec: Double, val endSec: Double, val text: String, val top: Boolean = false)

    /** The cues in [text] of format [extension] (srt, vtt, ass, ssa); empty for anything else. */
    fun parse(text: String, extension: String): List<Cue> = when (extension.lowercase()) {
        "srt" -> parseSrt(text)
        "vtt" -> parseVtt(text)
        "ass", "ssa" -> parseAss(text)
        else -> emptyList()
    }

    /** Just the start moments, sorted: what the sync engine lines up. */
    fun starts(text: String, extension: String): List<Double> =
        parse(text, extension).map { it.startSec }.sorted()

    /**
     * The share of lettered cues that carry Arabic letters. An "Arabic" subtitle under two
     * fifths is not Arabic whatever its label says, and showing it helps nobody.
     */
    fun arabicShare(cues: List<Cue>): Double {
        var lettered = 0
        var arabic = 0
        for (cue in cues) {
            var hasLetter = false
            var hasArabic = false
            for (ch in cue.text) {
                if (ch.isLetter()) hasLetter = true
                if (ch in '؀'..'ۿ' || ch in 'ݐ'..'ݿ' || ch in 'ﭐ'..'﷿' || ch in 'ﹰ'..'﻿') hasArabic = true
            }
            if (hasLetter) {
                lettered++
                if (hasArabic) arabic++
            }
        }
        return if (lettered == 0) 0.0 else arabic.toDouble() / lettered
    }

    /** Whether [cues] can honestly be shown as Arabic. */
    fun readsAsArabic(cues: List<Cue>): Boolean = cues.isNotEmpty() && arabicShare(cues) >= 0.4

    /**
     * Arabic that was saved as UTF-8 and read back through a Windows code page comes out as a
     * line of accented Latin letters. When the text is full of that shape, the bytes are put
     * back together and read as UTF-8; the repair is only kept when the result reads as more
     * Arabic than what came in, so a French subtitle is never "repaired" into nonsense.
     */
    fun repairMojibake(text: String): String {
        // The lead bytes of Arabic UTF-8 read through Windows-1256 land on two letters that
        // genuine text uses sparingly, and through Windows-1252 on accented Latin. Either
        // shape, dense enough, is worth trying to put back together.
        val suspect = text.count { it == '\u0637' || it == '\u0638' || it in "\u00C3\u00D8\u00D9" }
        if (suspect < 8) return text
        val bytes = ByteArray(text.length)
        for ((index, ch) in text.withIndex()) {
            bytes[index] = byteOf(ch) ?: return text
        }
        // Strict UTF-8 is the judge: genuine Arabic put through this mapping almost never
        // forms valid sequences, and the repair must still read as Arabic.
        val repaired = decodeUtf8(bytes) ?: return text
        val share = arabicShare(listOf(Cue(0.0, 1.0, repaired)))
        return if (share >= 0.4 && repaired.length < text.length) repaired else text
    }

    /**
     * The byte a character came from when UTF-8 was read as Windows-1256: plain Latin-1 range
     * for most, with the Arabic letters that code page holds above it mapped back to their
     * bytes. Null for a character that could not have come from one byte.
     */
    private fun byteOf(ch: Char): Byte? = when {
        ch.code < 0x80 -> ch.code.toByte()
        ch.code in 0xA0..0xFF -> ch.code.toByte()
        else -> CP1256_HIGH[ch]?.toByte()
    }

    /** Windows-1256 bytes 0x80 to 0x9F and the Arabic block, character to byte. */
    private val CP1256_HIGH: Map<Char, Int> = mapOf(
        '\u20AC' to 0x80,
        '\u067E' to 0x81,
        '\u201A' to 0x82,
        '\u0192' to 0x83,
        '\u201E' to 0x84,
        '\u2026' to 0x85,
        '\u2020' to 0x86,
        '\u2021' to 0x87,
        '\u02C6' to 0x88,
        '\u2030' to 0x89,
        '\u0679' to 0x8A,
        '\u2039' to 0x8B,
        '\u0152' to 0x8C,
        '\u0686' to 0x8D,
        '\u0698' to 0x8E,
        '\u0688' to 0x8F,
        '\u06AF' to 0x90,
        '\u2018' to 0x91,
        '\u2019' to 0x92,
        '\u201C' to 0x93,
        '\u201D' to 0x94,
        '\u2022' to 0x95,
        '\u2013' to 0x96,
        '\u2014' to 0x97,
        '\u06A9' to 0x98,
        '\u2122' to 0x99,
        '\u0691' to 0x9A,
        '\u203A' to 0x9B,
        '\u0153' to 0x9C,
        '\u200C' to 0x9D,
        '\u200D' to 0x9E,
        '\u06BA' to 0x9F,
        '\u060C' to 0xA1,
        '\u06BE' to 0xAA,
        '\u061B' to 0xBA,
        '\u061F' to 0xBF,
        '\u06C1' to 0xC0,
        '\u0621' to 0xC1,
        '\u0622' to 0xC2,
        '\u0623' to 0xC3,
        '\u0624' to 0xC4,
        '\u0625' to 0xC5,
        '\u0626' to 0xC6,
        '\u0627' to 0xC7,
        '\u0628' to 0xC8,
        '\u0629' to 0xC9,
        '\u062A' to 0xCA,
        '\u062B' to 0xCB,
        '\u062C' to 0xCC,
        '\u062D' to 0xCD,
        '\u062E' to 0xCE,
        '\u062F' to 0xCF,
        '\u0630' to 0xD0,
        '\u0631' to 0xD1,
        '\u0632' to 0xD2,
        '\u0633' to 0xD3,
        '\u0634' to 0xD4,
        '\u0635' to 0xD5,
        '\u0636' to 0xD6,
        '\u0637' to 0xD8,
        '\u0638' to 0xD9,
        '\u0639' to 0xDA,
        '\u063A' to 0xDB,
        '\u0640' to 0xDC,
        '\u0641' to 0xDD,
        '\u0642' to 0xDE,
        '\u0643' to 0xDF,
        '\u0644' to 0xE1,
        '\u0645' to 0xE3,
        '\u0646' to 0xE4,
        '\u0647' to 0xE5,
        '\u0648' to 0xE6,
        '\u0649' to 0xEC,
        '\u064A' to 0xED,
        '\u064B' to 0xF0,
        '\u064C' to 0xF1,
        '\u064D' to 0xF2,
        '\u064E' to 0xF3,
        '\u064F' to 0xF5,
        '\u0650' to 0xF6,
        '\u0651' to 0xF8,
        '\u0652' to 0xFA,
        '\u200E' to 0xFD,
        '\u200F' to 0xFE,
        '\u06D2' to 0xFF,
    )

    /** Strict UTF-8 by hand, so this stays pure: null on the first bad sequence. */
    private fun decodeUtf8(bytes: ByteArray): String? {
        val out = StringBuilder(bytes.size)
        var at = 0
        while (at < bytes.size) {
            val first = bytes[at].toInt() and 0xFF
            val (length, seed) = when {
                first < 0x80 -> 1 to first
                first in 0xC2..0xDF -> 2 to (first and 0x1F)
                first in 0xE0..0xEF -> 3 to (first and 0x0F)
                first in 0xF0..0xF4 -> 4 to (first and 0x07)
                else -> return null
            }
            if (at + length > bytes.size) return null
            var code = seed
            for (i in 1 until length) {
                val next = bytes[at + i].toInt() and 0xFF
                if (next !in 0x80..0xBF) return null
                code = (code shl 6) or (next and 0x3F)
            }
            when {
                length == 2 && code < 0x80 -> return null
                length == 3 && code < 0x800 -> return null
                length == 4 && code < 0x10000 -> return null
                code in 0xD800..0xDFFF || code > 0x10FFFF -> return null
            }
            if (code < 0x10000) {
                out.append(code.toChar())
            } else {
                val rest = code - 0x10000
                out.append((0xD800 + (rest shr 10)).toChar())
                out.append((0xDC00 + (rest and 0x3FF)).toChar())
            }
            at += length
        }
        return out.toString()
    }

    /**
     * [text] with every cue time moved by [correction]: shown at cue times scale plus offset.
     * A cue pushed wholly before the start is dropped from SRT and WebVTT by clamping it to
     * the first instant with no length the player would show; ASS keeps its line at zero.
     * An identity correction returns the text untouched.
     */
    fun retime(text: String, extension: String, correction: SubtitleSync.Correction): String {
        if (correction.isIdentity) return text
        return when (extension.lowercase()) {
            "srt", "vtt" -> retimeArrow(text, extension.lowercase() == "vtt", correction)
            "ass", "ssa" -> retimeAss(text, correction)
            else -> text
        }
    }

    // ---- SRT and WebVTT --------------------------------------------------------------------

    private val ARROW = Regex(
        """(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})\s*-->\s*(\d{1,2}):(\d{2}):(\d{2})[,.](\d{1,3})"""
    )
    private val ARROW_SHORT = Regex(
        """(\d{1,2}):(\d{2})[,.](\d{1,3})\s*-->\s*(\d{1,2}):(\d{2})[,.](\d{1,3})"""
    )

    private fun parseSrt(text: String): List<Cue> = parseArrow(text)

    private fun parseVtt(text: String): List<Cue> = parseArrow(text)

    private fun parseArrow(text: String): List<Cue> {
        val cues = mutableListOf<Cue>()
        val lines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        var index = 0
        while (index < lines.size) {
            val line = lines[index]
            val times = arrowTimes(line)
            if (times == null) {
                index++
                continue
            }
            val body = mutableListOf<String>()
            index++
            while (index < lines.size && lines[index].isNotBlank()) {
                body += lines[index]
                index++
            }
            val words = body.joinToString("\n")
                .replace(Regex("<[^>]+>"), "")
                .trim()
            if (words.isNotEmpty() && times.second > times.first) {
                cues += Cue(times.first, times.second, words, top = line.contains("line:0"))
            }
        }
        return cues
    }

    private fun arrowTimes(line: String): Pair<Double, Double>? {
        ARROW.find(line)?.let { match ->
            val v = match.groupValues
            return clock(v[1], v[2], v[3], v[4]) to clock(v[5], v[6], v[7], v[8])
        }
        ARROW_SHORT.find(line)?.let { match ->
            val v = match.groupValues
            return clock("0", v[1], v[2], v[3]) to clock("0", v[4], v[5], v[6])
        }
        return null
    }

    private fun clock(hours: String, minutes: String, seconds: String, fraction: String): Double {
        val h = hours.toIntOrNull() ?: return 0.0
        val m = minutes.toIntOrNull() ?: return 0.0
        val s = seconds.toIntOrNull() ?: return 0.0
        val ms = fraction.padEnd(3, '0').take(3).toIntOrNull() ?: 0
        return h * 3600.0 + m * 60.0 + s + ms / 1000.0
    }

    private fun retimeArrow(text: String, vtt: Boolean, correction: SubtitleSync.Correction): String {
        fun moved(sec: Double): String = formatClock(correction.shownAt(sec).coerceAtLeast(0.0), vtt)
        var out = ARROW.replace(text) { match ->
            val v = match.groupValues
            val start = clock(v[1], v[2], v[3], v[4])
            val end = clock(v[5], v[6], v[7], v[8])
            "${moved(start)} --> ${moved(end)}"
        }
        out = ARROW_SHORT.replace(out) { match ->
            val v = match.groupValues
            val start = clock("0", v[1], v[2], v[3])
            val end = clock("0", v[4], v[5], v[6])
            "${moved(start)} --> ${moved(end)}"
        }
        return out
    }

    private fun formatClock(sec: Double, vtt: Boolean): String {
        val totalMs = (sec * 1000).roundToLong().coerceAtLeast(0)
        val h = totalMs / 3_600_000
        val m = totalMs % 3_600_000 / 60_000
        val s = totalMs % 60_000 / 1000
        val ms = totalMs % 1000
        val mark = if (vtt) "." else ","
        return "${pad(h, 2)}:${pad(m, 2)}:${pad(s, 2)}$mark${pad(ms, 3)}"
    }

    private fun pad(value: Long, width: Int): String = value.toString().padStart(width, '0')

    // ---- ASS and SSA -----------------------------------------------------------------------

    /** The field order an ASS file declares, or the usual one when it declares none. */
    private fun assFormat(lines: List<String>): List<String> {
        var inEvents = false
        for (line in lines) {
            val trimmed = line.trim()
            if (trimmed.startsWith("[")) inEvents = trimmed.equals("[Events]", ignoreCase = true)
            if (inEvents && trimmed.startsWith("Format:", ignoreCase = true)) {
                return trimmed.substringAfter(':').split(',').map { it.trim().lowercase() }
            }
        }
        return listOf("layer", "start", "end", "style", "name", "marginl", "marginr", "marginv", "effect", "text")
    }

    private fun parseAss(text: String): List<Cue> {
        val lines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val format = assFormat(lines)
        val startAt = format.indexOf("start")
        val endAt = format.indexOf("end")
        val textAt = format.indexOf("text")
        if (startAt < 0 || endAt < 0) return emptyList()
        val cues = mutableListOf<Cue>()
        for (line in lines) {
            val trimmed = line.trim()
            if (!trimmed.startsWith("Dialogue:", ignoreCase = true)) continue
            val fields = splitAssFields(trimmed.substringAfter(':'), format.size)
            val start = assClock(fields.getOrNull(startAt)) ?: continue
            val end = assClock(fields.getOrNull(endAt)) ?: continue
            val raw = if (textAt >= 0) fields.getOrNull(textAt).orEmpty() else ""
            // Drawing commands are pictures, not words.
            if (raw.contains("\\p1") || raw.contains("\\p2") || raw.contains("\\p3") || raw.contains("\\p4")) continue
            val top = Regex("""\\an[789]""").containsMatchIn(raw)
            val words = raw
                .replace(Regex("""\{[^}]*\}"""), "")
                .replace("\\N", "\n").replace("\\n", "\n").replace("\\h", " ")
                .trim()
            if (words.isNotEmpty() && end > start) cues += Cue(start, end, words, top)
        }
        return cues
    }

    /** ASS fields, the last one holding commas of its own. */
    private fun splitAssFields(body: String, count: Int): List<String> {
        if (count <= 1) return listOf(body.trim())
        val fields = mutableListOf<String>()
        var rest = body
        while (fields.size < count - 1) {
            val comma = rest.indexOf(',')
            if (comma < 0) break
            fields += rest.substring(0, comma).trim()
            rest = rest.substring(comma + 1)
        }
        fields += rest.trim()
        return fields
    }

    private fun assClock(value: String?): Double? {
        val parts = value?.trim()?.split(':') ?: return null
        if (parts.size != 3) return null
        val h = parts[0].toIntOrNull() ?: return null
        val m = parts[1].toIntOrNull() ?: return null
        val secParts = parts[2].split('.')
        val s = secParts.getOrNull(0)?.toIntOrNull() ?: return null
        val centis = secParts.getOrNull(1)?.padEnd(2, '0')?.take(2)?.toIntOrNull() ?: 0
        return h * 3600.0 + m * 60.0 + s + centis / 100.0
    }

    private fun formatAssClock(sec: Double): String {
        val totalCentis = (sec.coerceAtLeast(0.0) * 100).roundToLong()
        val h = totalCentis / 360_000
        val m = totalCentis % 360_000 / 6_000
        val s = totalCentis % 6_000 / 100
        val centis = totalCentis % 100
        return "$h:${pad(m, 2)}:${pad(s, 2)}.${pad(centis, 2)}"
    }

    private fun retimeAss(text: String, correction: SubtitleSync.Correction): String {
        val lines = text.replace("\r\n", "\n").replace('\r', '\n').split('\n')
        val format = assFormat(lines)
        val startAt = format.indexOf("start")
        val endAt = format.indexOf("end")
        if (startAt < 0 || endAt < 0) return text
        return lines.joinToString("\n") { line ->
            val trimmed = line.trimStart()
            if (!trimmed.startsWith("Dialogue:", ignoreCase = true)) {
                line
            } else {
                val fields = splitAssFields(trimmed.substringAfter(':'), format.size).toMutableList()
                val start = assClock(fields.getOrNull(startAt))
                val end = assClock(fields.getOrNull(endAt))
                if (start == null || end == null || fields.size <= maxOf(startAt, endAt)) {
                    line
                } else {
                    fields[startAt] = formatAssClock(correction.shownAt(start))
                    fields[endAt] = formatAssClock(correction.shownAt(end))
                    "Dialogue: " + fields.joinToString(",")
                }
            }
        }
    }
}
