plugins {
    id("instavault.jvm.library")
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:domain"))
    implementation(libs.javax.inject)
    implementation(libs.coroutines.core)
}
