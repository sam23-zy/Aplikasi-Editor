plugins {
    alias(libs.plugins.frameflow.jvm.library)
    alias(libs.plugins.kotlin.serialization)
}

dependencies {
    api(libs.kotlinx.serialization.json)
    implementation(libs.androidx.annotation)
}
