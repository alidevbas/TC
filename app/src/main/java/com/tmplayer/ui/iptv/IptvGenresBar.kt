package com.tmplayer.ui.iptv

import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import com.tmplayer.BuildConfig
import com.tmplayer.iptv.BuiltInFeed
import com.tmplayer.iptv.IptvAccount
import com.tmplayer.iptv.IptvGenresRow
import com.tmplayer.iptv.IptvHomeBridge
import com.tmplayer.iptv.IptvStore

/**
 * The bottom bar's genre squares, wired to the one catalog: an empty feed draws nothing, so a
 * viewer without one sees exactly the bar that was there before. The account compiled into
 * this build (BuildConfig's IPTV fields) is seeded on first run, so the app connects directly.
 * A direct build carries its feed inside: the squares bar is left out and Home carries the
 * titles by itself.
 */
@Composable
fun IptvGenresBar() {
    val context = LocalContext.current
    val direct = remember { BuiltInFeed.account() != null }
    val catalog = remember(context) {
        BuiltInFeed.provider = {
            val faselBase = BuildConfig.FASEL_BASE.trim()
            val faselToken = BuildConfig.FASEL_TOKEN.trim()
            if (faselBase.isNotBlank() && faselToken.isNotBlank()) {
                IptvAccount(
                    id = "builtin",
                    kind = IptvAccount.Kind.Relay,
                    label = "Feed",
                    baseUrl = faselBase.trimEnd('/'),
                    token = faselToken,
                )
            } else {
                val base = BuildConfig.IPTV_BASE.trim()
                val user = BuildConfig.IPTV_USER.trim()
                val pass = BuildConfig.IPTV_PASS.trim()
                if (base.isBlank() || user.isBlank() || pass.isBlank()) null
                else IptvAccount(
                    id = "builtin",
                    kind = IptvAccount.Kind.Xtream,
                    label = "Feed",
                    baseUrl = base.trimEnd('/'),
                    username = user,
                    password = pass,
                )
            }
        }
        val store = IptvStore(context)
        IptvHomeBridge.catalog(store)
    }
    if (direct) return
    val genres by IptvHomeBridge.genres.collectAsState()
    val picked by IptvHomeBridge.picked.collectAsState()
    IptvGenresRow(
        genres = genres,
        picked = picked,
        keyOf = IptvHomeBridge::keyOf,
        onPick = { genre -> IptvHomeBridge.pick(IptvHomeBridge.keyOf(genre)) },
        modifier = Modifier.fillMaxWidth().padding(bottom = 8.dp),
    )
}
