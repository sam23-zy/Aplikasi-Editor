plugins {
    alias(libs.plugins.frameflow.android.feature)
}

android {
    namespace = "com.frameflow.studio.feature.home"
}

dependencies {
    implementation(libs.androidx.activity.compose)
}
