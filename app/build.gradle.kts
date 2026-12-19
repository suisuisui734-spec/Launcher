plugins {
    id("amphora.android.application")
}

android {
    namespace = "app.coreengine.launcher"

    androidResources {
        noCompress += "xz"
    }

    defaultConfig {
        applicationId = "app.coreengine.launcher"
        versionCode = 1
        versionName = "0.1.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }
}

dependencies {
    implementation(project(":sdk"))
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.ktx)
}
