package com.neodesk.buildlogic

import com.android.build.api.dsl.ApplicationExtension
import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.dependencies
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.dsl.KotlinJvmProjectExtension

class AndroidApplicationConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("com.android.application")
        pluginManager.apply("org.jetbrains.kotlin.plugin.compose")
        pluginManager.apply("org.jetbrains.kotlin.plugin.serialization")
        extensions.configure<ApplicationExtension> {
            configureApplication()
            defaultConfig {
                versionCode = 1
                versionName = "1.0.0"
            }
            buildFeatures {
                compose = true
                buildConfig = true
            }
        }
        configureKotlin()
        addDesugar()
    }
}

class AndroidLibraryConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("com.android.library")
        pluginManager.apply("org.jetbrains.kotlin.plugin.serialization")
        extensions.configure<LibraryExtension> {
            configureLibrary()
            buildFeatures {
                buildConfig = true
            }
        }
        configureKotlin()
        addDesugar()
        dependencies {
            add("implementation", libs().findLibrary("androidx-annotation").get())
            add("testImplementation", libs().findLibrary("junit-jupiter").get())
            add("testRuntimeOnly", libs().findLibrary("junit-platform-launcher").get())
        }
    }
}

class AndroidFeatureConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("neodesk.android.library")
        pluginManager.apply("neodesk.android.hilt")
        pluginManager.apply("org.jetbrains.kotlin.plugin.compose")
        extensions.configure<LibraryExtension> {
            buildFeatures {
                compose = true
            }
        }
        val catalog = libs()
        dependencies {
            add("implementation", platform(catalog.findLibrary("androidx-compose-bom").get()))
            add("implementation", catalog.findLibrary("androidx-compose-ui").get())
            add("implementation", catalog.findLibrary("androidx-compose-ui-tooling-preview").get())
            add("implementation", catalog.findLibrary("androidx-compose-material3").get())
            add("implementation", catalog.findLibrary("androidx-compose-material-icons").get())
            add("implementation", catalog.findLibrary("androidx-compose-foundation").get())
            add("implementation", catalog.findLibrary("androidx-compose-animation").get())
            add("implementation", catalog.findLibrary("androidx-lifecycle-runtime-compose").get())
            add("implementation", catalog.findLibrary("androidx-lifecycle-viewmodel-compose").get())
            add("implementation", catalog.findLibrary("androidx-hilt-navigation-compose").get())
            add("implementation", catalog.findLibrary("kotlinx-collections-immutable").get())
            add("debugImplementation", catalog.findLibrary("androidx-compose-ui-tooling").get())
        }
    }
}

class AndroidHiltConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("com.google.devtools.ksp")
        pluginManager.apply("com.google.dagger.hilt.android")
        dependencies {
            add("implementation", libs().findLibrary("hilt-android").get())
            add("ksp", libs().findLibrary("hilt-compiler").get())
            add("ksp", libs().findLibrary("kotlin-metadata-jvm").get())
        }
    }
}

class JvmDomainConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) = with(target) {
        pluginManager.apply("org.jetbrains.kotlin.jvm")
        pluginManager.apply("org.jetbrains.kotlin.plugin.serialization")
        extensions.configure<JavaPluginExtension> {
            sourceCompatibility = JavaVersion.VERSION_17
            targetCompatibility = JavaVersion.VERSION_17
        }
        extensions.configure<KotlinJvmProjectExtension> {
            compilerOptions {
                jvmTarget.set(JvmTarget.JVM_17)
                freeCompilerArgs.add("-opt-in=kotlinx.coroutines.ExperimentalCoroutinesApi")
            }
        }
        dependencies {
            add("implementation", libs().findLibrary("kotlinx-coroutines-core").get())
            add("implementation", libs().findLibrary("kotlinx-serialization-json").get())
            add("testImplementation", libs().findLibrary("junit-jupiter").get())
            add("testImplementation", libs().findLibrary("kotlinx-coroutines-test").get())
            add("testRuntimeOnly", libs().findLibrary("junit-platform-launcher").get())
        }
        tasks.withType(org.gradle.api.tasks.testing.Test::class.java).configureEach {
            useJUnitPlatform()
        }
    }
}
