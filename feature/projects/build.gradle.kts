plugins {
    alias(libs.plugins.frameflow.android.feature)
}

android {
    namespace = "com.frameflow.studio.feature.projects"
}

dependencies {
    implementation(libs.androidx.activity.compose)
}
