package com.yikwing.ktorapi.ksp

import com.tschuchort.compiletesting.KotlinCompilation
import com.tschuchort.compiletesting.SourceFile
import com.tschuchort.compiletesting.configureKsp
import com.tschuchort.compiletesting.kspProcessorOptions
import com.tschuchort.compiletesting.sourcesGeneratedBySymbolProcessor
import org.jetbrains.kotlin.compiler.plugin.ExperimentalCompilerApi
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

@OptIn(ExperimentalCompilerApi::class)
class KtorApiProcessorTest {
    private fun compile(
        vararg sources: SourceFile,
        options: Map<String, String> = emptyMap(),
    ) = KotlinCompilation()
        .apply {
            this.sources = sources.toList()
            inheritClassPath = true
            configureKsp {
                symbolProcessorProviders += KtorApiProcessorProvider()
                processorOptions.putAll(options)
            }
            kspProcessorOptions.putAll(options)
        }.compile()

    @Test
    fun `generates implementation and factory functions for valid interface`() {
        val source =
            SourceFile.kotlin(
                "SampleApi.kt",
                """
                package com.example

                import com.yikwing.ktorapi.*
                import io.ktor.client.statement.HttpResponse

                @KtorApi(baseUrl = "https://api.example.com")
                @Headers("X-App: demo")
                interface SampleApi {
                    @GET("users/{id}")
                    suspend fun getUser(
                        @Path("id") id: String,
                        @Query("verbose") verbose: Boolean? = null,
                    ): String

                    @POST("users")
                    suspend fun createUser(@Body payload: String): HttpResponse

                    @DELETE("users/{id}")
                    suspend fun deleteUser(@Path id: String)
                }
                """.trimIndent(),
            )

        val result = compile(source)
        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)

        val generated = result.sourcesGeneratedBySymbolProcessor.map { it.name }
        assertTrue("Expected SampleApiImpl.kt in $generated", "SampleApiImpl.kt" in generated)
    }

    @Test
    fun `attaches optional DI annotation via ktorApi implAnnotation option`() {
        val annotationSource =
            SourceFile.kotlin(
                "CustomSingleton.kt",
                """
                package com.example.di

                annotation class CustomSingleton
                """.trimIndent(),
            )
        val apiSource =
            SourceFile.kotlin(
                "PingApi.kt",
                """
                package com.example

                import com.yikwing.ktorapi.GET
                import com.yikwing.ktorapi.KtorApi

                @KtorApi
                interface PingApi {
                    @GET("ping")
                    suspend fun ping(): String
                }
                """.trimIndent(),
            )

        val result =
            compile(
                annotationSource,
                apiSource,
                options = mapOf(KtorApiProcessorProvider.OPTION_IMPL_ANNOTATION to "com.example.di.CustomSingleton"),
            )
        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)

        val implText = result.sourcesGeneratedBySymbolProcessor.single { it.name == "PingApiImpl.kt" }.readText()
        assertTrue(implText, implText.contains("@CustomSingleton"))
    }

    @Test
    fun `fails when endpoint is not suspend`() {
        val source =
            SourceFile.kotlin(
                "BadApi.kt",
                """
                package com.example

                import com.yikwing.ktorapi.GET
                import com.yikwing.ktorapi.KtorApi

                @KtorApi
                interface BadApi {
                    @GET("ping")
                    fun ping(): String
                }
                """.trimIndent(),
            )

        val result = compile(source)
        assertEquals(KotlinCompilation.ExitCode.COMPILATION_ERROR, result.exitCode)
        assertTrue(result.messages, result.messages.contains("must be a suspend function"))
    }

    @Test
    fun `fails when path placeholder has no matching Path parameter`() {
        val source =
            SourceFile.kotlin(
                "BadPathApi.kt",
                """
                package com.example

                import com.yikwing.ktorapi.GET
                import com.yikwing.ktorapi.KtorApi

                @KtorApi
                interface BadPathApi {
                    @GET("users/{id}/posts/{postId}")
                    suspend fun getPost(@com.yikwing.ktorapi.Path("id") id: String): String
                }
                """.trimIndent(),
            )

        val result = compile(source)
        assertEquals(KotlinCompilation.ExitCode.COMPILATION_ERROR, result.exitCode)
        assertTrue(result.messages, result.messages.contains("{postId}"))
    }

    @Test
    fun `fails when GET endpoint declares Body`() {
        val source =
            SourceFile.kotlin(
                "BadBodyApi.kt",
                """
                package com.example

                import com.yikwing.ktorapi.Body
                import com.yikwing.ktorapi.GET
                import com.yikwing.ktorapi.KtorApi

                @KtorApi
                interface BadBodyApi {
                    @GET("users")
                    suspend fun bad(@Body payload: String): String
                }
                """.trimIndent(),
            )

        val result = compile(source)
        assertEquals(KotlinCompilation.ExitCode.COMPILATION_ERROR, result.exitCode)
        assertTrue(result.messages, result.messages.contains("@Body cannot be used with @GET"))
    }

    @Test
    fun `fails when Field is used without FormUrlEncoded`() {
        val source =
            SourceFile.kotlin(
                "BadFormApi.kt",
                """
                package com.example

                import com.yikwing.ktorapi.Field
                import com.yikwing.ktorapi.KtorApi
                import com.yikwing.ktorapi.POST

                @KtorApi
                interface BadFormApi {
                    @POST("login")
                    suspend fun login(@Field("user") user: String): String
                }
                """.trimIndent(),
            )

        val result = compile(source)
        assertEquals(KotlinCompilation.ExitCode.COMPILATION_ERROR, result.exitCode)
        assertTrue(result.messages, result.messages.contains("require @FormUrlEncoded"))
    }

    @Test
    fun `fails when baseUrl has no http or https scheme`() {
        val source =
            SourceFile.kotlin(
                "BadBaseUrlApi.kt",
                """
                package com.example

                import com.yikwing.ktorapi.GET
                import com.yikwing.ktorapi.KtorApi

                @KtorApi(baseUrl = "api.example.com")
                interface BadBaseUrlApi {
                    @GET("ping")
                    suspend fun ping(): String
                }
                """.trimIndent(),
            )

        val result = compile(source)
        assertEquals(KotlinCompilation.ExitCode.COMPILATION_ERROR, result.exitCode)
        assertTrue(result.messages, result.messages.contains("must start with http:// or https://"))
    }

    @Test
    fun `fails when interface declares abstract property or unclosed path brace`() {
        val propApi =
            SourceFile.kotlin(
                "BadPropApi.kt",
                """
                package com.example

                import com.yikwing.ktorapi.GET
                import com.yikwing.ktorapi.KtorApi

                @KtorApi
                interface BadPropApi {
                    val version: Int
                    @GET("ping")
                    suspend fun ping(): String
                }
                """.trimIndent(),
            )
        val propResult = compile(propApi)
        assertEquals(KotlinCompilation.ExitCode.COMPILATION_ERROR, propResult.exitCode)
        assertTrue(propResult.messages, propResult.messages.contains("cannot declare abstract property"))

        val braceApi =
            SourceFile.kotlin(
                "BadBraceApi.kt",
                """
                package com.example

                import com.yikwing.ktorapi.GET
                import com.yikwing.ktorapi.KtorApi

                @KtorApi
                interface BadBraceApi {
                    @GET("users/{id")
                    suspend fun bad(): String
                }
                """.trimIndent(),
            )
        val braceResult = compile(braceApi)
        assertEquals(KotlinCompilation.ExitCode.COMPILATION_ERROR, braceResult.exitCode)
        assertTrue(braceResult.messages, braceResult.messages.contains("Malformed path placeholder brace"))
    }

    @Test
    fun `supports typealias for QueryMap, Url, and HttpResponse`() {
        val source =
            SourceFile.kotlin(
                "AliasApi.kt",
                """
                package com.example

                import com.yikwing.ktorapi.GET
                import com.yikwing.ktorapi.KtorApi
                import com.yikwing.ktorapi.QueryMap
                import com.yikwing.ktorapi.Url
                import io.ktor.client.statement.HttpResponse

                typealias Params = Map<String, String?>
                typealias EndpointUrl = String
                typealias RawResp = HttpResponse

                @KtorApi
                interface AliasApi {
                    @GET
                    suspend fun fetch(
                        @Url url: EndpointUrl,
                        @QueryMap params: Params,
                    ): RawResp
                }
                """.trimIndent(),
            )

        val result = compile(source)
        assertEquals(result.messages, KotlinCompilation.ExitCode.OK, result.exitCode)
    }

    @Test
    fun `fails on vararg parameter and HEAD endpoint with deserialized return type`() {
        val varargApi =
            SourceFile.kotlin(
                "VarargApi.kt",
                """
                package com.example

                import com.yikwing.ktorapi.GET
                import com.yikwing.ktorapi.KtorApi
                import com.yikwing.ktorapi.Query

                @KtorApi
                interface VarargApi {
                    @GET("search")
                    suspend fun search(@Query("tag") vararg tags: String): String
                }
                """.trimIndent(),
            )
        val varargResult = compile(varargApi)
        assertEquals(KotlinCompilation.ExitCode.COMPILATION_ERROR, varargResult.exitCode)
        assertTrue(varargResult.messages, varargResult.messages.contains("vararg parameter"))

        val headApi =
            SourceFile.kotlin(
                "BadHeadApi.kt",
                """
                package com.example

                import com.yikwing.ktorapi.HEAD
                import com.yikwing.ktorapi.KtorApi

                @KtorApi
                interface BadHeadApi {
                    @HEAD("ping")
                    suspend fun ping(): String
                }
                """.trimIndent(),
            )
        val headResult = compile(headApi)
        assertEquals(KotlinCompilation.ExitCode.COMPILATION_ERROR, headResult.exitCode)
        assertTrue(headResult.messages, headResult.messages.contains("@HEAD endpoint"))
    }
}
