plugins {
    alias(libs.plugins.frameflow.android.library)
    alias(libs.plugins.frameflow.android.compose)
}

android {
    namespace = "com.frameflow.studio.core.ui"
    buildFeatures.buildConfig = true
    defaultConfig {
        // Where a report of an AI result opens: -Pframeflow.reportUrl, or empty for this repository's
        // issue form (ReportLinks.DEFAULT_TEMPLATE). Written as a Java string.
        val reportUrl = providers.gradleProperty("frameflow.reportUrl").orNull.orEmpty().trim()
        buildConfigField("String", "REPORT_URL", "\"" + reportUrl.replace("\\", "\\\\").replace("\"", "\\\"") + "\"")
    }
}

// ReportLinksTest reads the issue form the report link fills, so a change to it runs the tests again.
tasks.withType<Test>().configureEach {
    inputs.file(layout.projectDirectory.file("../../.github/ISSUE_TEMPLATE/content-report.yml"))
        .withPropertyName("issueForm")
        .withPathSensitivity(PathSensitivity.RELATIVE)
}

dependencies {
    api(project(":core:designsystem"))
    api(project(":core:model"))
    implementation(project(":core:media"))
    implementation(project(":core:ai"))
    implementation(libs.coil.compose)
    implementation(libs.androidx.browser)
    implementation(libs.androidx.core.ktx)
}
