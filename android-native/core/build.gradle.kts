plugins {
    alias(libs.plugins.kotlin.jvm)
    alias(libs.plugins.kotlin.serialization)
}

kotlin {
    jvmToolchain(17)
}

dependencies {
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.kotlinx.coroutines.core)

    testImplementation(libs.junit5.jupiter)
    testRuntimeOnly(libs.junit5.platform.launcher)
}

tasks.test {
    useJUnitPlatform()
    // NoteMergerTest reads it; without this a changed case reuses the old pass.
    inputs.file(rootProject.file("../tests/fixtures/crossedLists.json"))
    inputs.file(rootProject.file("../tests/fixtures/linkMerges.json"))
    inputs.file(rootProject.file("../tests/fixtures/imageFiles.json"))
}
