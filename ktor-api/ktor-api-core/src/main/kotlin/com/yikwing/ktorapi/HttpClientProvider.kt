package com.yikwing.ktorapi

import io.ktor.client.HttpClient
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext

/**
 * Supplies an [HttpClient] for generated Ktor API implementations.
 *
 * Decouples generated APIs from how the client is constructed, allowing either
 * eager [HttpClient.asProvider] or off-main-thread lazy initialization via [Lazy.asProvider].
 */
fun interface HttpClientProvider {
    suspend fun client(): HttpClient
}

/** Wraps an already-constructed [HttpClient] as an [HttpClientProvider]. */
fun HttpClient.asProvider(): HttpClientProvider = HttpClientProvider { this }

/**
 * Defers [Lazy<HttpClient>] initialization to [dispatcher] on the first request,
 * avoiding heavy engine / TLS setup on the caller's thread (e.g. Android main thread during DI).
 */
fun Lazy<HttpClient>.asProvider(dispatcher: CoroutineDispatcher): HttpClientProvider =
    HttpClientProvider {
        if (isInitialized()) value else withContext(dispatcher) { value }
    }
