package com.tmplayer.data

import com.tmplayer.json.JSONArray
import com.tmplayer.json.JSONObject

/**
 * One viewer on a signed in Telegram account: a name, a colour, and the chats they may see.
 *
 * The account itself is shared: one sign in, one Telegram account, and the downloads and the
 * files stay the account's. What a profile owns is the view of it: which chats show up anywhere
 * (Home, search, Continue watching, Watched, Watch later, lists), so a profile that allows only
 * some chats never sees another profile's rows. The resume position of a video itself is still
 * the account's: two profiles that allow the same chat share where that video was left. A
 * profile per video position would mean namespacing every resume key and watched mark, which is
 * a second change, built and checked on a device, not this one.
 *
 * Immutable: each change returns a new list. [ViewerProfiles.decode] trusts nothing in the text
 * it is given.
 */
data class ViewerProfile(
    /** Stable across renames, so the active profile survives a name change. */
    val id: String,
    /** What the picker and the account page show. Never blank. */
    val name: String,
    /** Index into [ViewerProfiles.PALETTE]. */
    val colorIndex: Int,
    /** The chats this profile may see, or null for every chat. */
    val allowedChatIds: Set<Long>? = null,
)

/** The profiles on one account, as one stored text, and the gate they make. */
object ViewerProfiles {

    const val VERSION = 1

    /** Eight profiles: enough for a household, small enough that the stored text stays short. */
    const val MAX_PROFILES = 8

    /** A name longer than this is cut short on read, never rejected on write. */
    const val MAX_NAME = 24

    /**
     * The colours a profile may take, as ARGB: blue, green, orange, purple, red, teal. A stored
     * index never names a colour that moved, because the palette is fixed in this order.
     */
    val PALETTE: List<Long> = listOf(
        0xFF4A90D9L,
        0xFF43A047L,
        0xFFFB8C00L,
        0xFF8E24AAL,
        0xFFE53935L,
        0xFF00897BL,
    )

    /** The colour for [index], with an out of range index brought back inside. */
    fun colorFor(index: Int): Long = PALETTE[index.coerceIn(PALETTE.indices)]

    /**
     * The id for a profile made now: "p" plus the time in base 36, with a suffix while an
     * existing id already says so, so two profiles made in the same millisecond stay apart.
     */
    fun newId(existing: Set<String>, nowMillis: Long): String {
        val base = "p" + nowMillis.toString(36)
        if (base !in existing) return base
        var n = 2
        while ("$base-$n" in existing) n++
        return "$base-$n"
    }

    /** The profile in use, or null while [activeId] names none of [profiles]. */
    fun active(profiles: List<ViewerProfile>, activeId: String?): ViewerProfile? =
        if (activeId.isNullOrBlank()) null else profiles.firstOrNull { it.id == activeId }

    /**
     * What the viewer may see under a profile and the kids lock together.
     *
     * Null on either side means that side narrows nothing, so no profile and no lock is every
     * chat, and one restriction alone is the answer. Both together is the overlap: a chat the
     * profile allows but the lock does not stays hidden, and the other way round.
     */
    fun effectiveAllowed(profile: Set<Long>?, kids: Set<Long>?): Set<Long>? = when {
        profile == null -> kids
        kids == null -> profile
        else -> profile intersect kids
    }

    fun encode(profiles: List<ViewerProfile>): String {
        val json = JSONObject()
        json.put("v", VERSION)
        json.put("profiles", JSONArray(profiles.map { it.toJson() }))
        return json.toString()
    }

    /** The profiles [text] holds; empty for null, blank, cut off, the wrong type or huge text. Bad entries are skipped, the rest kept. */
    fun decode(text: String?): List<ViewerProfile> {
        if (text.isNullOrBlank() || text.length > MAX_TEXT) return emptyList()
        val json = try {
            JSONObject(text)
        } catch (e: Exception) {
            return emptyList()
        }
        val array = json.opt("profiles") as? JSONArray ?: return emptyList()
        val profiles = ArrayList<ViewerProfile>()
        for (index in 0 until array.length()) {
            val entry = array.opt(index) as? JSONObject ?: continue
            val profile = parse(entry) ?: continue
            if (profiles.none { it.id == profile.id }) profiles.add(profile)
            if (profiles.size >= MAX_PROFILES) break
        }
        return profiles
    }

    private fun ViewerProfile.toJson(): JSONObject {
        val json = JSONObject()
        json.put("id", id)
        json.put("name", name)
        json.put("color", colorIndex)
        if (allowedChatIds != null) json.put("chats", JSONArray(allowedChatIds.toList()))
        return json
    }

    private fun parse(entry: JSONObject): ViewerProfile? {
        val id = (entry.opt("id") as? String)?.trim()?.take(MAX_ID)?.takeIf { it.isNotEmpty() } ?: return null
        val name = (entry.opt("name") as? String)?.trim()?.take(MAX_NAME)?.takeIf { it.isNotEmpty() } ?: return null
        val color = (entry.opt("color") as? Number)?.toInt() ?: 0
        val chats = when (val raw = entry.opt("chats")) {
            null -> null
            is JSONArray -> raw.let { array ->
                buildSet<Long> {
                    for (index in 0 until array.length()) {
                        (array.opt(index) as? Number)?.toLong()?.let { add(it) }
                    }
                }
            }
            else -> return null
        }
        return ViewerProfile(id = id, name = name, colorIndex = color.coerceIn(PALETTE.indices), allowedChatIds = chats)
    }

    /** A stored list bigger than this is not ours: it reads as empty. */
    private const val MAX_TEXT = 128 * 1024

    /** An id longer than this is cut short on read. */
    private const val MAX_ID = 64
}
