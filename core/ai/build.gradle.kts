plugins {
    alias(libs.plugins.frameflow.android.library)
    alias(libs.plugins.frameflow.hilt)
}

android {
    namespace = "com.frameflow.studio.core.ai"
}

// AI that runs on the phone: subject cut-out, faces, speech and voices.
dependencies {
    api(project(":core:media"))
    implementation(project(":core:common"))
    implementation(libs.kotlinx.coroutines.android)

    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.kotlinx.coroutines.test)
}
