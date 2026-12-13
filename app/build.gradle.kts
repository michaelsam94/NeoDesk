plugins {
    id("neodesk.android.application")
    id("neodesk.android.hilt")
    id("androidx.baselineprofile")
}

android {
    namespace = "com.neodesk.app"
    defaultConfig {
        applicationId = "com.neodesk.app"
        ndk {
            abiFilters += "arm64-v8a"
        }
    }
    flavorDimensions += "backend"
    productFlavors {
        create("prod") {
            dimension = "backend"
            isDefault = true
            buildConfigField("Boolean", "MOCK_BACKEND", "false")
        }
        create("mock") {
            dimension = "backend"
            applicationIdSuffix = ".mock"
            buildConfigField("Boolean", "MOCK_BACKEND", "true")
        }
    }
    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
        }
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = signingConfigs.getByName("debug")
        }
    }
    packaging {
        jniLibs {
            useLegacyPackaging = false
        }
    }
}

dependencies {
    implementation(project(":core:domain"))
    implementation(project(":core:data"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:ui"))
    implementation(project(":core:security"))
    implementation(project(":core:ml"))
    implementation(project(":core:notifications"))
    implementation(project(":feature:auth:domain"))
    implementation(project(":feature:auth:data"))
    implementation(project(":feature:auth:presentation"))
    implementation(project(":feature:chat:domain"))
    implementation(project(":feature:chat:data"))
    implementation(project(":feature:chat:presentation"))
    implementation(project(":feature:knowledge:domain"))
    implementation(project(":feature:knowledge:data"))
    implementation(project(":feature:knowledge:presentation"))
    implementation(project(":feature:agent:domain"))
    implementation(project(":feature:agent:data"))
    implementation(project(":feature:agent:presentation"))
    implementation(project(":feature:governance:domain"))
    implementation(project(":feature:governance:data"))
    implementation(project(":feature:governance:presentation"))
    implementation(project(":feature:voice:domain"))
    implementation(project(":feature:voice:data"))
    implementation(project(":feature:voice:presentation"))
    implementation(project(":feature:settings:domain"))
    implementation(project(":feature:settings:data"))
    implementation(project(":feature:settings:presentation"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.splashscreen)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.window)
    implementation(libs.androidx.work.runtime)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.timber)
    implementation(libs.coil.compose)
    implementation(libs.coil.network)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.compose.material.icons)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.androidx.compose.material3.window)
    implementation(libs.androidx.compose.adaptive)
    implementation(libs.androidx.compose.adaptive.layout)
    implementation(libs.androidx.compose.adaptive.navigation)
    implementation(libs.androidx.compose.navigation.suite)

    testImplementation(libs.junit.jupiter)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.mockk)
    testImplementation(libs.turbine)
    testRuntimeOnly(libs.junit.platform.launcher)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.espresso)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.hilt.testing)
    kspAndroidTest(libs.hilt.compiler)
    debugImplementation(libs.androidx.compose.ui.test.manifest)

    baselineProfile(project(":baselineprofile"))
}

baselineProfile {
    warnings {
        disabledVariants = false
    }
}
