plugins {
    alias(libs.plugins.frameflow.android.library)
}

android {
    namespace = "com.frameflow.studio.core.testing"
}

// Test doubles shared by the modules' unit tests. Never a dependency of production code.
dependencies {
    api(project(":core:model"))
    api(project(":core:common"))
    api(project(":core:data"))
    api(project(":core:media"))
    implementation(project(":core:datastore"))
    api(libs.kotlinx.coroutines.test)
    api(libs.junit)
}
