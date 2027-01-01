import groovy.json.JsonSlurper
import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

fun readDotEnv(file: java.io.File): Map<String, String> {
    if (!file.exists()) return emptyMap()
    val map = mutableMapOf<String, String>()
    file.forEachLine { raw ->
        val line = raw.trim()
        if (line.isEmpty() || line.startsWith("#")) return@forEachLine
        val idx = line.indexOf('=')
        if (idx <= 0) return@forEachLine
        val key = line.substring(0, idx).trim()
        var value = line.substring(idx + 1).trim()
        if ((value.startsWith("\"") && value.endsWith("\"")) ||
            (value.startsWith("'") && value.endsWith("'"))
        ) {
            value = value.substring(1, value.length - 1)
        }
        map[key] = value
    }
    return map
}

@Suppress("UNCHECKED_CAST")
fun readEasLiveEnv(file: java.io.File): Map<String, String> {
    if (!file.exists()) return emptyMap()
    val root = JsonSlurper().parse(file) as? Map<String, Any?> ?: return emptyMap()
    val build = root["build"] as? Map<String, Any?> ?: return emptyMap()
    val live = build["live"] as? Map<String, Any?> ?: return emptyMap()
    val env = live["env"] as? Map<String, Any?> ?: return emptyMap()
    return env.mapValues { it.value?.toString().orEmpty() }
}

fun String.asBuildConfigString(): String =
    "\"" + replace("\\", "\\\\").replace("\"", "\\\"") + "\""

val repoRoot = rootProject.projectDir.parentFile
val devEnv = readDotEnv(File(repoRoot, ".env"))
val liveEnv = readEasLiveEnv(File(repoRoot, "eas.json"))
val localProps = Properties().apply {
    val f = File(rootProject.projectDir, "local.properties")
    if (f.exists()) f.inputStream().use(::load)
}

val devSupabaseUrl = (devEnv["EXPO_PUBLIC_SUPABASE_URL"] ?: "http://127.0.0.1:54321")
val devSupabaseAnonKey = (devEnv["EXPO_PUBLIC_SUPABASE_ANON_KEY"] ?: "")
val liveSupabaseUrl = (liveEnv["EXPO_PUBLIC_SUPABASE_URL"] ?: "https://svbrvtnldkjwtnppsugi.supabase.co")
val liveSupabaseAnonKey = (liveEnv["EXPO_PUBLIC_SUPABASE_ANON_KEY"] ?: "")

android {
    namespace = "com.adawoodjee.notes.poc"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.adawoodjee.notes"
        minSdk = 24
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        targetSdk = 36
        versionCode = 41
        versionName = "0.6.2-dev13"
        vectorDrawables.useSupportLibrary = true
    }

    flavorDimensions += "stack"
    productFlavors {
        create("dev") {
            dimension = "stack"
            applicationIdSuffix = ".dev"
            resValue("string", "app_name", "Notes (Dev)")
            buildConfigField("String", "STACK_NAME", "dev".asBuildConfigString())
            buildConfigField("String", "SUPABASE_URL", devSupabaseUrl.asBuildConfigString())
            buildConfigField("String", "SUPABASE_ANON_KEY", devSupabaseAnonKey.asBuildConfigString())
            buildConfigField("boolean", "IS_DEV_STACK", "true")
            manifestPlaceholders["deepLinkScheme"] = "notes-poc"
            manifestPlaceholders["allowCleartext"] = "true"
        }
        create("live") {
            dimension = "stack"
            resValue("string", "app_name", "Notes")
            buildConfigField("String", "STACK_NAME", "live".asBuildConfigString())
            buildConfigField("String", "SUPABASE_URL", liveSupabaseUrl.asBuildConfigString())
            buildConfigField("String", "SUPABASE_ANON_KEY", liveSupabaseAnonKey.asBuildConfigString())
            buildConfigField("boolean", "IS_DEV_STACK", "false")
            manifestPlaceholders["deepLinkScheme"] = "notes"
            manifestPlaceholders["allowCleartext"] = "false"
        }
    }

    // Keep the synthetic benchmark out of normal builds and all live variants.
    if (providers.gradleProperty("screenAudit").orNull == "true") {
        sourceSets.getByName("dev") {
            java.srcDir("src/screenAudit/kotlin")
            manifest.srcFile("src/screenAudit/AndroidManifest.xml")
        }
    }

    val keystorePropsFile = rootProject.file("keystore.properties")
    val keystoreProps = Properties().apply {
        if (keystorePropsFile.isFile) {
            keystorePropsFile.inputStream().use(::load)
        }
    }
    val hasReleaseKeystore = keystorePropsFile.isFile &&
        !keystoreProps.getProperty("storeFile").isNullOrBlank() &&
        file(keystoreProps.getProperty("storeFile")).isFile

    signingConfigs {
        if (hasReleaseKeystore) {
            create("release") {
                storeFile = file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro",
            )
            signingConfig = if (hasReleaseKeystore) {
                signingConfigs.getByName("release")
            } else {
                signingConfigs.getByName("debug")
            }
        }
    }

    splits {
        abi {
            isEnable = true
            reset()
            include("arm64-v8a", "armeabi-v7a")
            isUniversalApk = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
        isCoreLibraryDesugaringEnabled = true
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    testOptions {
        unitTests.isIncludeAndroidResources = true
        // SharedNotesTest reads it; without this a changed sample reuses the old pass.
        unitTests.all { it.inputs.file(rootProject.file("../tests/fixtures/editorNotes.json")) }
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(project(":data"))
    implementation("org.jsoup:jsoup:1.18.3")
    coreLibraryDesugaring(libs.desugar.jdk.libs)

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.appcompat)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.biometric)
    implementation(libs.androidx.work.runtime.ktx)
    implementation(libs.androidx.profileinstaller)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.foundation)
    implementation(libs.androidx.compose.material3)
    debugImplementation(libs.androidx.compose.ui.tooling)
    androidTestImplementation("androidx.recyclerview:recyclerview:1.3.2")
    androidTestImplementation("com.mohamedrejeb.richeditor:richeditor-compose:1.0.0-rc11")

    implementation(libs.kotlinx.coroutines.android)
    implementation(libs.kotlinx.serialization.json)

    testImplementation(libs.junit4)
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    testImplementation(libs.robolectric)
    testImplementation(libs.androidx.test.core.ktx)
}
