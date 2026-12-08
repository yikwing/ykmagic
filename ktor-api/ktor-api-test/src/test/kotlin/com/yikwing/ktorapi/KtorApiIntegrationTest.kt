package com.yikwing.ktorapi.test

import com.yikwing.ktorapi.Body
import com.yikwing.ktorapi.DELETE
import com.yikwing.ktorapi.Field
import com.yikwing.ktorapi.FieldMap
import com.yikwing.ktorapi.FormUrlEncoded
import com.yikwing.ktorapi.GET
import com.yikwing.ktorapi.HEAD
import com.yikwing.ktorapi.Header
import com.yikwing.ktorapi.HeaderMap
import com.yikwing.ktorapi.Headers
import com.yikwing.ktorapi.KtorApi
import com.yikwing.ktorapi.PATCH
import com.yikwing.ktorapi.POST
import com.yikwing.ktorapi.PUT
import com.yikwing.ktorapi.Path
import com.yikwing.ktorapi.Query
import com.yikwing.ktorapi.QueryMap
import com.yikwing.ktorapi.Url
import com.yikwing.ktorapi.asProvider
import io.ktor.client.HttpClient
import io.ktor.client.engine.mock.MockEngine
import io.ktor.client.engine.mock.respond
import io.ktor.client.plugins.DefaultRequest
import io.ktor.client.plugins.contentnegotiation.ContentNegotiation
import io.ktor.client.request.HttpRequestData
import io.ktor.client.statement.HttpResponse
import io.ktor.http.ContentType
import io.ktor.http.HttpHeaders
import io.ktor.http.HttpMethod
import io.ktor.http.HttpStatusCode
import io.ktor.http.content.TextContent
import io.ktor.http.contentType
import io.ktor.http.headersOf
import io.ktor.serialization.kotlinx.json.json
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.Executors

@Serializable
data class Envelope<T>(
    val code: Int,
    val data: T?,
)

@Serializable
data class UserDto(
    val id: String,
    val name: String,
)

@KtorApi(baseUrl = "https://api.example.com/v1")
@Headers("X-Global: 1")
interface TestUserApi {
    @GET("users/{id}/profile?static=yes")
    @Headers("X-Endpoint: profile")
    suspend fun getProfile(
        @Path("id") userId: String,
        @Query("tag") tags: List<String> = emptyList(),
        @Query("opt") opt: String? = null,
        @QueryMap extra: Map<String, String?>? = null,
        @Header("X-Trace") trace: String? = null,
        @HeaderMap moreHeaders: Map<String, String?> = emptyMap(),
    ): Envelope<List<UserDto>>

    @POST("users")
    suspend fun createUser(
        @Body user: UserDto,
    ): UserDto

    @PUT("users/{id}")
    suspend fun updateUser(
        @Path id: String,
        @Body user: UserDto,
    ): HttpResponse

    @PATCH("users/{id}")
    @FormUrlEncoded
    suspend fun patchForm(
        @Path id: String,
        @Field("name") name: String,
        @Field("skip") skip: String? = null,
        @FieldMap extra: Map<String, String?> = emptyMap(),
    ): UserDto

    @DELETE("users/{id}")
    suspend fun deleteUser(
        @Path id: String,
    )

    @GET
    suspend fun fetchDynamic(
        @Url fullUrl: String,
    ): UserDto
}

@KtorApi
interface DefaultBaseUrlApi {
    @GET("items/list")
    suspend fun listItems(): Envelope<List<UserDto>>

    @GET("items/{id}")
    suspend fun getItem(
        @Path id: String,
    ): Envelope<UserDto>

    @HEAD("items/{id}")
    suspend fun headItem(
        @Path id: String,
    ): HttpResponse
}

interface BaseCrudApi<T> {
    @GET("records/{id}")
    suspend fun fetchById(
        @Path id: String,
    ): Envelope<T>

    @POST("records")
    suspend fun saveRecord(
        @Body payload: T,
    ): T
}

@KtorApi(baseUrl = "https://crud.example.com/v2/")
interface UserCrudApi : BaseCrudApi<UserDto> {
    @GET("pay?mode=fast#top")
    @Headers("Content-Type: text/plain")
    suspend fun pay(
        @Query("method") method: String,
        @Header("X-Client") clientProvider: String,
        @Header("Content-Type") contentTypeOverride: String? = null,
    ): UserDto
}

class KtorApiIntegrationTest {
    private val json = Json { ignoreUnknownKeys = true }

    private fun mockClient(
        defaultBaseUrl: String? = null,
        responseJson: String = """{"code":0,"data":[{"id":"1","name":"Alice"}]}""",
        capture: (HttpRequestData) -> Unit,
    ): HttpClient =
        HttpClient(
            MockEngine { request ->
                capture(request)
                respond(
                    content = responseJson,
                    status = HttpStatusCode.OK,
                    headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
                )
            },
        ) {
            install(ContentNegotiation) { json(json) }
            if (defaultBaseUrl != null) {
                install(DefaultRequest) {
                    url(defaultBaseUrl)
                    contentType(ContentType.Application.Json)
                }
            }
        }

    @Test
    fun `resolves baseUrl, encoded Path, Query, QueryMap, static and dynamic Headers`() =
        runBlocking {
            lateinit var captured: HttpRequestData
            val client = mockClient { captured = it }
            client.use {
                val api = it.createTestUserApi()
                val res =
                    api.getProfile(
                        userId = "a b/c",
                        tags = listOf("kmp", "ktor"),
                        opt = null,
                        extra = mapOf("page" to "2", "ignored" to null),
                        trace = "trace-99",
                        moreHeaders = mapOf("X-Extra" to "ok", "X-Null" to null),
                    )

                assertEquals(0, res.code)
                assertEquals("Alice", res.data?.single()?.name)
                assertEquals(HttpMethod.Get, captured.method)
                assertEquals("/v1/users/a%20b%2Fc/profile", captured.url.encodedPath)
                assertEquals("yes", captured.url.parameters["static"])
                assertEquals(listOf("kmp", "ktor"), captured.url.parameters.getAll("tag"))
                assertNull(captured.url.parameters["opt"])
                assertEquals("2", captured.url.parameters["page"])
                assertNull(captured.url.parameters["ignored"])
                assertEquals("1", captured.headers["X-Global"])
                assertEquals("profile", captured.headers["X-Endpoint"])
                assertEquals("trace-99", captured.headers["X-Trace"])
                assertEquals("ok", captured.headers["X-Extra"])
                assertNull(captured.headers["X-Null"])
            }
        }

    @Test
    fun `sends JSON body on POST and returns raw HttpResponse on PUT`() =
        runBlocking {
            val captured = mutableListOf<HttpRequestData>()
            val client =
                mockClient(
                    defaultBaseUrl = "https://default.example.com/",
                    responseJson = """{"id":"42","name":"Bob"}""",
                ) { captured += it }

            client.use {
                val api = it.createTestUserApi()
                val created = api.createUser(UserDto("42", "Bob"))
                assertEquals("Bob", created.name)
                assertEquals(HttpMethod.Post, captured[0].method)
                assertEquals("https://api.example.com/v1/users", captured[0].url.toString())
                val bodyText = (captured[0].body as TextContent).text
                assertTrue(bodyText, bodyText.contains("\"Bob\""))

                val raw = api.updateUser("42", UserDto("42", "Bob2"))
                assertEquals(HttpStatusCode.OK, raw.status)
                assertEquals(HttpMethod.Put, captured[1].method)
                assertEquals("https://api.example.com/v1/users/42", captured[1].url.toString())
            }
        }

    @Test
    fun `supports FormUrlEncoded, DELETE Unit, dynamic Url, and default baseUrl`() =
        runBlocking {
            val captured = mutableListOf<HttpRequestData>()
            val client =
                mockClient(
                    defaultBaseUrl = "https://default.example.com/api/",
                    responseJson = """{"id":"7","name":"Carol"}""",
                ) { captured += it }

            client.use {
                val api = it.createTestUserApi()
                api.patchForm(id = "7", name = "Carol", skip = null, extra = mapOf("role" to "admin", "drop" to null))
                assertEquals(HttpMethod.Patch, captured[0].method)
                assertEquals(ContentType.Application.FormUrlEncoded, captured[0].body.contentType?.withoutParameters())
                // DefaultRequest's application/json header must be cleared so it does not override FormDataContent
                assertNull(captured[0].headers[HttpHeaders.ContentType])

                api.deleteUser("7")
                assertEquals(HttpMethod.Delete, captured[1].method)
                assertEquals("https://api.example.com/v1/users/7", captured[1].url.toString())

                api.fetchDynamic("https://other.example.net/custom")
                assertEquals("https://other.example.net/custom", captured[2].url.toString())
            }

            val defaultReqs = mutableListOf<HttpRequestData>()
            mockClient(
                defaultBaseUrl = "https://default.example.com/api/",
                responseJson = """{"code":0,"data":{"id":"1","name":"Alice"}}""",
            ) { defaultReqs += it }.use {
                val defaultApi = it.createDefaultBaseUrlApi()
                val itemRes = defaultApi.getItem("a b/c")
                assertEquals(0, itemRes.code)
                assertEquals("/api/items/a%20b%2Fc", defaultReqs[0].url.encodedPath)

                val headRes = defaultApi.headItem("a b/c")
                assertEquals(HttpStatusCode.OK, headRes.status)
                assertEquals(HttpMethod.Head, defaultReqs[1].method)
                assertEquals("/api/items/a%20b%2Fc", defaultReqs[1].url.encodedPath)
            }
        }

    @Test
    fun `Lazy asProvider initializes HttpClient on given dispatcher`() =
        runBlocking {
            val executor = Executors.newSingleThreadExecutor { Thread(it, "ktor-api-lazy-test") }
            var initThread: String? = null
            val lazyClient =
                lazy {
                    initThread = Thread.currentThread().name
                    mockClient(defaultBaseUrl = "https://default.example.com/") {}
                }
            try {
                val api = lazyClient.asProvider(executor.asCoroutineDispatcher()).createDefaultBaseUrlApi()
                val res = api.listItems()
                assertEquals(0, res.code)
                assertTrue("Expected lazy init on custom thread, got $initThread", initThread?.startsWith("ktor-api-lazy-test") == true)
            } finally {
                if (lazyClient.isInitialized()) lazyClient.value.close()
                executor.shutdown()
            }
        }

    @Test
    fun `supports generic super-interface, shadowed param names, trailing slash baseUrl, fragment, and Content-Type override`() =
        runBlocking {
            val captured = mutableListOf<HttpRequestData>()
            mockClient(
                defaultBaseUrl = "https://default.example.com/",
                responseJson = """{"code":0,"data":{"id":"9","name":"Dave"}}""",
            ) { captured += it }.use { client ->
                val crud = client.createUserCrudApi()
                val fetched = crud.fetchById("9")
                assertEquals("Dave", fetched.data?.name)
                assertEquals("https://crud.example.com/v2/records/9", captured[0].url.toString())
            }

            captured.clear()
            mockClient(
                defaultBaseUrl = "https://default.example.com/",
                responseJson = """{"id":"9","name":"Dave"}""",
            ) { captured += it }.use { client ->
                val crud = client.createUserCrudApi()
                val saved = crud.saveRecord(UserDto("9", "Dave"))
                assertEquals("Dave", saved.name)
                assertEquals("https://crud.example.com/v2/records", captured[0].url.toString())

                val paid = crud.pay(method = "card", clientProvider = "mobile")
                assertEquals("Dave", paid.name)
                assertEquals("card", captured[1].url.parameters["method"])
                assertEquals("fast", captured[1].url.parameters["mode"])
                assertEquals("top", captured[1].url.fragment)
                assertEquals("mobile", captured[1].headers["X-Client"])
                assertEquals("text/plain", captured[1].headers[HttpHeaders.ContentType])
            }

            // Without DefaultRequest forcing application/json, dynamic @Header("Content-Type")
            // replaces static @Headers("Content-Type: text/plain") without duplicates.
            lateinit var overriddenReq: HttpRequestData
            mockClient(
                defaultBaseUrl = null,
                responseJson = """{"id":"9","name":"Dave"}""",
            ) { overriddenReq = it }.use { client ->
                client.createUserCrudApi().pay(
                    method = "card",
                    clientProvider = "mobile",
                    contentTypeOverride = "text/csv",
                )
                assertEquals(listOf("text/csv"), overriddenReq.headers.getAll(HttpHeaders.ContentType))
            }
        }
}
