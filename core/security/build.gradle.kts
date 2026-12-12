plugins {
    id("instavault.android.library")
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "app.instavault.security"
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:domain"))
    implementation(libs.hilt.android)
    implementation(libs.datastore)
    implementation(libs.tink.android)
    implementation(libs.biometric)
    implementation(libs.coroutines.core)
    implementation(libs.kotlinx.serialization.json)
    ksp(libs.hilt.compiler)
}
