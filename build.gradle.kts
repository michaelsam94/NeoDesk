plugins {
    alias(libs.plugins.android.application) apply false
    alias(libs.plugins.android.library) apply false
    alias(libs.plugins.android.test) apply false
    alias(libs.plugins.kotlin.jvm) apply false
    alias(libs.plugins.kotlin.serialization) apply false
    alias(libs.plugins.kotlin.compose) apply false
    alias(libs.plugins.ksp) apply false
    alias(libs.plugins.hilt) apply false
    alias(libs.plugins.protobuf) apply false
    alias(libs.plugins.detekt) apply false
    alias(libs.plugins.ktlint) apply false
    alias(libs.plugins.android.asset.pack) apply false
    alias(libs.plugins.baselineprofile) apply false
}

subprojects {
    configurations.configureEach {
        resolutionStrategy {
            force("org.jetbrains.kotlin:kotlin-metadata-jvm:${libs.versions.kotlin.get()}")
            force("com.google.protobuf:protobuf-javalite:${libs.versions.protobuf.get()}")
            force("androidx.sqlite:sqlite:${libs.versions.sqlite.get()}")
            force("androidx.sqlite:sqlite-framework:${libs.versions.sqlite.get()}")
        }
    }
}
