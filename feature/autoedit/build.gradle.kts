plugins {
    alias(libs.plugins.frameflow.android.feature)
}

android {
    namespace = "com.frameflow.studio.feature.autoedit"
}

dependencies {
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.media3.ui.compose)
    implementation(libs.coil.compose)
}
