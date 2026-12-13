plugins {
    id("neodesk.android.library")
    id("neodesk.android.hilt")
}

android {
    namespace = "com.neodesk.core.ml"
}

dependencies {
    implementation(project(":core:domain"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
}
