import com.android.build.api.dsl.LibraryExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure

class InstavaultAndroidFeaturePlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("com.android.library")
            pluginManager.apply("org.jetbrains.kotlin.plugin.compose")
            pluginManager.apply("com.google.devtools.ksp")
            pluginManager.apply("com.google.dagger.hilt.android")
            pluginManager.apply("org.jetbrains.kotlin.plugin.serialization")
            extensions.configure<LibraryExtension> {
                configureAndroid(this)
                buildFeatures {
                    compose = true
                }
            }
            tasks.register("testMockDebugUnitTest") {
                dependsOn("testDebugUnitTest")
            }
            tasks.register("lintMockRelease") {
                dependsOn("lintRelease")
            }
        }
    }
}
