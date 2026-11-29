package com.yikwing.ykquickdev.api.apiserver

import com.yikwing.network.BaseHttpResult
import com.yikwing.ykquickdev.api.entity.ChapterBean
import com.yikwing.ykquickdev.di.IoDispatcher
import io.ktor.client.HttpClient
import io.ktor.client.call.body
import io.ktor.client.request.get
import io.ktor.client.request.url
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.withContext
import org.koin.core.annotation.Singleton

@Singleton
class WanAndroidApi(
    // Lazy defers CIO engine + TLS setup from DI resolution (main thread, on screen open) to the first request.
    private val httpClient: Lazy<HttpClient>,
    @param:IoDispatcher private val ioDispatcher: CoroutineDispatcher,
) {
    // Ensure first-time Lazy<HttpClient> initialization runs off the main thread even when called directly.
    private suspend fun client(): HttpClient =
        if (httpClient.isInitialized()) httpClient.value else withContext(ioDispatcher) { httpClient.value }

    suspend fun getChapters(): BaseHttpResult<List<ChapterBean>> =
        client()
            .get {
                url("wxarticle/chapters/json")
            }.body()
}
