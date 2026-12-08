package com.yikwing.ykquickdev.api.apiserver

import com.yikwing.ktorapi.asProvider
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpStatusCode
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.Json
import org.hamcrest.CoreMatchers.`is`
import org.hamcrest.CoreMatchers.startsWith
import org.hamcrest.MatcherAssert.assertThat
import org.junit.Test
import java.util.concurrent.Executors

/**
 * 验证 API 类首次初始化 Lazy<HttpClient> 时运行在注入的 ioDispatcher 上，
 * 避免直接调用 API（未经过 requestResult/requestRawResult）时在主线程初始化 CIO/TLS。
 */
class ApiLazyInitTest {
    private val json = Json { ignoreUnknownKeys = true }

    @Test
    fun `WanAndroidApi should initialize Lazy HttpClient on ioDispatcher`() =
        runBlocking {
            val executor = Executors.newSingleThreadExecutor { Thread(it, "io-lazy-init") }
            var initThread: String? = null
            val lazyClient =
                lazy {
                    initThread = Thread.currentThread().name
                    mockJsonClient("""{"data":[],"errorCode":0,"errorMsg":""}""")
                }
            try {
                val api = lazyClient.asProvider(executor.asCoroutineDispatcher()).createWanAndroidApi()
                val response = api.getChapters()

                assertThat(initThread, startsWith("io-lazy-init"))
                assertThat(response.errorCode, `is`(0))
            } finally {
                if (lazyClient.isInitialized()) lazyClient.value.close()
                executor.shutdown()
            }
        }

    @Test
    fun `HttpBinApi should initialize Lazy HttpClient on ioDispatcher`() =
        runBlocking {
            val executor = Executors.newSingleThreadExecutor { Thread(it, "io-lazy-init") }
            var initThread: String? = null
            val lazyClient =
                lazy {
                    initThread = Thread.currentThread().name
                    mockJsonClient(
                        """{"headers":{"Host":"httpbin.org","User-Agent":"ktor","X-Amzn-Trace-Id":"t-1"}}""",
                    )
                }
            try {
                val api = lazyClient.asProvider(executor.asCoroutineDispatcher()).createHttpBinApi()
                val response = api.getHeaders()

                assertThat(initThread, startsWith("io-lazy-init"))
                assertThat(response.headers.userAgent, `is`("ktor"))
            } finally {
                if (lazyClient.isInitialized()) lazyClient.value.close()
                executor.shutdown()
            }
        }

    private fun mockJsonClient(body: String): HttpClient =
        HttpClient(
            MockEngine {
                respond(
                    content = body,
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
            },
        ) {
            install(ContentNegotiation) { json(json) }
        }
}
