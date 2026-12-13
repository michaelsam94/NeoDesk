pluginManagement {
    includeBuild("build-logic")
    repositories {
        google {
            content {
                includeGroupByRegex("com\\.android.*")
                includeGroupByRegex("com\\.google.*")
                includeGroupByRegex("androidx.*")
            }
        }
        mavenCentral()
        gradlePluginPortal()
    }
}

dependencyResolutionManagement {
    repositoriesMode.set(RepositoriesMode.FAIL_ON_PROJECT_REPOS)
    repositories {
        google()
        mavenCentral()
    }
}

rootProject.name = "NeoDesk"

include(
    ":app",
    ":core:domain",
    ":core:data",
    ":core:designsystem",
    ":core:ui",
    ":core:security",
    ":core:ml",
    ":core:notifications",
    ":feature:chat:domain",
    ":feature:chat:data",
    ":feature:chat:presentation",
    ":feature:knowledge:domain",
    ":feature:knowledge:data",
    ":feature:knowledge:presentation",
    ":feature:agent:domain",
    ":feature:agent:data",
    ":feature:agent:presentation",
    ":feature:governance:domain",
    ":feature:governance:data",
    ":feature:governance:presentation",
    ":feature:voice:domain",
    ":feature:voice:data",
    ":feature:voice:presentation",
    ":feature:settings:domain",
    ":feature:settings:data",
    ":feature:settings:presentation",
    ":feature:auth:domain",
    ":feature:auth:data",
    ":feature:auth:presentation",
    ":baselineprofile",
    ":macrobenchmark",
    ":embedding_model_pack",
)
