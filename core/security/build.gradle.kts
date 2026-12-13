plugins {
    id("neodesk.android.library")
    id("neodesk.android.hilt")
}

android {
    namespace = "com.neodesk.core.security"
}

dependencies {
    implementation(project(":core:domain"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.tink.android)
    implementation(libs.androidx.biometric)
    implementation(libs.play.integrity)
    implementation(libs.kotlinx.coroutines.android)
}
