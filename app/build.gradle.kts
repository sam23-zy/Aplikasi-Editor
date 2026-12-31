import java.util.Properties

plugins {
    alias(libs.plugins.frameflow.android.application)
    alias(libs.plugins.frameflow.android.compose)
    alias(libs.plugins.frameflow.hilt)
    alias(libs.plugins.kotlin.serialization)
    alias(libs.plugins.baselineprofile)
}

android {
    namespace = "com.frameflow.studio"

    defaultConfig {
        applicationId = "com.frameflow.studio"
        // CI passes the run number so every published preview build can be
        // installed over the previous one.
        versionCode = providers.gradleProperty("frameflow.versionCode").orNull?.toIntOrNull() ?: 1
        versionName = "1.1.0"
        // The commit a build came from, shown in About; CI passes it, local builds say "local".
        val commit = providers.gradleProperty("frameflow.commit").orNull
            ?.filter { it.isLetterOrDigit() }?.take(7)?.ifEmpty { null } ?: "local"
        buildConfigField("String", "COMMIT", "\"$commit\"")

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Each test starts from a freshly installed app: no projects, settings or saved state.
        testInstrumentationRunnerArguments["clearPackageData"] = "true"
        // Files a test saves with TestStorage (the store screenshots) are copied back into
        // build/outputs/connected_android_test_additional_output.
        testInstrumentationRunnerArguments["useTestStorageService"] = "true"
        // Log how the process of the test before ended, when it did not end as tests do, and turn a
        // test that hangs into a failure that logs its threads.
        testInstrumentationRunnerArguments["listener"] =
            "com.frameflow.studio.device.ExitReasonListener,com.frameflow.studio.device.StuckTestListener"
    }

    testOptions {
        execution = "ANDROIDX_TEST_ORCHESTRATOR"
        animationsDisabled = true
    }

    signingConfigs {
        // Public test key for preview builds only. Play releases are signed with
        // a private upload key that is never committed.
        create("preview") {
            storeFile = file("preview.keystore")
            storePassword = "frameflow-preview"
            keyAlias = "preview"
            keyPassword = "frameflow-preview"
        }
    }

    // The Play upload key: from CI secrets, or a local keystore.properties that is never
    // committed. Without one, release builds are unsigned and only good for checking.
    val keystoreProperties = rootProject.file("keystore.properties").takeIf { it.isFile }?.let { file ->
        val loaded = Properties().apply { file.inputStream().use(::load) }
        loaded.stringPropertyNames().associateWith(loaded::getProperty)
    }
    val upload = uploadSigning(
        env = { name -> providers.environmentVariable(name).orNull },
        properties = keystoreProperties,
        baseDir = rootDir,
    )
    val uploadConfig = when (upload) {
        UploadSigning.None -> {
            logger.warn("FRAMEFLOW: no upload key is set, so release builds are unsigned. See docs/play-release.md.")
            null
        }
        is UploadSigning.Incomplete ->
            throw GradleException("FRAMEFLOW upload key is incomplete. Missing: " + upload.missing.joinToString())
        is UploadSigning.Complete -> signingConfigs.create("upload") {
            storeFile = upload.storeFile
            storePassword = upload.storePassword
            keyAlias = upload.keyAlias
            keyPassword = upload.keyPassword
        }
    }

    buildTypes {
        getByName("release") {
            signingConfig = uploadConfig
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
        }
        create("preview") {
            initWith(getByName("release"))
            applicationIdSuffix = ".preview"
            versionNameSuffix = "-preview"
            // Set again after initWith, so a preview never inherits the upload key.
            signingConfig = signingConfigs.getByName("preview")
            matchingFallbacks += listOf("release")
        }
    }

    buildFeatures {
        buildConfig = true
    }

    androidResources {
        // The app's own three languages; libraries' other translations stay out of the APK.
        localeFilters += listOf("en", "ms", "in")
    }

    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }

    bundle {
        // The language can be picked in Settings, whatever the phone's is, so a bundle from Play
        // must install every language rather than only the phone's.
        language {
            enableSplit = false
        }
    }
}

baselineProfile {
    // The profile is made in CI (the release-checks job) and committed, so ordinary builds
    // never need a device for it.
    mergeIntoMain = true
    automaticGenerationDuringBuild = false
    saveInSrc = true
}

// StoreListingTest reads the Play listing at the repository's root, so a change to it runs the tests again.
tasks.withType<Test>().configureEach {
    inputs.dir(layout.projectDirectory.dir("../fastlane/metadata"))
        .withPropertyName("storeListing")
        .withPathSensitivity(PathSensitivity.RELATIVE)
}

dependencies {
    baselineProfile(project(":baselineprofile"))
    implementation(project(":core:model"))
    implementation(project(":core:common"))
    implementation(project(":core:designsystem"))
    implementation(project(":core:ui"))
    implementation(project(":core:data"))
    implementation(project(":core:media"))
    implementation(project(":feature:home"))
    implementation(project(":feature:gallery"))
    implementation(project(":feature:projects"))
    implementation(project(":feature:editor"))
    implementation(project(":feature:aistudio"))
    implementation(project(":feature:templates"))
    implementation(project(":feature:settings"))
    implementation(project(":feature:export"))
    implementation(project(":feature:autoedit"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.compose)
    // Android 14 goes on sending a back gesture's progress after its window let go: 1.1 stopped
    // the app on it, 1.2 ignores it. Above what the activity library asks, for every screen.
    implementation(libs.androidx.navigationevent)
    implementation(libs.androidx.core.splashscreen)
    implementation(libs.androidx.profileinstaller)
    implementation(libs.androidx.compose.material3)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.process)
    implementation(libs.androidx.navigation.compose)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.coil.compose)
    implementation(libs.coil.core)

    testImplementation(project(":core:testing"))
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core)
    testImplementation(libs.androidx.test.ext.junit)
    testImplementation(libs.hilt.android.testing)
    kspTest(libs.hilt.compiler)

    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.core)
    androidTestImplementation(libs.androidx.test.ext.junit)
    androidTestImplementation(libs.androidx.compose.ui.test.junit4)
    androidTestImplementation(libs.kotlinx.coroutines.test)
    androidTestImplementation(libs.androidx.test.uiautomator)
    androidTestImplementation(libs.androidx.test.services.storage)
    androidTestUtil(libs.androidx.test.orchestrator)
    androidTestUtil(libs.androidx.test.services)
}
