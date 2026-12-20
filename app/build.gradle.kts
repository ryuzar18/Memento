plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.ishar.memento"
    compileSdk = 34

    // Kunci tanda tangan tetap (app/memento.keystore). Wajib sama di setiap build
    // supaya versi baru bisa menimpa versi lama tanpa install ulang. Jangan dihapus.
    signingConfigs {
        create("memento") {
            storeFile = file("memento.keystore")
            storeType = "pkcs12"
            storePassword = "memento-sign-2026"
            keyAlias = "memento"
            keyPassword = "memento-sign-2026"
        }
    }

    defaultConfig {
        applicationId = "com.ishar.memento"
        minSdk = 26
        targetSdk = 34
        versionCode = 5
        versionName = "1.0.4"
    }
    buildTypes {
        getByName("debug") { signingConfig = signingConfigs.getByName("memento") }
        getByName("release") {
            isMinifyEnabled = false
            signingConfig = signingConfigs.getByName("memento")
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}

// Sengaja tanpa dependencies: tidak ada library pihak ketiga, tidak ada AndroidX.
