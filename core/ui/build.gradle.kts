plugins {
    alias(libs.plugins.frameflow.android.library)
    alias(libs.plugins.frameflow.android.compose)
}

android {
    namespace = "com.frameflow.studio.core.ui"
}

dependencies {
    api(project(":core:designsystem"))
    api(project(":core:model"))
    implementation(project(":core:media"))
    implementation(project(":core:ai"))
    implementation(libs.coil.compose)
}
