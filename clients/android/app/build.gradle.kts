import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

android {
    namespace = "com.ninemroom.app"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.ninemroom.remastered"
        minSdk = 26
        targetSdk = 35
        versionCode = 17
        versionName = "2.0.0"
    }

    signingConfigs {
        create("remastered") {
            val localPropsFile = rootProject.file("../../.tools/signing/signing.properties")
            val localProps = Properties().apply {
                if (localPropsFile.exists()) {
                    localPropsFile.inputStream().use { load(it) }
                }
            }
            val envPath = System.getenv("SIGNING_KEYSTORE_PATH")
            val localKeystore = rootProject.file("../../.tools/signing/remastered-release.jks")
            storeFile = when {
                !envPath.isNullOrBlank() -> file(envPath)
                localKeystore.exists() -> localKeystore
                else -> file("debug.keystore")
            }
            storePassword = System.getenv("SIGNING_STORE_PASS")?.takeIf { it.isNotBlank() }
                ?: localProps.getProperty("storePassword")?.takeIf { it.isNotBlank() }
                ?: "android"
            keyAlias = System.getenv("SIGNING_KEY_ALIAS")?.takeIf { it.isNotBlank() }
                ?: localProps.getProperty("keyAlias")?.takeIf { it.isNotBlank() }
                ?: "androiddebugkey"
            keyPassword = System.getenv("SIGNING_KEY_PASS")?.takeIf { it.isNotBlank() }
                ?: localProps.getProperty("keyPassword")?.takeIf { it.isNotBlank() }
                ?: "android"
        }
    }

    buildTypes {
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            signingConfig = signingConfigs.getByName("remastered")
        }
        release {
            signingConfig = signingConfigs.getByName("remastered")
        }
    }

    buildFeatures {
        compose = true
    }

    sourceSets {
        getByName("main") {
            assets.srcDirs("src/main/assets", "../../../shared/app-catalog")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2025.04.01"))
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.10.1")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.9.0")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.9.0")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.navigation:navigation-compose:2.8.9")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    implementation(files("libs/reorderable-android-3.1.0.aar"))

    debugImplementation("androidx.compose.ui:ui-tooling")
    testImplementation("junit:junit:4.13.2")
}
