plugins {
    `kotlin-dsl`
}

dependencies {
    implementation(libs.android.gradle.plugin)
    implementation(libs.kotlin.gradle.plugin)
    implementation(libs.compose.compiler.plugin)
    implementation(libs.kotlin.serialization.plugin)
    implementation(libs.ksp.gradle.plugin)
    implementation(libs.hilt.gradle.plugin)
    implementation(libs.secrets.gradle.plugin)
}

gradlePlugin {
    plugins {
        register("androidApplication") {
            id = "instavault.android.application"
            implementationClass = "InstavaultAndroidApplicationPlugin"
        }
        register("androidLibrary") {
            id = "instavault.android.library"
            implementationClass = "InstavaultAndroidLibraryPlugin"
        }
        register("androidFeature") {
            id = "instavault.android.feature"
            implementationClass = "InstavaultAndroidFeaturePlugin"
        }
        register("jvmLibrary") {
            id = "instavault.jvm.library"
            implementationClass = "InstavaultJvmLibraryPlugin"
        }
    }
}
