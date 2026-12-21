plugins {
    alias(libs.plugins.frameflow.android.library)
    alias(libs.plugins.frameflow.hilt)
}

android {
    namespace = "com.frameflow.studio.core.datastore"
}

dependencies {
    implementation(project(":core:model"))
    implementation(project(":core:common"))
    api(libs.androidx.datastore.preferences)

    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.turbine)
}
