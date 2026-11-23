package com.tmplayer.iptv

/**
 * The feed compiled into the APK, seeded into the store on first run so the app connects
 * directly with no sign-in. The app module supplies the values (its own BuildConfig); empty
 * fields leave the feature out and the viewer adds feeds the ordinary way.
 */
object BuiltInFeed {

    /** Where the app module hands its compiled-in account in, once, before the first seed. */
    @Volatile
    var provider: (() -> IptvAccount?)? = null

    /** The account, or null when the build carries none. */
    fun account(): IptvAccount? = provider?.invoke()

    /** Seeds the built-in feed into [store] only when the store holds no feeds at all. */
    suspend fun seedIfEmpty(store: IptvStore) {
        val built = account() ?: return
        if (store.accountsNow().isNotEmpty()) return
        store.put(built)
    }
}
