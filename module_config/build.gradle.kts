plugins {
    id("ykmagic.android.library")
    id("ykmagic.android.publish")
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.yikwing.config"
}

dependencies {
    implementation(libs.kotlinx.serialization.json)
}
