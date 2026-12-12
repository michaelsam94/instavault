import com.android.build.api.dsl.CommonExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure
import org.jetbrains.kotlin.gradle.dsl.KotlinAndroidProjectExtension

internal fun Project.configureAndroid(common: CommonExtension) {
    common.compileSdk = 37
    common.compileSdkMinor = 2
    common.defaultConfig.minSdk = 26
    common.compileOptions.sourceCompatibility = JavaVersion.VERSION_17
    common.compileOptions.targetCompatibility = JavaVersion.VERSION_17
    common.lint.warningsAsErrors = true
    common.lint.abortOnError = true
    common.lint.checkReleaseBuilds = true
    common.testOptions.unitTests.isIncludeAndroidResources = true
    common.testOptions.unitTests.isReturnDefaultValues = true
    extensions.configure<KotlinAndroidProjectExtension> {
        jvmToolchain(17)
    }
}
