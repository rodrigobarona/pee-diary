plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.animalsniffer)
}

// Everything that is not a screen and does not need Android: the diary's
// rules, its files and the layout of the PDF report. Plain Kotlin, so its
// tests run without an emulator.
kotlin {
    jvmToolchain(17)
    // Checks of the shared contract, which :app also runs on Android
    sourceSets.test { kotlin.srcDir("src/contract/kotlin") }
}

// Fails when :core calls Java that Android 9 does not have. Lint checks that
// only in :app.
animalsniffer { sourceSets = listOf(project.sourceSets.main.get()) }

dependencies {
    signature(variantOf(libs.android9.api) { artifactType("signature") })
    api(libs.serialization.json)
    api(libs.coroutines.core)
    testImplementation(kotlin("test"))
    testImplementation(libs.junit)
    testImplementation(libs.coroutines.test)
}

// The app's texts are the shared ones: no copy to keep in step
tasks.processResources {
    from(rootDir.resolve("../contract/strings")) { into("strings") }
}

tasks.test {
    useJUnitPlatform()
    val contract = rootDir.resolve("../contract")
    inputs.dir(contract)
    systemProperty("contract", contract.path)
    systemProperty("reportOutput", providers.environmentVariable("REPORT_OUTPUT").getOrElse(""))
}
