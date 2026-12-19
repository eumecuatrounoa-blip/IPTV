plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

android {
    namespace = "es.iptv.reproductor"
    compileSdk = 34

    defaultConfig {
        applicationId = "es.iptv.reproductor"
        minSdk = 22
        targetSdk = 34
        // En GitHub, cada compilación sube el número de versión (para el aviso de actualización).
        val numero = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()
        versionCode = numero
        versionName = "1.$numero"
        buildConfigField("String", "REPO_GITHUB", "\"" + (System.getenv("GITHUB_REPOSITORY") ?: "") + "\"")
    }

    buildFeatures {
        buildConfig = true
    }

    // Firma fija: el archivo y la contraseña llegan desde los "secrets" de GitHub.
    // Así cada APK nueva se instala encima de la anterior sin perder datos.
    val firma = file("firma.jks")
    signingConfigs {
        create("fija") {
            if (firma.exists()) {
                storeFile = firma
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                keyAlias = "app"
                keyPassword = System.getenv("KEYSTORE_PASSWORD")
            }
        }
    }

    buildTypes {
        debug {
            if (firma.exists()) signingConfig = signingConfigs.getByName("fija")
        }
        release {
            // Versión optimizada: código reducido y sin depuración (más rápida, sobre todo en Fire TV, y más pequeña).
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (firma.exists()) signingConfigs.getByName("fija") else signingConfigs.getByName("debug")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    lint {
        abortOnError = false
    }
}

dependencies {
    implementation("androidx.appcompat:appcompat:1.7.0")
    implementation("androidx.recyclerview:recyclerview:1.3.2")
    implementation("androidx.media3:media3-exoplayer:1.4.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.4.1")
    implementation("androidx.media3:media3-ui:1.4.1")
    implementation("io.coil-kt:coil:2.6.0")
}
