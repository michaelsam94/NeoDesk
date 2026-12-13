plugins {
    id("neodesk.android.feature")
}

android {
    namespace = "com.neodesk.feature.agent.presentation"
}

dependencies {
    implementation(project(":feature:agent:domain"))
    implementation(project(":core:domain"))
    implementation(project(":core:ui"))
    implementation(project(":core:designsystem"))
    implementation(libs.androidx.core.ktx)
}
