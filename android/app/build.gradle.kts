plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "id.piringku.app"
    compileSdk = 34

    defaultConfig {
        applicationId = "id.piringku.app"
        minSdk = 26
        targetSdk = 34
        versionCode = 3
        versionName = "1.2"
    }

    // Tanda tangan tetap: aktif hanya bila env keystore terisi (di GitHub Actions
    // dari secrets). Tanpa env, perilaku lama: kunci debug sementara Gradle.
    val keystorePath = System.getenv("PIRINGKU_KEYSTORE")
    val keystorePassword = System.getenv("PIRINGKU_KEYSTORE_PASSWORD")
    val keyAliasEnv = System.getenv("PIRINGKU_KEY_ALIAS")
    val keyPassword = System.getenv("PIRINGKU_KEY_PASSWORD")
    val tandaTanganTetap = !keystorePath.isNullOrBlank() &&
        !keystorePassword.isNullOrBlank() &&
        !keyAliasEnv.isNullOrBlank() &&
        !keyPassword.isNullOrBlank()

    signingConfigs {
        if (tandaTanganTetap) {
            create("tetap") {
                storeFile = file(keystorePath)
                storePassword = keystorePassword
                keyAlias = keyAliasEnv
                this.keyPassword = keyPassword
                storeType = "PKCS12"
            }
        }
    }

    buildTypes {
        debug {
            if (tandaTanganTetap) signingConfig = signingConfigs.getByName("tetap")
        }
        release {
            isMinifyEnabled = false
            if (tandaTanganTetap) signingConfig = signingConfigs.getByName("tetap")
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

dependencies {
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    implementation("androidx.work:work-runtime-ktx:2.9.0")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    // Barcode opsional; model ikut di APK (bundled) supaya jalan offline.
    implementation("com.google.mlkit:barcode-scanning:17.3.0")
}
