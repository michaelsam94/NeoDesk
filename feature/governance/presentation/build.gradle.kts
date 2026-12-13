plugins {
    id("neodesk.android.feature")
}

android {
    namespace = "com.neodesk.feature.governance.presentation"
}

dependencies {
    implementation(project(":feature:governance:domain"))
    implementation(project(":core:domain"))
    implementation(project(":core:ui"))
    implementation(project(":core:designsystem"))
    implementation(libs.androidx.core.ktx)
}
