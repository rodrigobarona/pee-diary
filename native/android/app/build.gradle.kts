plugins {
    alias(libs.plugins.android.application)
}

android {
    namespace = "care.eleva.peediary"
    compileSdk = 37

    defaultConfig {
        applicationId = "care.eleva.peediary"
        minSdk = 28
        targetSdk = 37
        versionCode = 1
        versionName = "1.0.0"
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
    }

    buildTypes {
        // Installs next to the app from Google Play, whose diary it cannot touch
        debug { applicationIdSuffix = ".debug" }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // The shared contract, run again on Android
    sourceSets.getByName("androidTest") {
        kotlin.directories.add("../core/src/contract/kotlin")
        assets.directories.add("../../contract")
    }

    lint {
        warningsAsErrors = true
        // Versions are updated on purpose, not when a new one comes out
        disable += setOf("GradleDependency", "AndroidGradlePluginVersion", "NewerVersionAvailable")
    }
}

dependencies {
    implementation(project(":core"))
    implementation(libs.androidx.core)
    androidTestImplementation(kotlin("test"))
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
}
