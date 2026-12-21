plugins {
    alias(libs.plugins.frameflow.android.library)
    alias(libs.plugins.frameflow.android.room)
    alias(libs.plugins.frameflow.hilt)
}

android {
    namespace = "com.frameflow.studio.core.database"
}

dependencies {
    implementation(project(":core:model"))
    implementation(libs.kotlinx.coroutines.core)

    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
}
