package com.tmplayer.ui.browse

import android.content.Context
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem as Media3Item
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.DefaultDataSource
import androidx.media3.exoplayer.DefaultRenderersFactory
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.DefaultMediaSourceFactory
import androidx.media3.extractor.DefaultExtractorsFactory
import androidx.media3.session.MediaSession
import com.tmplayer.data.Failures
import com.tmplayer.data.LocalDownloads
import com.tmplayer.data.MediaItem
import com.tmplayer.data.SettingsStore
import com.tmplayer.data.Td
import com.tmplayer.data.TdSession
import com.tmplayer.platform.JobFailures
import com.tmplayer.player.BackgroundPlayback
import com.tmplayer.player.PlaybackService
import com.tmplayer.player.Skip
import com.tmplayer.player.TdDataSource
import com.tmplayer.player.streamType
import com.tmplayer.player.tdFileUri
import dev.g000sha256.tdl.TdlClient
import io.github.anilbeesetti.nextlib.media3ext.ffdecoder.NextRenderersFactory
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** What pressing Repeat again does: off, the whole queue again, or this track again. */
enum class MusicRepeatMode {
    Off,
    All,
    One,
}

/** A track as the player shows it: its title, and its performer where the name carries one. */
internal data class TrackDisplay(val title: String, val performer: String)

/**
 * The title and performer of [item], read off its name.
 *
 * Telegram's audio message carries a performer and a title of its own, but [MediaItem] does not
 * keep them (see [MediaMapper], which maps videos only), so the name is what there is: music
 * files are usually named "Artist - Title.mp3", and that split is what is shown. A name with no
 * " - " in it is the title with no performer, and a generic name falls back to the caption's
 * first line, which is what [MediaItem.title] already is. A proper performer field, from
 * TDLib's audio metadata, is work for the track definition, not here.
 */
internal fun trackDisplay(item: MediaItem): TrackDisplay {
    val name = item.title.ifBlank { item.fileName }.stripExtension()
    val parts = name.split(" - ", limit = 2).map { it.trim() }
    return if (parts.size == 2 && parts[0].isNotEmpty() && parts[1].isNotEmpty()) {
        TrackDisplay(title = parts[1], performer = parts[0])
    } else {
        TrackDisplay(title = name, performer = "")
    }
}

/** [name] without its file extension, where the end looks like one ("mp3", "flac", "opus"). */
private fun String.stripExtension(): String {
    val dot = lastIndexOf('.')
    if (dot <= 0) return this
    val suffix = substring(dot + 1)
    if (suffix.length !in 2..5 || !suffix.all { it.isLetterOrDigit() }) return this
    return substring(0, dot)
}

/**
 * The music player: one queue, its ExoPlayer, and the media session that carries it to the
 * notification, the lock screen and the background.
 *
 * Held by the process ([ShellViewModels] in MainActivity) rather than the activity, like the
 * Reels feed: playback carries on while the viewer looks elsewhere, and the queue is still
 * there when they come back.
 *
 * The player is the app's own, built the way the reel player builds its inline one
 * ([NextRenderersFactory] and the same TDLib data source over `tdfile://`), so a track streams
 * straight from Telegram, and from its downloaded copy where one is on the device
 * ([LocalDownloads], the same check the video player makes). There is no second player library.
 *
 * The whole queue goes into the player as one playlist, so Next and Previous, the lock screen
 * and the headset all work through the session, and shuffle and repeat are the player's own:
 * [Player.REPEAT_MODE_ALL] for [MusicRepeatMode.All], [Player.REPEAT_MODE_ONE] for
 * [MusicRepeatMode.One], and [ExoPlayer.setShuffleModeEnabled]. The flows here stay in the
 * queue's own order: the current index is found by the playing item's id, so a shuffled order
 * never renumbers the queue the screen shows.
 *
 * Background play is [PlaybackService]: the session is handed over when playback starts, while
 * the app is in the foreground and Android still lets it start a foreground service, and Media3
 * drives the notification and the foreground state from the session from then on. Pausing lets
 * the foreground go at once, so the paused notification can be swiped away, and swiping it, or
 * the app away from Recents, stops the player through [stop]. A stop keeps the queue and the
 * track, so pressing play again starts the same track over; only signing out clears them
 * ([onCleared]).
 */
@OptIn(UnstableApi::class)
class MusicPlayerViewModel(
    private val appContext: Context,
) : ViewModel(JobFailures.viewModelScope("MusicPlayer")) {

    private val _current = MutableStateFlow<MediaItem?>(null)
    val current: StateFlow<MediaItem?> = _current.asStateFlow()

    private val _isPlaying = MutableStateFlow(false)
    val isPlaying: StateFlow<Boolean> = _isPlaying.asStateFlow()

    private val _positionSec = MutableStateFlow(0)
    val positionSec: StateFlow<Int> = _positionSec.asStateFlow()

    private val _durationSec = MutableStateFlow(0)
    val durationSec: StateFlow<Int> = _durationSec.asStateFlow()

    private val _queue = MutableStateFlow<List<MediaItem>>(emptyList())
    val queue: StateFlow<List<MediaItem>> = _queue.asStateFlow()

    private val _currentIndex = MutableStateFlow(0)
    val currentIndex: StateFlow<Int> = _currentIndex.asStateFlow()

    private val _shuffle = MutableStateFlow(false)
    val shuffle: StateFlow<Boolean> = _shuffle.asStateFlow()

    private val _repeat = MutableStateFlow(MusicRepeatMode.Off)
    val repeat: StateFlow<MusicRepeatMode> = _repeat.asStateFlow()

    /** The last failure to say out loud (offline, an unplayable file), or null when none. */
    private val _error = MutableStateFlow<String?>(null)
    val error: StateFlow<String?> = _error.asStateFlow()

    private val settings by lazy { SettingsStore(appContext) }

    /** Whether the app lock asks on open: the session then names no track, like the video player. */
    private var sessionPrivate = false

    /** The TDLib client the player streams through, or null before the first play. */
    private var client: TdlClient? = null

    /** The session [client] came from: its [TdSession.isCurrent] says whether it is still live. */
    private var clientSession: TdSession? = null

    private var exo: ExoPlayer? = null
    private var session: MediaSession? = null

    /** True while the session is in [PlaybackService]'s hands. */
    private var handedOver = false

    /** True while the player is being taken apart, so its own idle state is not a stop. */
    private var releasing = false

    private var playJob: Job? = null

    private val listener = object : Player.Listener {
        override fun onPlaybackStateChanged(state: Int) {
            val player = exo ?: return
            when (state) {
                // The session's stop: the paused notification swiped away, or the headset's stop.
                // The player's own release never reaches here ([releasing]).
                Player.STATE_IDLE -> if (handedOver && !releasing) stop()
                Player.STATE_ENDED -> {
                    _isPlaying.value = false
                    _positionSec.value = _durationSec.value
                }
                Player.STATE_READY -> {
                    val durationMs = player.duration
                    if (durationMs > 0) _durationSec.value = (durationMs / 1000).toInt()
                }
                else -> Unit
            }
        }

        override fun onIsPlayingChanged(isPlaying: Boolean) {
            _isPlaying.value = isPlaying
            // Only while handed over: a video's session in the service must not hear about
            // this player's pauses, and this player's own grace follows its own intent.
            if (handedOver) PlaybackService.setPlayWhenReady(isPlaying)
        }

        override fun onMediaItemTransition(mediaItem: Media3Item?, reason: Int) {
            val id = mediaItem?.mediaId ?: return
            val index = _queue.value.indexOfFirst { it.id == id }
            if (index < 0) return
            _currentIndex.value = index
            _current.value = _queue.value[index]
            _positionSec.value = 0
            _durationSec.value = _queue.value[index].durationSec
        }

        override fun onPlayerError(error: PlaybackException) {
            _error.value = Failures.humanise(error)
            _isPlaying.value = false
        }
    }

    init {
        // The seek bar's clock: the player's own position, read off it while it plays.
        viewModelScope.launch {
            while (true) {
                delay(PROGRESS_TICK_MS)
                val player = exo ?: continue
                if (!player.isPlaying) continue
                val durationMs = player.duration
                if (durationMs > 0) _durationSec.value = (durationMs / 1000).toInt()
                _positionSec.value = (player.currentPosition / 1000).toInt()
            }
        }
        // The app lock asks on open: the session names no track, so a change while music plays
        // re-names the queue at once.
        viewModelScope.launch {
            runCatching {
                settings.appLock.collect { lock ->
                    val private = lock.pinSet && lock.onOpen
                    if (private == sessionPrivate) return@collect
                    sessionPrivate = private
                    refreshQueueMetadata()
                }
            }
        }
    }

    /**
     * Plays [tracks] from [index], building the player first when there is none, or when the
     * connection has changed since it was built. The same queue again only jumps: a tap on the
     * queue list does not rebuild the player under a track already playing.
     */
    fun play(tracks: List<MediaItem>, index: Int) {
        if (tracks.isEmpty()) return
        val safeIndex = index.coerceIn(0, tracks.lastIndex)
        playJob?.cancel()
        playJob = viewModelScope.launch {
            _error.value = null
            // The same queue again only jumps, and only while the session the player streams
            // through is still the live one: after a re-login the old client answers nothing,
            // and jumping on it would sit on a dead stream.
            if (exo != null && _queue.value == tracks && clientSession?.isCurrent() == true) {
                playAt(safeIndex)
                return@launch
            }
            val connected = try {
                Td.awaitConnectedSessionOrNull(SESSION_TIMEOUT_MS)
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                null
            }
            val nextClient = connected?.client
            if (nextClient == null) {
                _error.value = Failures.OFFLINE
                return@launch
            }
            _queue.value = tracks
            _currentIndex.value = safeIndex
            _current.value = tracks[safeIndex]
            _durationSec.value = tracks[safeIndex].durationSec
            _positionSec.value = 0
            val items = mediaItems(tracks)
            val player = if (exo == null || client !== nextClient) {
                releasePlayer()
                try {
                    buildPlayer(nextClient).also { clientSession = connected }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    _error.value = Failures.humanise(e)
                    null
                }
            } else {
                exo
            } ?: return@launch
            player.setMediaItems(items)
            player.prepare()
            player.seekToDefaultPosition(safeIndex)
            player.play()
            handOver()
        }
    }

    /** Plays the queue's [index]: the queue list's tap, which never rebuilds the player. */
    fun playAt(index: Int) {
        val player = exo ?: return
        val queue = _queue.value
        if (index !in queue.indices) return
        // The player's timeline order is the shuffled one while shuffle is on, so the item is
        // found by its id rather than by the queue's index.
        val mediaIndex = (0 until player.mediaItemCount)
            .firstOrNull { player.getMediaItemAt(it).mediaId == queue[index].id } ?: return
        player.seekToDefaultPosition(mediaIndex)
        player.play()
        if (!handedOver) handOver()
    }

    /**
     * Play or pause. With no player, the stopped queue plays again from its track, the track
     * starting over; with the queue played to its end, the track starts again.
     */
    fun togglePlay() {
        val player = exo
        if (player == null) {
            val queue = _queue.value
            if (queue.isNotEmpty()) play(queue, _currentIndex.value.coerceIn(0, queue.lastIndex))
            return
        }
        if (player.isPlaying) {
            player.pause()
        } else {
            if (player.playbackState == Player.STATE_ENDED) player.seekToDefaultPosition()
            player.play()
            if (!handedOver) handOver()
        }
    }

    /** The next track, wrapping to the first when repeat is All, nowhere when it is Off. */
    fun next() {
        exo?.seekToNextMediaItem()
    }

    /**
     * The previous track, or the start of this one when more than a few seconds in: the
     * player's own rule ([ExoPlayer.setMaxSeekToPreviousPositionMs], 3 seconds by default).
     */
    fun previous() {
        exo?.seekToPreviousMediaItem()
    }

    /** Seeks the playing track to [seconds], and says so at once rather than on the next tick. */
    fun seekTo(seconds: Int) {
        val player = exo ?: return
        val clamped = seconds.coerceIn(0, _durationSec.value)
        player.seekTo(clamped * 1000L)
        _positionSec.value = clamped
    }

    /** Shuffle on or off: the player's own order, the current track staying where it is. */
    fun toggleShuffle() {
        _shuffle.value = !_shuffle.value
        exo?.shuffleModeEnabled = _shuffle.value
    }

    /** Off, All, One, and round again, in that order. */
    fun cycleRepeat() {
        _repeat.value = when (_repeat.value) {
            MusicRepeatMode.Off -> MusicRepeatMode.All
            MusicRepeatMode.All -> MusicRepeatMode.One
            MusicRepeatMode.One -> MusicRepeatMode.Off
        }
        exo?.repeatMode = _repeat.value.toExo()
    }

    /**
     * Stops playback and takes the session back from the service. The queue and the track stay,
     * so the bar can play the same track again from its start; only signing out clears them
     * ([onCleared]).
     */
    fun stop() {
        playJob?.cancel()
        releasePlayer()
        _isPlaying.value = false
        _positionSec.value = 0
        _durationSec.value = _current.value?.durationSec ?: 0
    }

    /** The last failure is answered: the screen takes it down. */
    fun clearError() {
        _error.value = null
    }

    override fun onCleared() {
        stop()
        _current.value = null
        _queue.value = emptyList()
        _currentIndex.value = 0
        _durationSec.value = 0
        super.onCleared()
    }

    /** The player and its session, on this client's stream, with the queue's own modes on it. */
    private fun buildPlayer(td: TdlClient): ExoPlayer {
        val renderers = NextRenderersFactory(appContext)
            .setExtensionRendererMode(DefaultRenderersFactory.EXTENSION_RENDERER_MODE_ON)
        val player = ExoPlayer.Builder(appContext, renderers)
            .setMediaSourceFactory(
                DefaultMediaSourceFactory(
                    DefaultDataSource.Factory(appContext, TdDataSource.Factory(td)),
                    DefaultExtractorsFactory().setConstantBitrateSeekingEnabled(true),
                ),
            )
            .setSeekBackIncrementMs(Skip.BACK_MS)
            .setSeekForwardIncrementMs(Skip.FORWARD_MS)
            .build()
            .apply {
                setAudioAttributes(musicAudioAttributes, /* handleAudioFocus = */ true)
                setHandleAudioBecomingNoisy(true)
                shuffleModeEnabled = _shuffle.value
                repeatMode = _repeat.value.toExo()
                addListener(listener)
            }
        client = td
        exo = player
        session = MediaSession.Builder(appContext, player)
            .setId(SESSION_ID)
            // Before Android 13 the notification draws its own buttons: seek back and forward
            // by the player's amounts either side of play, the tracks in the expanded view.
            // From 13 the system's controls take previous, next and a seek bar from the session.
            .setMediaButtonPreferences(BackgroundPlayback.notificationButtons(Skip.BACK_MS, Skip.FORWARD_MS))
            .build()
        return player
    }

    /**
     * Hands the session to the service, so the sound carries on with the app in the background
     * or the screen off. Called while the app is in the foreground, which is when Android lets
     * a foreground service start. When Android refuses, the sound cannot go on unseen, so the
     * player pauses and the service says so with its own notification, as the video player does.
     */
    private fun handOver() {
        val musicSession = session ?: return
        handedOver = PlaybackService.start(
            context = appContext,
            session = musicSession,
            playWhenReady = true,
            onStop = { stop() },
            onCannotContinue = {
                stop()
                PlaybackService.notifyStopped(appContext)
            },
        )
        if (!handedOver) {
            exo?.pause()
            PlaybackService.notifyStopped(appContext)
        }
    }

    /** Takes the session back from the service where it is the one held, then releases both. */
    private fun releasePlayer() {
        releasing = true
        val oldSession = session
        if (oldSession != null && handedOver) {
            runCatching { PlaybackService.stop(appContext, oldSession) }
        }
        handedOver = false
        runCatching { oldSession?.release() }
        session = null
        clientSession = null
        val oldPlayer = exo
        runCatching { oldPlayer?.removeListener(listener) }
        runCatching { oldPlayer?.release() }
        exo = null
        releasing = false
    }

    /** Rebuilds the queue's items with the lock's current metadata, keeping the track playing. */
    private fun refreshQueueMetadata() {
        val player = exo ?: return
        val tracks = _queue.value
        if (tracks.isEmpty()) return
        viewModelScope.launch {
            val items = mediaItems(tracks)
            // Same files, only the names change: the player keeps its place in the track.
            player.replaceMediaItems(0, items.size, items)
        }
    }

    /**
     * The item's name for the notification and the lock screen. With the app lock on, no track
     * is named at all: every field is set, blank where there is nothing to say, because Media3
     * fills an unset one from the file's own tags.
     */
    private fun trackMetadata(display: TrackDisplay, private: Boolean): MediaMetadata =
        if (private) {
            MediaMetadata.Builder()
                .setTitle(appContext.applicationInfo.loadLabel(appContext.packageManager))
                .setDisplayTitle("")
                .setArtist("")
                .setAlbumTitle("")
                .setSubtitle("")
                .setDescription("")
                .build()
        } else {
            MediaMetadata.Builder()
                .setTitle(display.title)
                .setDisplayTitle(display.title)
                .setArtist(display.performer)
                .setAlbumTitle("")
                .setSubtitle("")
                .setDescription("")
                .setMediaType(MediaMetadata.MEDIA_TYPE_MUSIC)
                .build()
        }

    /**
     * The queue as the player's items: a downloaded copy's own file where one is on the device,
     * the Telegram stream otherwise, each named for the notification and the lock screen.
     */
    private suspend fun mediaItems(tracks: List<MediaItem>): List<Media3Item> =
        withContext(Dispatchers.IO) {
            // The lock's word now, not the last one seen: a track started with the lock on
            // must not name itself on the lock screen.
            val private = try {
                settings.appLock.first().let { it.pinSet && it.onOpen }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                sessionPrivate
            }.also { sessionPrivate = it }
            val records = try {
                settings.downloadsNow()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                emptyList()
            }.associateBy { "${it.chatId}:${it.messageId}" }
            tracks.map { track ->
                val local = records[track.id]?.let { record ->
                    try {
                        LocalDownloads.presentVideo(record)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (e: Exception) {
                        null
                    }
                }
                val uri = local?.uri() ?: tdFileUri(track.fileId, streamType(track.mimeType, track.fileName))
                val display = trackDisplay(track)
                Media3Item.Builder()
                    .setUri(uri)
                    .setMediaId(track.id)
                    .setMediaMetadata(trackMetadata(display, private))
                    .build()
            }
        }

    private fun MusicRepeatMode.toExo(): Int = when (this) {
        MusicRepeatMode.Off -> Player.REPEAT_MODE_OFF
        MusicRepeatMode.All -> Player.REPEAT_MODE_ALL
        MusicRepeatMode.One -> Player.REPEAT_MODE_ONE
    }

    companion object {
        /** The session the service holds, one per process: the player lives in the ViewModel. */
        private const val SESSION_ID = "tmplayer-music"

        /** How long a connection is waited for before play says it is offline. */
        private const val SESSION_TIMEOUT_MS = 5_000L

        /** How often the progress line and the seek bar are read off the player. */
        private const val PROGRESS_TICK_MS = 250L
    }
}

/**
 * Music, not the default "unknown". It is what tells the system this is music, which is what
 * the volume curve, the ducking behaviour and any connected audio device's own processing all
 * key off. The video player's is a movie; this one is the same shape for a track.
 */
private val musicAudioAttributes = AudioAttributes.Builder()
    .setContentType(C.AUDIO_CONTENT_TYPE_MUSIC)
    .setUsage(C.USAGE_MEDIA)
    .build()
