plugins {
    alias(libs.plugins.frameflow.android.feature)
}

android {
    namespace = "com.frameflow.studio.feature.export"
}

dependencies {
    implementation(libs.androidx.core.ktx)

    testImplementation(libs.hilt.android.testing)
    kspTest(libs.hilt.compiler)
}
