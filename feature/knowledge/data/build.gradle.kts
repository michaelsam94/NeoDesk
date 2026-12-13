plugins {
    id("neodesk.android.library")
    id("neodesk.android.hilt")
}

android {
    namespace = "com.neodesk.feature.knowledge.data"
}

dependencies {
    implementation(project(":feature:knowledge:domain"))
    implementation(project(":core:domain"))
    implementation(project(":core:data"))
    implementation(project(":core:notifications"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.androidx.work.runtime)
    implementation(libs.pdfbox.android)
    implementation(libs.mlkit.document.scanner)
    implementation(libs.androidx.documentfile)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)
    implementation(project(":core:ml"))
    implementation(project(":core:security"))
}
