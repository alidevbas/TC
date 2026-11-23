package com.tmplayer.iptv

import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.distinctUntilChanged
import com.tmplayer.json.JSONArray
import com.tmplayer.json.JSONObject

/**
 * The feeds the viewer added, one line each. Accounts never leave this device: only the id,
 * kind, label and address are stored, with the secrets beside them in the same file. One file
 * of its own, so removing every feed cannot touch a preference of the app's.
 */
class IptvStore(private val store: DataStore<Preferences>) {

    private fun <T> read(transform: (Preferences) -> T): Flow<T> = store.data
        .map(transform)
        .distinctUntilChanged()
        .flowOn(Dispatchers.Default)

    /** Every feed, newest first. */
    val accounts: Flow<List<IptvAccount>> = read { prefs -> decode(prefs[ACCOUNTS]).asReversed() }

    suspend fun accountsNow(): List<IptvAccount> = decode(store.data.first()[ACCOUNTS])

    /** Adds or replaces (by id) one feed. */
    suspend fun put(account: IptvAccount) {
        store.edit { prefs ->
            val rest = decode(prefs[ACCOUNTS]).filterNot { it.id == account.id }
            prefs[ACCOUNTS] = encode(rest + account)
        }
    }

    suspend fun remove(id: String) {
        store.edit { prefs ->
            prefs[ACCOUNTS] = encode(decode(prefs[ACCOUNTS]).filterNot { it.id == id })
        }
    }

    /** The last genre tile picked, so the feed's row opens where the viewer left it. */
    val lastGenre: Flow<String> = read { it[LAST_GENRE] ?: "" }

    suspend fun setLastGenre(genreKey: String) {
        store.edit { it[LAST_GENRE] = genreKey }
    }

    companion object {
        private val ACCOUNTS = stringPreferencesKey("iptv_accounts")
        private val LAST_GENRE = stringPreferencesKey("iptv_last_genre")

        const val FILE_NAME = "iptv.preferences_pb"

        fun encode(accounts: List<IptvAccount>): String = JSONArray().apply {
            accounts.forEach { a ->
                put(JSONObject().put("id", a.id).put("kind", a.kind.name).put("label", a.label)
                    .put("base", a.baseUrl).put("user", a.username).put("pass", a.password)
                    .put("token", a.token))
            }
        }.toString()

        fun decode(raw: String?): List<IptvAccount> {
            if (raw.isNullOrBlank()) return emptyList()
            val list = runCatching { JSONArray(raw) }.getOrNull() ?: return emptyList()
            return (0 until list.length()).mapNotNull { i ->
                val o = list.optJSONObject(i) ?: return@mapNotNull null
                val id = o.optString("id").takeIf { it.isNotBlank() } ?: return@mapNotNull null
                IptvAccount(
                    id = id,
                    kind = runCatching { IptvAccount.Kind.valueOf(o.optString("kind")) }
                        .getOrDefault(IptvAccount.Kind.Xtream),
                    label = o.optString("label").ifBlank { id },
                    baseUrl = o.optString("base").trimEnd('/'),
                    username = o.optString("user"),
                    password = o.optString("pass"),
                    token = o.optString("token"),
                )
            }
        }
    }
}
