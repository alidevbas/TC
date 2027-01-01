package com.tmplayer.player

import android.content.Context
import java.io.File
import java.util.Properties

/**
 * Automatic subtitle sync on this device: the on and off switch (on until the viewer turns it
 * off) and the corrections remembered between viewings ([SubtitleSyncMemory]). One small file
 * in the app's own storage, shared by every profile because a correction belongs to the video
 * and subtitle files, not to who is watching. Nothing here leaves the device.
 */
class SubtitleSyncStore(context: Context) {

    private val file = File(context.filesDir, "subtitle-sync.properties")

    /** Whether an outside subtitle is lined up against the video by itself. On by default. */
    var autoSync: Boolean
        get() = load().getProperty(KEY_AUTO)?.toBooleanStrictOrNull() ?: true
        set(value) = save { it.setProperty(KEY_AUTO, value.toString()) }

    /** Every remembered correction. */
    fun memory(): SubtitleSyncMemory = SubtitleSyncMemory.decode(load().getProperty(KEY_MEMORY))

    /** Keeps [correction] for [key] against [fingerprint], bounded by [SubtitleSyncMemory]. */
    fun remember(key: String, fingerprint: String, correction: SubtitleSync.Correction) {
        val updated = memory().with(key, fingerprint, correction)
        save { it.setProperty(KEY_MEMORY, updated.encode()) }
    }

    private fun load(): Properties {
        val properties = Properties()
        runCatching { if (file.isFile) file.inputStream().use { properties.load(it) } }
        return properties
    }

    private fun save(change: (Properties) -> Unit) {
        runCatching {
            val properties = load()
            change(properties)
            file.outputStream().use { properties.store(it, null) }
        }
    }

    private companion object {
        const val KEY_AUTO = "auto_sync"
        const val KEY_MEMORY = "memory"
    }
}
