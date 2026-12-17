plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.example.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.custom.codesnap"
        minSdk = 24
        targetSdk = 34
        versionCode = 1
        versionName = "1.0"
        ndk {
            abiFilters += "arm64-v8a"
        }
    }

    buildFeatures {
        compose = true
    }

    composeOptions {
        kotlinCompilerExtensionVersion = "1.5.8"
    }

    signingConfigs {
        create("ciFixed") {
            val envKs = System.getenv("CI_KEYSTORE_PATH")
            if (!envKs.isNullOrBlank() && file(envKs).exists() && file(envKs).length() > 0) {
                storeFile = file(envKs)
                storePassword = System.getenv("APP_KEYSTORE_PASSWORD")
                keyAlias = System.getenv("APP_KEY_ALIAS")
                keyPassword = System.getenv("APP_KEY_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            val envKs = System.getenv("CI_KEYSTORE_PATH")
            if (!envKs.isNullOrBlank() && file(envKs).exists() && file(envKs).length() > 0) {
                signingConfig = signingConfigs.getByName("ciFixed")
            }
        }
        release {
            isMinifyEnabled = false
            val envKs = System.getenv("CI_KEYSTORE_PATH")
            if (!envKs.isNullOrBlank() && file(envKs).exists() && file(envKs).length() > 0) {
                signingConfig = signingConfigs.getByName("ciFixed")
            }
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
    }
}

base {
    archivesName.set("CodeSnapPro-v1.0")
}

dependencies {
    implementation("androidx.core:core-ktx:1.12.0")
    implementation("androidx.appcompat:appcompat:1.6.1")
    implementation("com.google.android.material:material:1.11.0")
    implementation("androidx.activity:activity-compose:1.8.2")
    implementation(platform("androidx.compose:compose-bom:2024.02.00"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.7.3")
}
