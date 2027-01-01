package com.tmplayer.player

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.sqrt

/**
 * The audio ear: watches the decoded sound on its way to the speakers and files one
 * loudness figure every tenth of a second into [levels], keyed by the moment in the
 * video it belongs to. The sound itself passes through byte for byte and is never kept:
 * only the RMS of each window survives, on this device only.
 *
 * First in the processor chain, before the stereo fold, the volume shaping and the
 * audio delay, so it hears the track as it was made and at the moment the picture shows.
 * A Dolby or DTS track sent to a receiver untouched (passthrough) skips every processor,
 * this one included, and the ear simply hears nothing then.
 *
 * Timing comes from the flush metadata: Media3 says where in the stream the next input
 * buffer starts, and frames are counted from there, so buffering ahead of the picture,
 * pausing and seeking all file each window at its own moment. Speed is applied by the
 * sink after this chain, so the frames counted here are media time at any speed.
 */
@UnstableApi
class SubtitleEarProcessor(private val levels: SubtitleEarLevels) : BaseAudioProcessor() {

    /** Whether to measure at all. Set from the main thread, read on the playback thread. */
    @Volatile
    var listening: Boolean = true

    /** Where the current run of input starts in the video, or NaN when Media3 did not say. */
    private var anchorSec = Double.NaN

    /** Frames received since the last flush, the clock windows are filed by. */
    private var framesSinceFlush = 0L

    /** The window being gathered: sampled squares, samples counted, frames covered. */
    private var windowSquares = 0.0
    private var windowSamples = 0
    private var windowFrames = 0

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        return when (inputAudioFormat.encoding) {
            C.ENCODING_PCM_8BIT, C.ENCODING_PCM_16BIT, C.ENCODING_PCM_24BIT,
            C.ENCODING_PCM_32BIT, C.ENCODING_PCM_FLOAT -> inputAudioFormat
            else -> AudioProcessor.AudioFormat.NOT_SET
        }
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val remaining = inputBuffer.remaining()
        if (remaining == 0) return
        val format = inputAudioFormat
        val frames = remaining / format.bytesPerFrame
        if (listening && frames > 0 && anchorSec.isFinite()) {
            measure(inputBuffer.duplicate().order(ByteOrder.nativeOrder()), format, frames)
        }
        framesSinceFlush += frames
        replaceOutputBuffer(remaining).put(inputBuffer).flip()
    }

    /** RMS over each tenth of a second, every [STRIDE]th frame sampled to keep it cheap. */
    private fun measure(buffer: ByteBuffer, format: AudioProcessor.AudioFormat, frames: Int) {
        val channels = format.channelCount.coerceAtLeast(1)
        val windowSize = (format.sampleRate / SubtitleEarLevels.WINDOWS_PER_SECOND).coerceAtLeast(1)
        var frame = 0
        while (frame < frames) {
            if (frame % STRIDE == 0) {
                val at = buffer.position() + frame * format.bytesPerFrame
                for (channel in 0 until channels) {
                    val sample = sampleAt(buffer, at + channel * sampleBytes(format.encoding), format.encoding)
                    windowSquares += sample * sample
                    windowSamples++
                }
            }
            windowFrames++
            frame++
            if (windowFrames >= windowSize) {
                val startSec = anchorSec +
                    (framesSinceFlush + frame - windowFrames).toDouble() / format.sampleRate
                val level = if (windowSamples > 0) sqrt(windowSquares / windowSamples) else 0.0
                synchronized(levels) { levels.add(startSec, level) }
                windowSquares = 0.0
                windowSamples = 0
                windowFrames = 0
            }
        }
    }

    private fun sampleBytes(encoding: Int): Int = when (encoding) {
        C.ENCODING_PCM_8BIT -> 1
        C.ENCODING_PCM_16BIT -> 2
        C.ENCODING_PCM_24BIT -> 3
        else -> 4
    }

    private fun sampleAt(buffer: ByteBuffer, at: Int, encoding: Int): Double = when (encoding) {
        C.ENCODING_PCM_FLOAT -> buffer.getFloat(at).toDouble().coerceIn(-1.0, 1.0)
        C.ENCODING_PCM_16BIT -> buffer.getShort(at) / 32768.0
        C.ENCODING_PCM_24BIT -> {
            val value = (buffer.get(at).toInt() and 0xFF) or
                ((buffer.get(at + 1).toInt() and 0xFF) shl 8) or
                (buffer.get(at + 2).toInt() shl 16)
            value / 8388608.0
        }
        C.ENCODING_PCM_32BIT -> buffer.getInt(at) / 2147483648.0
        // 8 bit PCM is unsigned, centred on 128.
        else -> ((buffer.get(at).toInt() and 0xFF) - 128) / 128.0
    }

    override fun onFlush(streamMetadata: AudioProcessor.StreamMetadata) {
        anchorSec = if (streamMetadata.positionOffsetUs == C.TIME_UNSET) {
            Double.NaN
        } else {
            streamMetadata.positionOffsetUs / 1_000_000.0
        }
        framesSinceFlush = 0L
        windowSquares = 0.0
        windowSamples = 0
        windowFrames = 0
    }

    override fun onReset() {
        anchorSec = Double.NaN
        framesSinceFlush = 0L
        windowSquares = 0.0
        windowSamples = 0
        windowFrames = 0
    }

    private companion object {
        /** Every fourth frame is plenty for a loudness figure and a quarter of the work. */
        const val STRIDE = 4
    }
}
