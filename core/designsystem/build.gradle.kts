plugins {
    id("instavault.android.library")
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "app.instavault.designsystem"
    buildFeatures {
        compose = true
    }
}

dependencies {
    implementation(project(":core:model"))
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.foundation)
    implementation(libs.compose.material3)
    implementation(libs.compose.material.icons)
    implementation(libs.compose.animation)
    implementation(libs.core.ktx)
}
