plugins {
    alias(libs.plugins.frameflow.android.feature)
}

android {
    namespace = "com.frameflow.studio.feature.settings"
}

dependencies {
    implementation(libs.androidx.appcompat)
}
