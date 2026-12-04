import java.util.Properties
import org.jetbrains.kotlin.gradle.dsl.JvmTarget

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Release signing. CI passes the values as environment variables (secrets of the "release" environment);
// on a PC they can go in keystore.properties (git-ignored). Without either, the release build is signed
// with the debug key: it can be installed, but it cannot update an APK signed with the real one.
val keystoreProperties = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

fun signingSetting(environment: String, property: String): String =
    System.getenv(environment)?.takeIf { it.isNotBlank() } ?: keystoreProperties.getProperty(property).orEmpty()

val releaseStoreFile = signingSetting("SIGNING_STORE_FILE", "storeFile")

// Supabase connection: environment variables (GitHub Actions secrets) first, then local.properties
// (git-ignored). Only the project URL and the *publishable* key belong here, never a secret key.
val localProperties = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

fun cloudSetting(name: String): String =
    (System.getenv(name)?.takeIf { it.isNotBlank() } ?: localProperties.getProperty(name).orEmpty()).trim()

android {
    namespace = "com.mibateria.app"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.mibateria.app"
        minSdk = 26
        targetSdk = 35
        // Android only installs an update whose versionCode is not lower than the installed one,
        // so CI passes a number that grows with every published build.
        versionCode = System.getenv("APP_VERSION_CODE")?.toIntOrNull() ?: 11
        versionName = "0.9.0"

        buildConfigField("String", "SUPABASE_URL", "\"${cloudSetting("SUPABASE_URL")}\"")
        buildConfigField("String", "SUPABASE_PUBLISHABLE_KEY", "\"${cloudSetting("SUPABASE_PUBLISHABLE_KEY")}\"")
    }

    signingConfigs {
        if (releaseStoreFile.isNotBlank()) {
            create("release") {
                storeFile = rootProject.file(releaseStoreFile)
                storePassword = signingSetting("SIGNING_STORE_PASSWORD", "storePassword")
                keyAlias = signingSetting("SIGNING_KEY_ALIAS", "keyAlias")
                keyPassword = signingSetting("SIGNING_KEY_PASSWORD", "keyPassword")
            }
        }
    }

    buildTypes {
        release {
            signingConfig = signingConfigs.findByName("release") ?: signingConfigs.getByName("debug")
            // Off until the app has been tried on real phones: shrinking can break things only at runtime.
            isMinifyEnabled = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

kotlin {
    compilerOptions {
        jvmTarget.set(JvmTarget.JVM_17)
    }
}

dependencies {
    implementation(project(":protocol"))

    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.activity.compose)
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)
    implementation(libs.kotlinx.coroutines.android)

    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.compose.ui)
    implementation(libs.androidx.compose.ui.tooling.preview)
    implementation(libs.androidx.compose.material3)
    debugImplementation(libs.androidx.compose.ui.tooling)

    implementation(platform(libs.supabase.bom))
    implementation(libs.supabase.auth)
    implementation(libs.supabase.postgrest)
    implementation(libs.supabase.realtime)
    implementation(libs.ktor.client.okhttp)
    implementation(libs.kotlinx.serialization.json)
    implementation(libs.zxing.core)
    implementation(libs.play.services.code.scanner)

    testImplementation(libs.junit)
}
