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
import com.tmplayer.iptv.IptvGenresRow
import com.tmplayer.iptv.IptvHomeBridge
import com.tmplayer.iptv.IptvStore

/**
 * The bottom bar's genre squares, wired to the one catalog: an empty feed draws nothing, so a
 * viewer without one sees exactly the bar that was there before.
 */
@Composable
fun IptvGenresBar() {
    val context = LocalContext.current
    val catalog = remember(context) { IptvHomeBridge.catalog(IptvStore(context)) }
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
