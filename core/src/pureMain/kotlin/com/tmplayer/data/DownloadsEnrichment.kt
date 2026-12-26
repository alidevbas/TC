package com.tmplayer.data

import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withTimeoutOrNull

/**
 * First paint for Downloads: local records are published before any measuring or remote
 * resolving, and enrichment is background work that can never gate opening the screen.
 * One record that never answers drops to its local row alone after [timeoutMs].
 */
object DownloadsEnrichment {
    const val TIMEOUT_MS = 6_000L

    suspend fun <T> enrich(
        local: List<T>,
        timeoutMs: Long = TIMEOUT_MS,
        publishLocal: (List<T>) -> Unit,
        measure: suspend (T) -> T?,
    ): List<T> {
        publishLocal(local)
        return coroutineScope {
            local.map { item ->
                async {
                    withTimeoutOrNull(timeoutMs) {
                        try {
                            measure(item)
                        } catch (cancelled: kotlinx.coroutines.CancellationException) {
                            throw cancelled
                        } catch (_: Exception) {
                            null
                        }
                    } ?: item
                }
            }.awaitAll()
        }
    }
}
