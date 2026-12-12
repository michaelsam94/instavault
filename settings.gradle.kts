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

rootProject.name = "InstaVault"

include(
    ":app",
    ":baselineprofile",
    ":detekt-rules",
    ":core:model",
    ":core:domain",
    ":core:designsystem",
    ":core:ui",
    ":core:database",
    ":core:network",
    ":core:security",
    ":core:sync",
    ":core:testing",
    ":feature:onboarding:presentation",
    ":feature:onboarding:domain",
    ":feature:onboarding:data",
    ":feature:auth:presentation",
    ":feature:auth:domain",
    ":feature:auth:data",
    ":feature:transfer:presentation",
    ":feature:transfer:domain",
    ":feature:transfer:data",
    ":feature:outbox:presentation",
    ":feature:outbox:domain",
    ":feature:outbox:data",
    ":feature:qr:presentation",
    ":feature:qr:domain",
    ":feature:qr:data",
    ":feature:iban:presentation",
    ":feature:iban:domain",
    ":feature:iban:data",
    ":feature:dashboard:presentation",
    ":feature:dashboard:domain",
    ":feature:dashboard:data",
    ":feature:history:presentation",
    ":feature:history:domain",
    ":feature:history:data",
)

enableFeaturePreview("TYPESAFE_PROJECT_ACCESSORS")
