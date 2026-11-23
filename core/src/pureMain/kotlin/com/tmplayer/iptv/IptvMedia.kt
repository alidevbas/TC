package com.tmplayer.iptv

/**
 * A feed title as the app's own MediaItem: the shelves, the grid, the detail panel and the
 * player all take this shape and never learn the source. The stream's address rides in the
 * item's own [com.tmplayer.data.MediaItem.externalUrl] and the poster in its
 * [com.tmplayer.data.MediaItem.externalPoster]; [fileId] stays 0, which is how the player and
 * every shelf tell a feed item from a Telegram file. Nothing in the shared model had to grow
 * beyond those two fields.
 */
object IptvMedia {

    /** One stream address carried as a MediaItem: builds the item to open. */
    fun item(
        account: IptvAccount,
        title: IptvTitle,
        durationSec: Int = 0,
    ): com.tmplayer.data.MediaItem {
        val uri = if (title.live) {
            account.liveUrl(title.id, title.ext)
        } else {
            account.videoUrl(title.id, title.ext)
        }
        return com.tmplayer.data.MediaItem(
            chatId = chatIdOf(account),
            messageId = title.id,
            fileId = 0,
            title = title.name,
            sizeBytes = 0L,
            durationSec = durationSec,
            mimeType = if (title.live) "application/x-mpegURL" else "video/mp4",
            thumbnailFileId = 0,
            miniThumbnail = null,
            date = 0,
            fileName = title.name,
            externalUrl = uri,
            externalPoster = title.poster,
        )
    }

    /** A relay episode: the stream comes from the master playlist the relay rewrites. */
    fun relayItem(
        account: IptvAccount,
        episode: IptvEpisode,
        playUrl: String,
    ): com.tmplayer.data.MediaItem = com.tmplayer.data.MediaItem(
        chatId = chatIdOf(account),
        messageId = episode.id,
        fileId = 0,
        title = episode.title,
        sizeBytes = 0L,
        durationSec = 0,
        mimeType = "application/x-mpegURL",
        thumbnailFileId = 0,
        miniThumbnail = null,
        date = 0,
        fileName = episode.title,
        externalUrl = playUrl,
        externalPoster = "",
    )

    /** The address a feed item plays from, or null for an ordinary Telegram video. */
    fun streamUriOf(item: com.tmplayer.data.MediaItem): String? =
        item.externalUrl.takeIf { it.startsWith("http") }

    /** A stable chat id for one account, in the negative range Telegram never uses. */
    fun chatIdOf(account: IptvAccount): Long = -(account.id.hashCode().toLong() and 0x7FFFFFFFL) - 10_000_000L

    /** Whether this item came from a feed: it plays a web address instead of a Telegram file. */
    fun isFeed(item: com.tmplayer.data.MediaItem): Boolean = item.externalUrl.startsWith("http")
}
