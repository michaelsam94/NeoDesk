plugins {
    id("neodesk.android.library")
    id("neodesk.android.hilt")
}

android {
    namespace = "com.neodesk.feature.governance.data"
}

dependencies {
    implementation(project(":feature:governance:domain"))
    implementation(project(":core:domain"))
    implementation(project(":core:data"))
    implementation(project(":core:notifications"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.work.runtime)
    implementation(project(":core:ml"))
    implementation(libs.okhttp)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)
}
