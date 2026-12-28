plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.compose)
}

android {
    namespace = "care.eleva.peediary"
    compileSdk { version = release(37) { minorApiLevel = 2 } }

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
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"))
        }
    }

    buildFeatures { compose = true }

    // Material's own texts, in the languages of the app
    androidResources { localeFilters += listOf("en", "en-rGB", "es", "pt", "pt-rPT") }
    // The language is chosen in the app, so Google Play must not leave the others out
    bundle { language { enableSplit = false } }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // The shared contract, run again on Android
    sourceSets.getByName("androidTest") {
        kotlin.directories.add("../core/src/contract/kotlin")
        assets.directories.add("../../contract")
    }

    // Compose's state calls a few parts of Android, which do nothing in these
    testOptions.unitTests {
        isReturnDefaultValues = true
        all { it.useJUnitPlatform() }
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
    implementation(libs.androidx.activity)
    implementation(libs.androidx.lifecycle)
    implementation(libs.androidx.splash)
    implementation(libs.coroutines.android)
    implementation(platform(libs.compose.bom))
    implementation(libs.compose.ui)
    implementation(libs.compose.material3)
    debugImplementation(libs.compose.test.manifest)
    // The version the tests on a phone need; the app itself uses an older one
    debugImplementation(libs.androidx.concurrent)
    testImplementation(kotlin("test-junit5"))
    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
    androidTestImplementation(platform(libs.compose.bom))
    androidTestImplementation(libs.compose.test)
    androidTestImplementation(libs.compose.test.accessibility)
    androidTestImplementation(kotlin("test"))
    androidTestImplementation(libs.androidx.test.runner)
    androidTestImplementation(libs.androidx.test.junit)
}

// The accessibility checks bring Guava, which has this class in it; the app has it too
configurations.matching { it.name == "debugAndroidTestRuntimeClasspath" }.configureEach { exclude("com.google.guava", "listenablefuture") }
