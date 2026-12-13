plugins {
    id("neodesk.android.library")
    id("neodesk.android.hilt")
}

android {
    namespace = "com.neodesk.feature.voice.data"
}

dependencies {
    implementation(project(":feature:voice:domain"))
    implementation(project(":core:domain"))
    implementation(project(":core:data"))
    implementation(project(":core:notifications"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.work.runtime)
}
