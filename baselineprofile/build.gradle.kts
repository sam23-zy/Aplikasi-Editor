// Drives the release app from outside: the Baseline Profile it ships with, the start-up
// benchmark and a journey through the minified build. CI's release-checks job runs it on an
// emulator; ordinary builds and tests do not.
plugins {
    alias(libs.plugins.frameflow.android.test)
    alias(libs.plugins.baselineprofile)
}

android {
    namespace = "com.frameflow.studio.baselineprofile"
    targetProjectPath = ":app"
    // Macrobenchmarks run the test APK in its own process, next to the app.
    experimentalProperties["android.experimental.self-instrumenting"] = true
}

baselineProfile {
    // The emulator the job starts; no Gradle-managed device.
    useConnectedDevices = true
}

dependencies {
    implementation(libs.androidx.test.ext.junit)
    implementation(libs.androidx.test.runner)
    implementation(libs.androidx.test.uiautomator)
    implementation(libs.androidx.benchmark.macro.junit4)
}
