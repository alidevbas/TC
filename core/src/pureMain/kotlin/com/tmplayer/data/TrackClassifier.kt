package com.tmplayer.data

/**
 * A music message that may belong in the music library: a TDLib audio message.
 *
 * The library shows the audio messages of the channels the viewer picked, so the feed maps the
 * app's media model onto this and asks [isTrack]. The distinction between music and a voice note
 * is made before this, in the mapper: only a `MessageAudio` ever becomes a [MediaItem]
 * ([MediaMapper.fromAudioMessage]), a `MessageVoiceNote` never does, so by the time an item
 * reaches here its mime type saying audio is enough. A voice note and a music file can both
 * arrive as `audio/ogg`, so no rule on this shape alone could tell them apart.
 */
data class TrackCandidate(
    /** True for an audio file; false for anything else, which is never a track. */
    val isAudio: Boolean,
    /** The track's length in seconds, as Telegram states it. */
    val durationSeconds: Long,
)

/**
 * Whether [candidate] is a track: an audio file with a length Telegram stated. A duration of 0
 * or less means Telegram stated no length, so it cannot be a track.
 */
fun isTrack(candidate: TrackCandidate): Boolean =
    candidate.isAudio && candidate.durationSeconds > 0

/**
 * This item as a [TrackCandidate] for the music library. [TrackCandidate.isAudio] is whether
 * the mime type says audio: a video or a file of another kind is never a track, and the
 * duration is Telegram's own, 0 where it stated none.
 */
fun MediaItem.toTrackCandidate(): TrackCandidate =
    TrackCandidate(
        isAudio = mimeType.startsWith("audio/"),
        durationSeconds = durationSec.toLong(),
    )

/** The tracks among [this], in the order the list came (newest first from history): the library. */
fun List<MediaItem>.tracks(): List<MediaItem> = filter { isTrack(it.toTrackCandidate()) }

/** The file extensions a music file arrives with, for stripping one off a shown name. */
private val AUDIO_EXTENSIONS = setOf(
    "mp3", "m4a", "flac", "ogg", "opus", "wav", "aac", "wma", "aiff", "aif", "alac", "mka",
)

/** [name] without its trailing audio extension, where it has one; anything else is left alone. */
private fun stripAudioExtension(name: String): String {
    val trimmed = name.trim()
    val dot = trimmed.lastIndexOf('.')
    if (dot <= 0) return trimmed
    if (trimmed.substring(dot + 1).lowercase() !in AUDIO_EXTENSIONS) return trimmed
    return trimmed.substring(0, dot).trim()
}

/**
 * [name] as a performer and a title, where it is written "Performer - Title", with a hyphen or
 * an en dash between them. Null when there is no separator, or when either side is blank.
 */
private fun splitPerformerTitle(name: String): Pair<String, String>? {
    for (separator in listOf(" - ", " " + "\u2013" + " ")) {
        val at = name.indexOf(separator)
        if (at <= 0) continue
        val performer = name.substring(0, at).trim()
        val title = name.substring(at + separator.length).trim()
        if (performer.isNotEmpty() && title.isNotEmpty()) return performer to title
    }
    return null
}

/**
 * The performer of this track, read off the name music files are named by
 * ("Performer - Title.mp3"), from the file name first and the title when the file name names
 * none. Empty when neither names one. The mapper carries no performer: [MediaItem] has no
 * field for it, and the audio message's own performer is lost on the way in, so this is the
 * read the library has; see [MediaMapper.fromAudioMessage].
 */
fun MediaItem.trackPerformer(): String {
    splitPerformerTitle(stripAudioExtension(fileName))?.first?.takeIf { it.isNotBlank() }?.let { return it }
    return splitPerformerTitle(stripAudioExtension(title))?.first.orEmpty()
}

/**
 * The title to show for this track: the name without its performer and its file extension.
 * A file named "Performer - Title.mp3" shows "Title"; a file with no performer shows its own
 * name; a file Telegram named shows the title Telegram shows, which is the audio's own title
 * or the caption's first line. Where the file name and the title disagree, the file name wins,
 * since music files are named "Performer - Title" and the title alone is often only the song.
 */
fun MediaItem.trackTitle(): String {
    splitPerformerTitle(stripAudioExtension(fileName))?.second?.takeIf { it.isNotBlank() }?.let { return it }
    splitPerformerTitle(stripAudioExtension(title))?.second?.takeIf { it.isNotBlank() }?.let { return it }
    val plainTitle = stripAudioExtension(title)
    val plainName = stripAudioExtension(fileName)
    if (plainTitle.isNotBlank() && !plainTitle.equals(plainName, ignoreCase = true)) return plainTitle
    if (plainName.isNotBlank()) return plainName
    return title.ifBlank { fileName }
}

/**
 * Whether this track matches one search word, over its title, performer and file name. The
 * caption is not searched: a channel's repeated line under every post would match every track.
 */
fun MediaItem.matchesMusicQuery(word: String): Boolean {
    if (word.isBlank()) return true
    val needle = word.lowercase()
    return trackTitle().lowercase().contains(needle) ||
        trackPerformer().lowercase().contains(needle) ||
        fileName.lowercase().contains(needle)
}
