# ktor-api

轻量、通用、KMP 友好的 **KSP2 声明式 Ktor Client 代码生成器**。

- **Retrofit 风格声明式接口**：用 `@GET`、`@POST`、`@Path`、`@Query`、`@Body` 等注解描述接口，编译期生成干净可读的 Ktor 实现代码。
- **零 Android / DI 强耦合**：`ktor-api-core` 仅依赖 `ktor-client-core` 与 `kotlinx-coroutines-core`，无 `java.*` / `android.*` 依赖，R8 混淆零额外规则。
- **支持离主线程懒加载**：内置 `HttpClientProvider` 与 `Lazy<HttpClient>.asProvider(dispatcher)`，可将引擎与 TLS 初始化延后到首个请求且切出主线程。
- **编译期严格校验**：在 KSP2 阶段校验 `interface`、`suspend`、抽象属性、`baseUrl` 协议、`{placeholder}` 与 `@Path` 匹配、`@GET/@HEAD` 禁止 `@Body`、`@FormUrlEncoded` 规则、未闭合花括号等。
- **增量编译与缓存友好**：1 接口对应 1 文件，精确声明 `Dependencies(aggregating = false, *originatingFiles)`（包含跨文件父接口），完整兼容 Gradle Configuration Cache。

---

## 一、模块与坐标

| 模块 | Maven 坐标 | 说明 |
| :--- | :--- | :--- |
| `ktor-api-core` | `com.yikwing.ktorapi:ktor-api-core:0.1.0` | 注解、`HttpClientProvider` 与跨平台运行时辅助函数 |
| `ktor-api-ksp` | `com.yikwing.ktorapi:ktor-api-ksp:0.1.0` | KSP2 注解处理器（仅编译期运行，不打入产物体积） |
| `ktor-api-test` | 不发布 | 真实 KSP2 + Ktor `MockEngine` 端到端集成测试 |

---

## 二、其他项目如何接入

### 1. 引入依赖来源（三选一）

#### 方式 A：Composite Build（推荐联调 / Git Submodule / 同仓复用）

将 `ktor-api/` 目录放入目标仓库（或作为 Git Submodule），在目标项目根目录 `settings.gradle.kts` 中引入：

```kotlin
// settings.gradle.kts
includeBuild("ktor-api") // 若位于其他路径，写相对路径如 "../ktor-api"
```

Gradle 会自动将 `com.yikwing.ktorapi:ktor-api-core` 与 `com.yikwing.ktorapi:ktor-api-ksp` 替换为本地源码构建，后续发布到 Maven 后只需删除 `includeBuild(...)`，业务模块依赖写法无需改动。

#### 方式 B：发布到本地 Maven（`mavenLocal()`）跨项目试用

在 `ktor-api` 所在目录执行：

```bash
./gradlew -p ktor-api publishToMavenLocal
```

在目标项目 `settings.gradle.kts` 中加入 `mavenLocal()`：

```kotlin
dependencyResolutionManagement {
    repositories {
        mavenLocal()
        google()
        mavenCentral()
    }
}
```

#### 方式 C：发布到私服 / Maven Central / JitPack

在 `ktor-api-core/build.gradle.kts` 与 `ktor-api-ksp/build.gradle.kts` 的 `publishing { repositories { ... } }` 中补充仓库地址并执行 `publish`，目标项目按标准 Maven 坐标引入即可。

---

### 2. 在目标项目中配置依赖

先在目标项目的 `gradle/libs.versions.toml` 声明坐标（版本号按实际调整）：

```toml
[versions]
ksp = "2.3.15"
ktor-api = "0.1.0"

[libraries]
ktor-api-core = { group = "com.yikwing.ktorapi", name = "ktor-api-core", version.ref = "ktor-api" }
ktor-api-ksp = { group = "com.yikwing.ktorapi", name = "ktor-api-ksp", version.ref = "ktor-api" }

[plugins]
ksp = { id = "com.google.devtools.ksp", version.ref = "ksp" }
```

#### 场景 1：Android / 纯 JVM 项目

```kotlin
plugins {
    alias(libs.plugins.ksp)
}

dependencies {
    implementation(libs.ktor.api.core)
    ksp(libs.ktor.api.ksp)
}
```

#### 场景 2：KMP（Kotlin Multiplatform）项目

> 说明：当前 `ktor-api-core` 源码已完全纯 Kotlin（0 `java.*`/`android.*` 依赖）；若目标是发布给 iOS/Native/Wasm 直接消费，可将 `ktor-api-core/build.gradle.kts` 从 `kotlin("jvm")` 切换为 `kotlin("multiplatform")`（源码放 `commonMain`，无需修改任何代码）。

在 KMP 消费模块中推荐仅对 `commonMain` 执行一次 KSP 生成：

```kotlin
plugins {
    alias(libs.plugins.ksp)
}

kotlin {
    sourceSets {
        commonMain {
            kotlin.srcDir("build/generated/ksp/metadata/commonMain/kotlin")
            dependencies {
                implementation(libs.ktor.api.core)
            }
        }
    }
}

dependencies {
    add("kspCommonMainMetadata", libs.ktor.api.ksp)
}

// 确保各平台编译任务在 commonMain KSP 生成之后执行
tasks.withType<org.jetbrains.kotlin.gradle.tasks.KotlinCompilationTask<*>>().configureEach {
    if (name != "kspCommonMainKotlinMetadata") {
        dependsOn("kspCommonMainKotlinMetadata")
    }
}
```

---

## 三、编写接口与调用

### 1. 声明式接口示例

```kotlin
package com.example.api

import com.yikwing.ktorapi.*
import io.ktor.client.statement.HttpResponse

// 1) 使用 Ktor DefaultRequest 中配置的默认 baseUrl
@KtorApi
interface WanAndroidApi {
    @GET("wxarticle/chapters/json")
    suspend fun getChapters(): BaseHttpResult<List<ChapterBean>>
}

// 2) 独立 baseUrl + 静态 Header + Path/Query/Body/Form/动态 Url
@KtorApi(baseUrl = "https://api.example.com/v1")
@Headers("X-App: demo")
interface UserApi {
    @GET("users/{id}/profile")
    @Headers("X-Endpoint: profile")
    suspend fun getProfile(
        @Path("id") userId: String,
        @Query("tag") tags: List<String> = emptyList(),
        @Query("opt") opt: String? = null,
        @QueryMap extra: Map<String, String?>? = null,
        @Header("X-Trace") trace: String? = null,
        @HeaderMap moreHeaders: Map<String, String?> = emptyMap(),
    ): UserProfile

    @POST("users")
    suspend fun createUser(@Body payload: CreateUserReq): UserProfile

    @PATCH("users/{id}")
    @FormUrlEncoded
    suspend fun updateName(
        @Path id: String, // 省略 value 时默认取参数名 "id"
        @Field("name") name: String,
        @FieldMap extra: Map<String, String?> = emptyMap(),
    ): UserProfile

    @DELETE("users/{id}")
    suspend fun deleteUser(@Path id: String) // Unit 返回值仅执行请求，不反序列化响应体

    @GET
    suspend fun downloadRaw(@Url fullUrl: String): HttpResponse // 直接拿到原始 HttpResponse
}
```

### 2. 支持继承泛型父接口

```kotlin
interface BaseCrudApi<T> {
    @GET("records/{id}")
    suspend fun fetchById(@Path id: String): Envelope<T>

    @POST("records")
    suspend fun save(@Body payload: T): T
}

@KtorApi(baseUrl = "https://crud.example.com/v2/")
interface UserCrudApi : BaseCrudApi<UserDto>
```

---

## 四、DI 框架集成指南

默认情况下，KSP 会为每个 `@KtorApi` 接口生成同包下的实现类与两个工厂扩展函数（**零 DI 依赖**）：

```kotlin
internal class UserApiImpl(private val clientProvider: HttpClientProvider) : UserApi { ... }

public fun HttpClient.createUserApi(): UserApi = UserApiImpl(asProvider())
public fun HttpClientProvider.createUserApi(): UserApi = UserApiImpl(this)
```

### 1. 无 DI / 手动构造

```kotlin
// 直接使用已有 HttpClient
val api: UserApi = httpClient.createUserApi()

// 或使用离主线程懒加载（推荐在 Android 上避免主线程初始化引擎与 TLS）
val lazyApi: UserApi = lazyHttpClient.asProvider(Dispatchers.IO).createUserApi()
```

### 2. Koin Compiler Plugin（零手动注册）

在模块的 `build.gradle.kts`（或 Convention Plugin）中配置 KSP 参数，让生成的 `*Impl` 自动带上 `@Singleton`：

```kotlin
ksp {
    arg("ktorApi.implAnnotation", "org.koin.core.annotation.Singleton")
}
```

在 Koin 网络模块中提供 `HttpClientProvider`（其余所有 `@KtorApi` 只要在 `@ComponentScan` 包路径下即可自动发现并绑定到接口）：

```kotlin
@Singleton
fun provideHttpClientProvider(
    httpClient: Lazy<HttpClient>,
    @IoDispatcher ioDispatcher: CoroutineDispatcher,
): HttpClientProvider = httpClient.asProvider(ioDispatcher)
```

### 3. Koin DSL / Hilt / Dagger / Metro

**不需要配置任何 KSP 参数**，直接在 DI 模块里调用生成的工厂函数即可：

```kotlin
// Koin DSL
single<UserApi> { get<HttpClientProvider>().createUserApi() }

// Hilt / Dagger
@Provides
@Singleton
fun provideUserApi(client: HttpClient): UserApi = client.createUserApi()
```

---

## 五、KSP 可选参数

| 参数名 | 默认值 | 说明 |
| :--- | :--- | :--- |
| `ktorApi.implAnnotation` | 空（不加注解） | 为生成的 `*Impl` 类附加注解全限定名，支持逗号分隔多个，如 `org.koin.core.annotation.Singleton` |
| `ktorApi.implVisibility` | `internal` | 生成实现类可见性，仅支持 `internal` 或 `public`（当接口自身为 `internal` 时，实现类仍保持 `internal`） |

---

## 六、注解与行为速查

| 注解 | 作用域 | 行为说明 |
| :--- | :--- | :--- |
| `@KtorApi(baseUrl = "")` | `interface` | 标记生成目标；`baseUrl` 非空时须以 `http://` 或 `https://` 开头 |
| `@GET` / `@POST` / `@PUT` / `@DELETE` / `@PATCH` / `@HEAD` | `suspend fun` | 指定 HTTP 方法与相对/完整路径（支持内联 `?query` 与 `#fragment`） |
| `@Headers("K: V", ...)` | `interface` / `fun` | 添加静态请求头（类级先于方法级；`Content-Type` 为覆盖语义） |
| `@FormUrlEncoded` | `fun` | 以 `application/x-www-form-urlencoded` 发送 `@Field`/`@FieldMap`，自动清除 `DefaultRequest` 继承的 `Content-Type` |
| `@Path(value = "", encoded = false)` | 参数 | 替换路径中的 `{name}`；参数不可为可空类型；默认使用 `encodeURLPathPart()` 编码 |
| `@Query(value = "")` | 参数 | `null` 自动跳过，`Iterable<*>` 自动展开追加多个同名参数 |
| `@QueryMap` | 参数 | 类型须为 `Map<String, *>`（支持可空与 `typealias`），自动跳过 `null` 值 |
| `@Header(value)` / `@HeaderMap` | 参数 | 动态请求头，`null` 自动跳过；`Content-Type` 为覆盖语义 |
| `@Body` | 参数 | 调用 `setBody(...)`；可空参数为 `null` 时跳过；禁止用于 `@GET`/`@HEAD` 或与 `@FormUrlEncoded` 混用 |
| `@Field(value = "")` / `@FieldMap` | 参数 | 需配合 `@FormUrlEncoded` 使用，`null` 自动跳过，`Iterable<*>` 自动展开 |
| `@Url` | 参数 | 非空 `String` 动态地址，不可与方法路径或 `@Path` 同时使用 |

**URL 解析优先级**：完整地址（`http://` / `https://`） > `@KtorApi(baseUrl = ...)` > Ktor `DefaultRequest` 默认 `url`。

**返回值映射**：
- `Unit`：执行请求，不反序列化响应体；
- `io.ktor.client.statement.HttpResponse`：直接返回原始响应对象；
- 任意其他类型 `T`（含泛型、可空类型与 `typealias`）：调用 `.body<T>()`，由 Ktor `ContentNegotiation` 负责反序列化。

---

## 七、单元测试写法

使用 Ktor `MockEngine` 可零网络依赖验证接口路径、参数、请求头与反序列化：

```kotlin
val client = HttpClient(
    MockEngine { request ->
        assertEquals("/v1/users/42/profile", request.url.encodedPath)
        respond(
            content = """{"id":"42","name":"Alice"}""",
            status = HttpStatusCode.OK,
            headers = headersOf(HttpHeaders.ContentType, ContentType.Application.Json.toString()),
        )
    },
) {
    install(ContentNegotiation) { json(Json { ignoreUnknownKeys = true }) }
}

val api = client.createUserApi()
val profile = api.getProfile(userId = "42")
```

运行本工程自带的全部编译期测试与集成测试：

```bash
./gradlew -p ktor-api check
```
