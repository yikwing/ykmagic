import java.util.Properties

plugins {
    // Convention Plugins
    id("ykmagic.android.application")
    id("ykmagic.android.compose")

    id("kotlin-parcelize")

    id("ykmagic.android.wire")

    id("ykmagic.android.room")
    id("ykmagic.android.ktorapi")
    id("ykmagic.android.koin")
    alias(libs.plugins.kotlin.serialization)
}

// 读取 config（通过 providers.fileContents 纳入 Configuration Cache 输入跟踪）
val injectJson: String =
    providers
        .fileContents(rootProject.layout.projectDirectory.file("android_env.json"))
        .asText
        .orElse("{}")
        .get()

// 读取签名配置（CI 环境缺少本地 keystore.properties 时回退默认签名）
val keystoreProperties: Properties? =
    providers
        .fileContents(rootProject.layout.projectDirectory.file("keystore.properties"))
        .asText
        .orNull
        ?.let { content ->
            Properties().apply { load(content.reader()) }
        }

// 通过 Gradle 属性注入构建时间，避免配置阶段调用 LocalDateTime.now() 破坏 Configuration Cache
// 发布构建可传 -PbuildTime="2026-11-29 12:00:00"
val buildTime: String = providers.gradleProperty("buildTime").orElse("dev").get()

// 获取 version code
// Use providers.exec so the git call is a configuration-cache aware build input
// instead of an unsupported configuration-time external process.
//
// Launch git through /usr/bin/env: the JVM resolves a bare executable name against the
// daemon's own PATH, not the PATH handed to the child process. An IDE-launched daemon
// inherits the macOS GUI default PATH (no Homebrew), so "git" would resolve to
// /usr/bin/git — the xcrun shim, which exits 1 when DEVELOPER_DIR points at an Xcode
// that is not installed. env performs the lookup with the child's PATH instead.
fun gitVersionCode(): Int {
    val output =
        providers
            .exec {
                commandLine(
                    "/usr/bin/env",
                    "git",
                    "rev-list",
                    "HEAD",
                    "--count",
                )
            }.standardOutput.asText
            .get()
    return (output.trim().toIntOrNull() ?: 0) + 4645
}

// 将字符串转义为合法的 Java 字符串字面量（替代从 AGP classpath 泄漏的 GsonBuilder）
fun escapeJavaStringLiteral(raw: String): String =
    buildString(raw.length + 16) {
        append('"')
        for (ch in raw) {
            when (ch) {
                '\\' -> append("\\\\")
                '"' -> append("\\\"")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                '\b' -> append("\\b")
                '\u000C' -> append("\\f")
                else -> append(ch)
            }
        }
        append('"')
    }

android {
    namespace = "com.yikwing.ykquickdev"

    defaultConfig {
        applicationId = "com.yikwing.ykquickdev"
        versionCode = gitVersionCode()
        versionName = "1.0.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        manifestPlaceholders["debug_time"] = buildTime
    }

    // localeFilters 是官方语言过滤 API，目前仍标记为 Incubating。
    @Suppress("UnstableApiUsage")
    androidResources {
        localeFilters += listOf("en", "zh")
    }

    signingConfigs {
        keystoreProperties?.let { props ->
            create("config") {
                storeFile = rootProject.file(props.getProperty("storeFile"))
                keyAlias = props.getProperty("keyAlias")
                keyPassword = props.getProperty("keyPassword")
                storePassword = props.getProperty("storePassword")
            }
        }
    }

    val customSigningConfig = signingConfigs.findByName("config")
    val escapedConfigJson = escapeJavaStringLiteral(injectJson)

    buildTypes {
        debug {
            customSigningConfig?.let { signingConfig = it }
            ndk {
                abiFilters += listOf("arm64-v8a", "x86_64")
            }
            buildConfigField("String", "YK_CONFIG", escapedConfigJson)
        }

        release {
            customSigningConfig?.let { signingConfig = it }
            isMinifyEnabled = true
            isShrinkResources = true
            ndk {
                abiFilters += listOf("arm64-v8a")
            }
            buildConfigField("String", "YK_CONFIG", escapedConfigJson)
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }

    lint {
        checkDependencies = true
    }
}

composeCompiler {
    reportsDestination = layout.buildDirectory.dir("compose_reports")
    metricsDestination = layout.buildDirectory.dir("compose_metrics")
}

dependencies {
    // 官方依赖库
    implementation(libs.androidx.activity.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.datastore)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.recyclerview)

    // 三方依赖库
    implementation(libs.bundles.network.ktor)
    testImplementation(libs.ktor.client.mock)

    arrayOf(
        ":module_config",
        ":module_network",
        ":module_proxy",
        ":module_extension",
        ":module_compose",
    ).forEach { dep ->
        implementation(project(dep))
    }

    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.navigation3)

    implementation(libs.androidx.constraintlayout.compose)
    implementation(libs.androidx.navigation3.runtime)
    implementation(libs.androidx.navigation3.ui)

    implementation(libs.coil.compose)
    implementation(libs.coil.network.ktor3)

    // Debug依赖库
    debugImplementation(libs.glance)
    debugImplementation(libs.leakcanary.android)

    // compose viewmodel 依赖
    implementation(libs.koin.compose.viewmodel)

    // https://juejin.cn/post/7079229035254906888
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.okio)
}
