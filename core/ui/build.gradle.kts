plugins {
    id("neodesk.android.library")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.neodesk.core.ui"
}

dependencies {
    implementation(project(":core:designsystem"))
    implementation(project(":core:domain"))
    implementation(libs.androidx.core.ktx)
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.androidx.compose.animation)
    implementation(libs.markdown.m3)
    implementation(libs.markdown.code)
    implementation(libs.kotlinx.collections.immutable)
}
