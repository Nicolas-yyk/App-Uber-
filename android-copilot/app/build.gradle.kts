plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "br.com.rotalucro.copiloto"
    compileSdk = 35

    defaultConfig {
        applicationId = "br.com.rotalucro.copiloto"
        minSdk = 26
        targetSdk = 35
        versionCode = 13
        versionName = "2.3.0"
    }

    val keystorePath = System.getenv("SIGNING_KEYSTORE_PATH")
    val keystorePassword = System.getenv("SIGNING_KEYSTORE_PASSWORD")
    val keyAliasEnv = System.getenv("SIGNING_KEY_ALIAS")
    val keyPasswordEnv = System.getenv("SIGNING_KEY_PASSWORD")
    val hasFixedSigning = !keystorePath.isNullOrBlank() &&
        file(keystorePath).exists() &&
        !keystorePassword.isNullOrBlank() &&
        !keyAliasEnv.isNullOrBlank() &&
        !keyPasswordEnv.isNullOrBlank()

    signingConfigs {
        if (hasFixedSigning) {
            create("fixedUpdate") {
                storeFile = file(keystorePath!!)
                storePassword = keystorePassword
                keyAlias = keyAliasEnv
                keyPassword = keyPasswordEnv
            }
        }
    }

    buildTypes {
        debug {
            if (hasFixedSigning) {
                signingConfig = signingConfigs.getByName("fixedUpdate")
            }
        }
        release {
            if (hasFixedSigning) {
                signingConfig = signingConfigs.getByName("fixedUpdate")
            }
            isMinifyEnabled = false
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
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
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("com.google.android.material:material:1.12.0")
    // OCR local offline (bundled Latin model) para ler cards da Uber e 99 sem popup de gravação
    implementation("com.google.mlkit:text-recognition:16.0.1")
    testImplementation("junit:junit:4.13.2")
}
