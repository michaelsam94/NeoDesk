plugins {
    id("neodesk.android.library")
    id("neodesk.android.hilt")
}

android {
    namespace = "com.neodesk.feature.settings.data"
}

dependencies {
    implementation(project(":feature:settings:domain"))
    implementation(project(":core:domain"))
    implementation(project(":core:data"))
    implementation(project(":core:notifications"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)
    implementation(project(":core:security"))
    implementation(project(":core:ml"))
    implementation(libs.okhttp)
}
