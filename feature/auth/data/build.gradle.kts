plugins {
    id("neodesk.android.library")
    id("neodesk.android.hilt")
}

android {
    namespace = "com.neodesk.feature.auth.data"
}

dependencies {
    implementation(project(":feature:auth:domain"))
    implementation(project(":core:domain"))
    implementation(project(":core:data"))
    implementation(project(":core:notifications"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.work.runtime)
    implementation(project(":core:security"))
    implementation(libs.appauth)
    implementation(libs.play.integrity)
}
