package com.tmplayer.cast

import java.io.File

/**
 * The line start moments of a Matroska file's embedded subtitle tracks, read from its Cues
 * index alone: the reference automatic subtitle sync lines an outside file up against. No
 * frame is demuxed and no subtitle text is read, so a downloaded film costs a few small reads
 * at its head and tail.
 *
 * Only text tracks count, forced ones are left out (a forced track has a line here and there,
 * not the dialogue), and a track must hold a fair share of the longest track's lines before it
 * is trusted as the film's dialogue rather than signs or songs. At most three tracks answer,
 * longest first.
 */
object MkvSubtitleTimes {

    /** Codecs whose cue points are line starts a viewer would recognise as dialogue. */
    private val TEXT_CODECS = setOf(
        "S_TEXT/UTF8", "S_TEXT/ASS", "S_TEXT/SSA", "S_TEXT/WEBVTT", "S_SSA", "S_ASS",
    )

    /** Line starts per embedded text track of [file], in seconds, longest track first. */
    fun of(file: File): List<List<Double>> =
        if (file.isFile && file.length() > 0) of(FileCastSource(file)) else emptyList()

    /** Line starts per embedded text track of [source], in seconds, longest track first. */
    fun of(source: CastSource): List<List<Double>> = runCatching {
        val header = CastCursor(source).use { Matroska.header(it) }
        if (!header.docType.contains("matroska", ignoreCase = true) &&
            !header.docType.contains("webm", ignoreCase = true)
        ) {
            return@runCatching emptyList()
        }
        val tracks = header.tracks.filter { track ->
            track.type == 17 && !track.forced && track.codecId.uppercase() in TEXT_CODECS
        }
        if (tracks.isEmpty() || header.cuesAt == null) return@runCatching emptyList()
        val perTrack = tracks.map { track ->
            CastCursor(source).use { cursor -> Matroska.cues(cursor, header, track.number) }
                .map { it.timeNs / 1_000_000_000.0 }
                .filter { it >= 0.0 }
                .sorted()
                .distinct()
        }.filter { it.size >= MIN_LINES }
        val longest = perTrack.maxOfOrNull { it.size } ?: return@runCatching emptyList()
        perTrack
            .filter { it.size * 10 >= longest * 3 }
            .sortedByDescending { it.size }
            .take(MAX_TRACKS)
    }.getOrDefault(emptyList())

    private const val MIN_LINES = 20
    private const val MAX_TRACKS = 3
}
