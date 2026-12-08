package com.yikwing.ykquickdev.di

import com.yikwing.config.YkConfigManager
import com.yikwing.ktorapi.HttpClientProvider
import com.yikwing.ktorapi.asProvider
import com.yikwing.network.CommonHeaders
import com.yikwing.network.ssl.Https
import com.yikwing.ykquickdev.BuildConfig
import io.ktor.client.HttpClient
import io.ktor.client.engine.HttpClientEngine
import io.ktor.client.engine.cio.CIO
import io.ktor.client.plugins.DefaultRequest
import io.ktor.client.plugins.HttpRequestRetry
import io.ktor.client.plugins.HttpRequestRetryConfig
import io.ktor.client.plugins.HttpTimeout
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.plugins.logging.ANDROID
import io.ktor.client.plugins.logging.LogLevel
import io.ktor.client.plugins.logging.Logger
import io.ktor.client.plugins.logging.Logging
import io.ktor.client.request.accept
import io.ktor.http.ContentType
import io.ktor.http.HttpMethod
import io.ktor.http.contentType
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.serialization.json.Json
import org.koin.core.annotation.Module
import org.koin.core.annotation.Singleton

/**
 * 应用网络模块
 *
 * 提供 Json 序列化配置与共享 CIO [HttpClientEngine]：
 * - [provideHttpClient]: API 专用客户端，安装 DefaultRequest、CommonHeaders、HttpRequestRetry（见 [retryGetOnly]）、Logging
 * - [createImageHttpClient]: Coil 图片加载复用同一 CIO 引擎（共享连接池与 TLS 上下文），不附加 JSON 请求头与 ALL 级二进制响应日志
 */
@Module
object AppNetworkModule {
    private const val TIMEOUT_MS = 30_000L
    private const val CONNECT_TIMEOUT_MS = 15_000L
    private const val READ_WRITE_TIMEOUT_MS = 15_000L

    /**
     * JSON 序列化配置
     *
     * - `isLenient`: 允许非标准 JSON
     * - `ignoreUnknownKeys`: 忽略未知字段
     * - `coerceInputValues`: 强制转换不匹配值
     * - `explicitNulls`: 序列化时省略 null
     */
    @Singleton
    fun provideJson(): Json =
        Json {
            isLenient = true
            ignoreUnknownKeys = true
            coerceInputValues = true
            explicitNulls = false
        }

    @Singleton
    @BaseUrl
    fun provideBaseUrl(): String = YkConfigManager.config.baseUrl

    @Singleton
    @DebugFlag
    fun provideDebug(): Boolean = BuildConfig.DEBUG

    @Singleton
    fun provideHttpClientEngine(
        @DebugFlag debug: Boolean,
    ): HttpClientEngine =
        CIO.create {
            if (debug) {
                https {
                    trustManager = Https.UnSafeTrustManager
                }
            }
        }

    @Singleton
    fun provideHttpClient(
        engine: HttpClientEngine,
        json: Json,
        @BaseUrl baseUrl: String,
        @DebugFlag debug: Boolean,
    ): HttpClient =
        HttpClient(engine) {
            install(HttpTimeout) {
                requestTimeoutMillis = TIMEOUT_MS
                connectTimeoutMillis = CONNECT_TIMEOUT_MS
                socketTimeoutMillis = READ_WRITE_TIMEOUT_MS
            }

            install(ContentNegotiation) { json(json) }

            install(DefaultRequest) {
                url(baseUrl)
                contentType(ContentType.Application.Json)
                accept(ContentType.Application.Json)
            }

            install(CommonHeaders) {
                headers = {
                    mapOf(
                        "version" to BuildConfig.VERSION_NAME,
                        "User-Agent" to "${BuildConfig.APPLICATION_ID}_${BuildConfig.VERSION_NAME}",
                    )
                }
            }

            install(HttpRequestRetry) { retryGetOnly() }

            install(Logging) {
                logger = Logger.ANDROID
                level = if (debug) LogLevel.ALL else LogLevel.NONE
            }
        }

    /**
     * 供 KSP 生成的 `@KtorApi` 实现使用：将首次 `Lazy<HttpClient>`（含 CIO/TLS）初始化
     * 延迟到首个请求且确保执行在 [ioDispatcher] 上，避免 DI 解析阶段在主线程初始化。
     */
    @Singleton
    fun provideHttpClientProvider(
        httpClient: Lazy<HttpClient>,
        @IoDispatcher ioDispatcher: CoroutineDispatcher,
    ): HttpClientProvider = httpClient.asProvider(ioDispatcher)

    /** 供 Coil 复用共享 CIO 引擎，避免额外创建引擎实例，同时跳过 API 专用的 JSON 头与全量日志 */
    fun createImageHttpClient(engine: HttpClientEngine): HttpClient =
        HttpClient(engine) {
            install(HttpTimeout) {
                requestTimeoutMillis = TIMEOUT_MS
                connectTimeoutMillis = CONNECT_TIMEOUT_MS
                socketTimeoutMillis = READ_WRITE_TIMEOUT_MS
            }
        }
}

/**
 * Retries only GET requests (3 times, exponential backoff) on 5xx, network errors and timeouts.
 *
 * Ktor's built-in conditions ignore the HTTP method, so non-idempotent requests (POST etc.)
 * would be resent and could duplicate side effects such as a submission. The built-in predicates
 * are wrapped instead of re-implemented because Ktor's timeout detection (which unwraps
 * CancellationException) is private. A single request can still override this with
 * `retry { }`, but that replaces the whole config rather than merging with it.
 */
internal fun HttpRequestRetryConfig.retryGetOnly() {
    retryOnServerErrors(maxRetries = 3)
    retryOnException(maxRetries = 3, retryOnTimeout = true)
    exponentialDelay()

    val retryOnServerError = checkNotNull(retryIf)
    val retryOnError = checkNotNull(retryOnExceptionIf)
    retryIf { request, response ->
        request.method == HttpMethod.Get && retryOnServerError(request, response)
    }
    retryOnExceptionIf { request, cause ->
        request.method == HttpMethod.Get && retryOnError(request, cause)
    }
}
