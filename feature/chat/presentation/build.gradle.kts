plugins {
    id("neodesk.android.feature")
}

android {
    namespace = "com.neodesk.feature.chat.presentation"
}

dependencies {
    implementation(project(":feature:chat:domain"))
    implementation(project(":core:domain"))
    implementation(project(":core:ui"))
    implementation(project(":core:designsystem"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.markdown.m3)
    implementation(libs.markdown.code)
}
