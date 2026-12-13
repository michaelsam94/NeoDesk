plugins {
    `kotlin-dsl`
}

dependencies {
    compileOnly(libs.android.gradle.plugin)
    compileOnly(libs.kotlin.gradle.plugin)
    compileOnly(libs.compose.gradle.plugin)
    compileOnly(libs.ksp.gradle.plugin)
    compileOnly(libs.hilt.gradle.plugin)
    compileOnly(libs.kotlin.serialization.gradle.plugin)
}

gradlePlugin {
    plugins {
        register("androidApplication") {
            id = "neodesk.android.application"
            implementationClass = "com.neodesk.buildlogic.AndroidApplicationConventionPlugin"
        }
        register("androidLibrary") {
            id = "neodesk.android.library"
            implementationClass = "com.neodesk.buildlogic.AndroidLibraryConventionPlugin"
        }
        register("androidFeature") {
            id = "neodesk.android.feature"
            implementationClass = "com.neodesk.buildlogic.AndroidFeatureConventionPlugin"
        }
        register("androidHilt") {
            id = "neodesk.android.hilt"
            implementationClass = "com.neodesk.buildlogic.AndroidHiltConventionPlugin"
        }
        register("jvmDomain") {
            id = "neodesk.jvm.domain"
            implementationClass = "com.neodesk.buildlogic.JvmDomainConventionPlugin"
        }
    }
}
