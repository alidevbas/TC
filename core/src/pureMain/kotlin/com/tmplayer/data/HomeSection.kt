package com.tmplayer.data

/**
 * Home's view: everything as it was, films only, or shows only.
 *
 * A film is a file the shelf already draws as a 2:3 poster ([SeriesShelf.isFilm]); a show is a
 * grouped series ([ShelfEntry.Show]) or a lone episode, whose name carries a season or episode
 * marker. Anything else, a clip or a lecture, belongs to All only: the split is a view, not a
 * claim about what the file is.
 */
enum class HomeSection { All, Movies, Series }

/**
 * Whether a feed title ([com.tmplayer.iptv], its media kind unknown to the section) belongs in
 * [this] section, read off its name: an episode's title says which season and episode it is.
 */
fun HomeSection.matchesFeedItem(item: MediaItem): Boolean = when (this) {
    HomeSection.All -> true
    HomeSection.Movies -> !item.isFeedEpisode
    HomeSection.Series -> item.isFeedEpisode
}

/** Whether a feed title names an episode (a series' hour) rather than a film or a channel. */
private val MediaItem.isFeedEpisode: Boolean
    get() = externalUrl.isNotBlank() &&
        Regex("S\\d{1,2}\\s*E\\d{1,2}|الحلقة|موسم", RegexOption.IGNORE_CASE).containsMatchIn(title)

/** Whether [item] is a film for the Movies view. */
fun MediaItem.isFilmForSection(): Boolean = SeriesShelf.isFilm(this)

/** Whether [item] is a show episode for the Series view. */
fun MediaItem.isSeriesForSection(): Boolean = parsedName.isSeries

/**
 * Whether a bare name reads as a film, for a resume or saved line that keeps no file: a year and
 * no episode marker, the same shape [SeriesShelf.isFilm] asks of a file, or a name that declares
 * itself a film ([MediaName.declaresFilm]) or carries release markers. [durationSec] is the
 * line's length where it is kept (0 when unknown): a feature length with a title specific enough
 * to name it counts too, as it does for a file, and a short file with markers is a clip.
 */
fun isFilmName(title: String, durationSec: Int = 0): Boolean {
    val name = MediaName.parse(title)
    if (name.isSeries || name.extra != null || name.title.isBlank()) return false
    if (name.year != null) return true
    if (EpisodeCopies.markers(title).isNotEmpty() && (durationSec <= 0 || durationSec >= SameVideo.SHORT_SEC)) return true
    if (MediaName.declaresFilm(title)) return true
    return durationSec >= SeriesShelf.FILM_MIN_SEC && name.titleKey.contains(' ')
}

/** Whether a bare name reads as a show episode. */
fun isSeriesName(title: String): Boolean = MediaName.parse(title).isSeries

/** Whether [entry] belongs in [section]: All takes everything. */
fun HomeSection.matches(entry: ShelfEntry): Boolean = when (this) {
    HomeSection.All -> true
    HomeSection.Movies -> entry is ShelfEntry.File && entry.item.isFilmForSection()
    HomeSection.Series -> when (entry) {
        is ShelfEntry.Show -> true
        is ShelfEntry.File -> entry.item.isSeriesForSection()
    }
}

/** Whether a resume line belongs in [section], judged by its title alone. */
fun HomeSection.matchesRecord(record: ResumeRecord): Boolean = when (this) {
    HomeSection.All -> true
    HomeSection.Movies -> isFilmName(record.title, record.durationSec)
    HomeSection.Series -> isSeriesName(record.title)
}

/** Whether a watch later line belongs in [section]. A whole show saved as one line is a show. */
fun HomeSection.matchesRecord(record: WatchLaterRecord): Boolean = when (this) {
    HomeSection.All -> true
    HomeSection.Movies -> !record.isShow && isFilmName(record.fileName.ifBlank { record.title }, record.durationSec)
    HomeSection.Series -> record.isShow || isSeriesName(record.fileName.ifBlank { record.title })
}

/** Whether a video belongs in [section]. */
fun HomeSection.matchesItem(item: MediaItem): Boolean = when (this) {
    HomeSection.All -> true
    HomeSection.Movies -> item.isFilmForSection()
    HomeSection.Series -> item.isSeriesForSection()
}

/**
 * This row with only the cards [section] keeps, or null when nothing is left.
 *
 * A row still asking Telegram keeps its placeholder strip, so a slow chat does not vanish while
 * the section is picked. A list's count is the kept cards: its page is a separate place and reads
 * the whole list on its own.
 */
fun HomeRow.filteredFor(section: HomeSection): HomeRow? {
    if (section == HomeSection.All) return this
    return when (this) {
        is HomeRow.Continue -> {
            val kept = records.filter { section.matchesRecord(it) }
            val keptMore = more.filter { section.matchesRecord(it) }
            if (kept.isEmpty() && keptMore.isEmpty()) null else copy(records = kept, more = keptMore)
        }
        is HomeRow.WatchLater -> {
            val kept = records.filter { section.matchesRecord(it) }
            val keptMore = more.filter { section.matchesRecord(it) }
            if (kept.isEmpty() && keptMore.isEmpty()) null else copy(records = kept, more = keptMore)
        }
        is HomeRow.Listed -> {
            val kept = records.filter { section.matchesRecord(it) }
            if (kept.isEmpty()) null else copy(records = kept, count = kept.size)
        }
        is HomeRow.NewEpisodes -> if (section == HomeSection.Series) this else null
        is HomeRow.Chat -> {
            if (!loaded) return this
            val kept = entries.filter { section.matches(it) }
            val keptMore = more.filter { section.matchesItem(it) }
            if (kept.isEmpty() && keptMore.isEmpty()) null else copy(entries = kept, more = keptMore)
        }
        is HomeRow.Recent -> {
            if (!loaded) return this
            val kept = entries.filter { section.matches(it) }
            if (kept.isEmpty()) null else copy(entries = kept)
        }
        // A feed's titles all carry one chat id (their account's), so the section's own match
        // decides: Movies keeps the films and live channels, Series the shows' episodes.
        is HomeRow.Feed -> {
            val kept = items.filter { section.matchesFeedItem(it) }
            if (kept.isEmpty()) null else copy(items = kept)
        }
    }
}

/** The chats an entry came from: a file's own chat, a show's episodes' chats. */
fun entryChatIds(entry: ShelfEntry): Set<Long> = when (entry) {
    is ShelfEntry.File -> setOf(entry.item.chatId)
    is ShelfEntry.Show -> entry.series.episodes.map { it.item.chatId }.toSet()
}

/**
 * Every card of [section] across Home's rows, in row order, each card once: the Movies and
 * Series shelves on TC's home. Only the rows that hold shelf entries feed it (a chat's row and
 * Recently added); Continue watching, Watch later and the lists keep their own rows.
 */
fun HomeSection.collect(rows: List<HomeRow>): List<ShelfEntry> {
    if (this == HomeSection.All) return emptyList()
    val seen = HashSet<String>()
    val out = ArrayList<ShelfEntry>()
    for (row in rows) {
        val entries = when (row) {
            is HomeRow.Chat -> row.entries
            is HomeRow.Recent -> row.entries
            else -> continue
        }
        for (entry in entries) {
            if (matches(entry) && seen.add(entry.key)) out += entry
        }
    }
    return out
}

/**
 * This row with only one chat's cards, or null when the chat has nothing in it. A chat's own row
 * is itself or gone; the other rows keep their cards from that chat. A list keeps its count from
 * the kept cards, as [filteredFor] does.
 */
fun HomeRow.forChat(chatId: Long): HomeRow? = when (this) {
    is HomeRow.Chat -> if (this.chatId == chatId) this else null
    is HomeRow.Recent -> {
        if (!loaded) return this
        val kept = entries.filter { chatId in entryChatIds(it) }
        if (kept.isEmpty()) null else copy(entries = kept)
    }
    is HomeRow.Continue -> {
        val kept = records.filter { it.chatId == chatId }
        val keptMore = more.filter { it.chatId == chatId }
        if (kept.isEmpty() && keptMore.isEmpty()) null else copy(records = kept, more = keptMore)
    }
    is HomeRow.WatchLater -> {
        val kept = records.filter { it.chatId == chatId }
        val keptMore = more.filter { it.chatId == chatId }
        if (kept.isEmpty() && keptMore.isEmpty()) null else copy(records = kept, more = keptMore)
    }
    is HomeRow.Listed -> {
        val kept = records.filter { it.chatId == chatId }
        if (kept.isEmpty()) null else copy(records = kept, count = kept.size)
    }
    is HomeRow.NewEpisodes -> {
        val kept = episodes.filter { it.item.chatId == chatId }
        if (kept.isEmpty()) null else copy(episodes = kept)
    }
    is HomeRow.Feed -> if (items.isNotEmpty() && items.first().chatId == chatId) this else null
}

/**
 * The category chips on TC's home: each starred chat that has videos, or is still asking
 * Telegram, in row order. A chat with nothing yet shows no chip.
 */
fun categoriesOf(rows: List<HomeRow>): List<Pair<Long, String>> =
    rows.filterIsInstance<HomeRow.Chat>()
        .filter { !it.loaded || it.entries.isNotEmpty() }
        .map { it.chatId to it.title }
