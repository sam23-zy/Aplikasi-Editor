plugins {
    alias(libs.plugins.frameflow.android.feature)
}

android {
    namespace = "com.frameflow.studio.feature.templates"
}

dependencies {
    implementation(libs.coil.compose)
}
