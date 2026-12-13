plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "com.pastelsudoku.oyun"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.pastelsudoku.oyun"
        minSdk = 33          // Android 13 ve üzeri
        targetSdk = 35
        versionCode = 2
        versionName = "1.1"
    }

    buildTypes {
        release {
            isMinifyEnabled = false
            // Kişisel kurulum için: release APK hata ayıklama anahtarıyla imzalanır,
            // böylece doğrudan telefona yüklenebilir.
            signingConfig = signingConfigs.getByName("debug")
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

// Ek kütüphane yok: oyun yalnızca Android'in kendi çizim araçlarını kullanır.
