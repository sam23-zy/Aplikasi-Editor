plugins {
    alias(libs.plugins.frameflow.android.library)
    alias(libs.plugins.frameflow.hilt)
    alias(libs.plugins.kotlin.serialization)
}

android {
    namespace = "com.frameflow.studio.core.ai"
}

// AI that runs on the phone (subject cut-out, faces, speech and voices) and in the cloud with the
// person's own keys (Groq, Stability AI, Gemini API).
dependencies {
    api(project(":core:media"))
    implementation(project(":core:common"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.datastore.preferences)
    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.mlkit.subject.segmentation)
    implementation(libs.mlkit.face.detection)
    implementation(libs.mlkit.genai.speech)
    implementation(libs.play.services.base)

    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.kotlinx.coroutines.test)

    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.ext.junit)
}
