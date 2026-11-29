plugins {
    id("ykmagic.android.library")
    id("ykmagic.android.koin")
    id("ykmagic.android.publish")
}

android {
    namespace = "com.yikwing.extension"
}

dependencies {
    implementation(libs.androidx.exifinterface)
    api(libs.androidx.window)

    implementation(libs.okio)
}
