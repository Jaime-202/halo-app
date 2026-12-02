import java.util.Properties

plugins {
    alias(libs.plugins.android.application)
    alias(libs.plugins.kotlin.android)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.ksp)
    alias(libs.plugins.hilt)
    alias(libs.plugins.kotlin.serialization)
}

// ─── Leer la API key de local.properties (nunca en código fuente) ─────────────
val localProps = Properties().apply {
    val f = rootProject.file("local.properties")
    if (f.exists()) load(f.inputStream())
}

android {
    namespace = "com.lifedashboard"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.lifedashboard"
        minSdk = 28          // Health Connect requiere API 28+
        targetSdk = 35
        versionCode = 15
        versionName = "2.11.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"

        // La clave se inyecta en BuildConfig en tiempo de compilación
        buildConfigField(
            "String",
            "GEMINI_API_KEY",
            "\"${localProps.getProperty("GEMINI_API_KEY", "")}\""
        )
    }


    // Firma de la versión final: datos en local.properties (no se sube a GitHub).
    //   halo.keystore=/ruta/halo-release.jks
    //   halo.keystore.password=…   halo.key.alias=halo   halo.key.password=…
    val localProps = Properties().apply {
        val f = rootProject.file("local.properties")
        if (f.exists()) f.inputStream().use { load(it) }
    }
    val keystorePath = localProps.getProperty("halo.keystore")
    signingConfigs {
        if (keystorePath != null && file(keystorePath).exists()) {
            create("release") {
                storeFile = file(keystorePath)
                storePassword = localProps.getProperty("halo.keystore.password")
                keyAlias = localProps.getProperty("halo.key.alias")
                keyPassword = localProps.getProperty("halo.key.password")
            }
        }
    }

    buildTypes {
        release {
            signingConfigs.findByName("release")?.let { signingConfig = it }
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isDebuggable = true
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    // Los esquemas exportados se ven en las pruebas (solo en la versión de depuración)
    sourceSets.getByName("debug").assets.srcDir("$projectDir/schemas")

    testOptions {
        unitTests.isIncludeAndroidResources = true
        unitTests.isReturnDefaultValues = true
        // Robolectric: usar Android 13 (sus imágenes de sistema se descargan sin límites)
        unitTests.all {
            it.systemProperty("robolectric.enabledSdks", "33")
            // Las pruebas de pantallas (Robolectric) necesitan más memoria que los 512 MB por defecto
            it.maxHeapSize = "2g"
            // Si una prueba falla, que el motivo completo salga en el registro (también en GitHub)
            it.testLogging {
                events("failed")
                exceptionFormat = org.gradle.api.tasks.testing.logging.TestExceptionFormat.FULL
                showStandardStreams = false
            }
        }
    }

    kotlinOptions {
        jvmTarget = "17"
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
    }
}

ksp {
    // Esquemas de la base de datos por versión (se guardan en git para probar migraciones)
    arg("room.schemaLocation", "$projectDir/schemas")
}

dependencies {
    // ─── Core Android ───────────────────────────────────────────────
    implementation(libs.androidx.core.ktx)
    implementation(libs.androidx.lifecycle.runtime.ktx)
    implementation(libs.androidx.activity.compose)
    implementation("com.google.android.material:material:1.12.0")

    // ─── Jetpack Compose ────────────────────────────────────────────
    implementation(platform(libs.androidx.compose.bom))
    implementation(libs.androidx.ui)
    implementation(libs.androidx.ui.graphics)
    implementation(libs.androidx.ui.tooling.preview)
    implementation(libs.androidx.material3)
    implementation(libs.androidx.material.icons.extended)

    // ─── Navigation Compose ─────────────────────────────────────────
    implementation(libs.androidx.navigation.compose)

    // ─── Lifecycle & ViewModel ──────────────────────────────────────
    implementation(libs.androidx.lifecycle.viewmodel.compose)
    implementation(libs.androidx.lifecycle.runtime.compose)

    // ─── Hilt (DI) ──────────────────────────────────────────────────
    implementation(libs.hilt.android)
    ksp(libs.hilt.compiler)
    implementation(libs.androidx.hilt.navigation.compose)
    implementation(libs.androidx.hilt.work)
    ksp(libs.androidx.hilt.compiler)

    // ─── Room (Local DB) ────────────────────────────────────────────
    implementation(libs.androidx.room.runtime)
    implementation(libs.androidx.room.ktx)
    ksp(libs.androidx.room.compiler)
    testImplementation("androidx.room:room-testing:2.6.1")

    // ─── WorkManager ────────────────────────────────────────────────
    implementation(libs.androidx.work.runtime.ktx)

    // ─── Health Connect ─────────────────────────────────────────────
    implementation(libs.androidx.health.connect.client)

    // ─── Jetpack Glance (Widget) ─────────────────────────────────────
    implementation(libs.androidx.glance.appwidget)
    implementation(libs.androidx.glance.material3)

    // ─── DataStore (Preferencias) ────────────────────────────────────
    implementation(libs.androidx.datastore.preferences)

    // ─── Gemini AI SDK ───────────────────────────────────────────────
    implementation(libs.generativeai)

    // ─── Kotlin Coroutines ──────────────────────────────────────────
    implementation(libs.kotlinx.coroutines.android)

    // ─── Kotlin Serialization ───────────────────────────────────────
    implementation(libs.kotlinx.serialization.json)

    // ─── Splash Screen ──────────────────────────────────────────────
    implementation(libs.androidx.core.splashscreen)
    // Instala el perfil de arranque (baseline-prof.txt) también fuera de Google Play
    implementation("androidx.profileinstaller:profileinstaller:1.4.1")

    // ─── Accompanist (permisos runtime) ─────────────────────────────
    implementation(libs.accompanist.permissions)

    // ─── DocumentFile (SAF / Symmetry Sync) ─────────────────────────
    implementation("androidx.documentfile:documentfile:1.0.1")

    // ─── Coil (Carga y renderizado de fotos de alimentos) ─────────────
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("androidx.exifinterface:exifinterface:1.3.7")
    implementation("androidx.biometric:biometric:1.1.0")
    implementation("androidx.fragment:fragment-ktx:1.5.1")

    // ─── Google Code Scanner (Escáner de código de barras nativo) ────
    implementation("com.google.android.gms:play-services-code-scanner:16.1.0")
    // Lectura de etiquetas nutricionales (OCR en el dispositivo, vía Google Play Services)
    implementation("com.google.android.gms:play-services-mlkit-text-recognition:19.0.1")

    // ─── Testing ────────────────────────────────────────────────────
    testImplementation(libs.junit)
    testImplementation(libs.kotlinx.coroutines.test)
    testImplementation(libs.mockk)
    // Pruebas de la app completa en la JVM (Robolectric + Compose)
    testImplementation("org.robolectric:robolectric:4.10.3")
    testImplementation(platform(libs.androidx.compose.bom))
    testImplementation(libs.androidx.ui.test.junit4)
    testImplementation("androidx.test:core-ktx:1.6.1")
    testImplementation("androidx.work:work-testing:2.10.0")
    androidTestImplementation(libs.androidx.junit)
    androidTestImplementation(libs.androidx.espresso.core)
    androidTestImplementation(platform(libs.androidx.compose.bom))
    androidTestImplementation(libs.androidx.ui.test.junit4)
    debugImplementation(libs.androidx.ui.tooling)
    debugImplementation(libs.androidx.ui.test.manifest)
}
