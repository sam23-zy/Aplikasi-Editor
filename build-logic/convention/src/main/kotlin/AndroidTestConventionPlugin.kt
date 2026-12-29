import com.android.build.api.dsl.TestExtension
import org.gradle.api.Plugin
import org.gradle.api.Project
import org.gradle.kotlin.dsl.configure

/**
 * A test-only module that drives another module's app from outside, such as the Baseline Profile
 * generator and the macrobenchmarks. Android 9 is the lowest level they run on.
 */
class AndroidTestConventionPlugin : Plugin<Project> {
    override fun apply(target: Project) {
        with(target) {
            pluginManager.apply("com.android.test")
            extensions.configure<TestExtension> {
                configureKotlinAndroid(this)
                defaultConfig.minSdk = MIN_SDK
                defaultConfig.targetSdk = FrameflowSdk.TARGET
                defaultConfig.testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
                lint.targetSdk = FrameflowSdk.TARGET
            }
        }
    }

    private companion object {
        const val MIN_SDK = 28
    }
}
