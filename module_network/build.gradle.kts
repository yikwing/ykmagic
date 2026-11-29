plugins {
    id("ykmagic.android.library")
    id("ykmagic.android.publish")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.yikwing.network"

    buildFeatures {
        buildConfig = true
    }
}

dependencies {
    implementation(libs.bundles.network.ktor)
    implementation(libs.kotlinx.serialization.json)
    compileOnly(libs.okhttp3)
    testImplementation(libs.ktor.client.mock)
}
