import com.android.build.api.dsl.CommonExtension
import org.gradle.api.JavaVersion
import org.gradle.api.Project
import org.gradle.api.plugins.JavaPluginExtension
import org.gradle.api.tasks.testing.Test
import org.gradle.kotlin.dsl.configure
import org.gradle.kotlin.dsl.withType
import org.jetbrains.kotlin.gradle.dsl.JvmTarget
import org.jetbrains.kotlin.gradle.tasks.KotlinJvmCompile

/** Common Android configuration for application and library modules. */
internal fun Project.configureKotlinAndroid(extension: CommonExtension) {
    extension.compileSdk = FrameflowSdk.COMPILE
    extension.compileSdkMinor = FrameflowSdk.COMPILE_MINOR
    extension.defaultConfig.minSdk = FrameflowSdk.MIN
    extension.compileOptions.sourceCompatibility = JavaVersion.VERSION_17
    extension.compileOptions.targetCompatibility = JavaVersion.VERSION_17
    extension.testOptions.unitTests.isIncludeAndroidResources = true
    configureKotlin()
    configureTests()
}

/** Configuration for pure Kotlin/JVM modules. */
internal fun Project.configureKotlinJvm() {
    extensions.configure<JavaPluginExtension> {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    configureKotlin()
    configureTests()
}

private fun Project.configureKotlin() {
    tasks.withType<KotlinJvmCompile>().configureEach {
        compilerOptions {
            jvmTarget.set(JvmTarget.JVM_17)
            freeCompilerArgs.add("-Xjsr305=strict")
        }
    }
}

/**
 * Android unit-test tasks always see generated classes (R, Hilt), so Gradle's
 * "no tests discovered" check would fail every module that has no tests yet.
 * Keep the check only where tests are actually written, so a broken test
 * setup in those modules still fails the build.
 */
private fun Project.configureTests() {
    val hasWrittenTests = file("src/test").exists()
    tasks.withType<Test>().configureEach {
        failOnNoDiscoveredTests.set(hasWrittenTests)
    }
}
