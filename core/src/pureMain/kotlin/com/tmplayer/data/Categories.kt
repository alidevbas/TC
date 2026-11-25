package com.tmplayer.data

/**
 * A group on the Categories page: the chats of one kind, under one heading. Saved Messages
 * sits with the people, as the Chats list's People chip does, because it is a private chat.
 */
enum class ChatCategory {
    Channels,
    Groups,
    People,
}

/** The kinds a [ChatCategory] holds. */
private val ChatCategory.kinds: Set<ChatKind>
    get() = when (this) {
        ChatCategory.Channels -> setOf(ChatKind.Channel)
        ChatCategory.Groups -> setOf(ChatKind.Group)
        ChatCategory.People -> setOf(ChatKind.Direct, ChatKind.Saved)
    }

/**
 * The Categories page's groups, in the order they appear: channels, then groups, then people.
 * A group with no chats is left out, so an account with only channels shows one group. The
 * chats keep the list's order inside their group.
 */
fun categorizeChats(chats: List<ChatSummary>): List<Pair<ChatCategory, List<ChatSummary>>> =
    ChatCategory.entries.map { category ->
        category to chats.filter { it.kind in category.kinds }
    }.filter { it.second.isNotEmpty() }
