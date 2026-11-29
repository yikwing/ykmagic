plugins {
    id("ykmagic.android.library")
    id("ykmagic.android.compose")
    id("ykmagic.android.publish")
}

android {
    namespace = "com.yikwing.compose"
}

dependencies {
    implementation(libs.coil.compose)
}
