plugins {
    alias(libs.plugins.frameflow.android.library)
    alias(libs.plugins.frameflow.android.compose)
}

android {
    namespace = "com.frameflow.studio.core.designsystem"
}

dependencies {
    api(project(":core:model"))
    api(libs.androidx.compose.foundation)
    api(libs.androidx.compose.material3)
    api(libs.androidx.compose.ui)
    api(libs.androidx.compose.animation)
}
