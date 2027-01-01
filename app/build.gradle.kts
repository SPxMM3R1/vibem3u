plugins {
    id("com.android.application")
}

android {
    namespace = "cl.streambox.tv"
    compileSdk = 37

    buildFeatures {
        buildConfig = true
    }

    val ciKeystorePath = System.getenv("VIBEM3U_KEYSTORE_PATH")
    val ciSigningConfig = if (!ciKeystorePath.isNullOrBlank()) {
        signingConfigs.create("github") {
            storeFile = file(ciKeystorePath)
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    } else {
        null
    }

    defaultConfig {
        applicationId = "cl.streambox.tv"
        // Android TV 10 (API 29) is the supported floor. Keeping the old
        // Android 6 floor forced compatibility branches that are no longer
        // relevant to the devices this app targets.
        minSdk = 29
        targetSdk = 36
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        versionCode = 342
        versionName = "0.7.24"
        buildConfigField("boolean", "ENABLE_APP_UPDATES", "true")
        // Client ID pÃºblico de la app OAuth de VibeM3U para el Device Flow de GitHub (papelera
        // desde la TV, 0.5.90). No es un secreto; CI puede reemplazarlo con la variable del repo.
        val githubDeviceClientId = (System.getenv("VIBEM3U_GITHUB_DEVICE_CLIENT_ID")
            ?: project.findProperty("githubDeviceClientId")?.toString()
            ?: "Ov23liJS3cyhfOtQyxLJ").trim().ifEmpty { "Ov23liJS3cyhfOtQyxLJ" }
        require(Regex("[A-Za-z0-9._-]{8,64}").matches(githubDeviceClientId)) {
            "Client ID de GitHub invÃ¡lido"
        }
        buildConfigField("String", "GITHUB_DEVICE_CLIENT_ID", "\"$githubDeviceClientId\"")
    }

    buildTypes {
        getByName("debug") {
            ciSigningConfig?.let { signingConfig = it }
        }

        create("experimental") {
            initWith(getByName("debug"))
            applicationIdSuffix = ".experimental"
            versionNameSuffix = "-experimental"
            matchingFallbacks += listOf("debug")
            buildConfigField("boolean", "ENABLE_APP_UPDATES", "false")
            ciSigningConfig?.let { signingConfig = it }
        }

        release {
            isMinifyEnabled = true
            isShrinkResources = true
            ciSigningConfig?.let { signingConfig = it }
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

    testOptions {
        unitTests.isIncludeAndroidResources = true
    }

    androidResources {
        // Los modelos ya vienen en gzip; volver a deflate en el APK solo agrega trabajo de
        // inflado en la primera carga de voz (el almacenamiento usa casi el mismo tamaño).
        noCompress += "gz"
    }
}

dependencies {
    implementation("androidx.core:core:1.19.1")
    implementation("com.caverock:androidsvg-aar:1.4")
    implementation("androidx.media3:media3-exoplayer:1.11.1")
    implementation("androidx.media3:media3-exoplayer-hls:1.11.1")
    implementation("androidx.media3:media3-exoplayer-dash:1.11.1")
    implementation("androidx.media3:media3-effect:1.11.1")
    implementation("androidx.media3:media3-datasource-okhttp:1.11.1")
    implementation("androidx.media3:media3-ui:1.11.1")
    implementation("com.squareup.okhttp3:okhttp:4.12.0")
    // QR de vinculaciÃ³n de Highfly Premium (solo el codificador, sin cÃ¡mara).
    implementation("com.google.zxing:core:3.5.3")
    // Instala el perfil de arranque (src/main/baseline-prof.txt) también en la APK que se
    // actualiza desde GitHub, sin Play Store: ART deja compilado lo que se usa al abrir y zapear.
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    testImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
    androidTestImplementation("androidx.test:core:1.7.0")
    androidTestImplementation("androidx.test:runner:1.7.0")
    androidTestImplementation("androidx.test.ext:junit:1.3.0")
    androidTestImplementation("com.squareup.okhttp3:mockwebserver:4.12.0")
}
