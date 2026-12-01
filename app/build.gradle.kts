plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Numero progressivo della build su GitHub: diventa il numero di versione
val numeroBuild = System.getenv("GITHUB_RUN_NUMBER")?.toIntOrNull() ?: 0
fun env(nome: String) = System.getenv(nome) ?: ""

android {
    namespace = "com.andrea2bit.tally"
    compileSdk = 34

    defaultConfig {
        applicationId = "com.andrea2bit.tally"
        minSdk = 26
        targetSdk = 34
        versionCode = 100 + numeroBuild
        versionName = "1.$numeroBuild"

        // Valori inseriti da GitHub durante la compilazione
        buildConfigField("String", "TMDB_TOKEN", "\"${env("TMDB_TOKEN")}\"")
        buildConfigField("String", "GOOGLE_BOOKS_KEY", "\"${env("GOOGLE_BOOKS_KEY")}\"")
        buildConfigField("String", "PAYPAL_ME", "\"${env("PAYPAL_ME")}\"")
        buildConfigField("String", "GITHUB_REPO", "\"${env("GITHUB_REPOSITORY")}\"")
        buildConfigField("int", "NUMERO_BUILD", "$numeroBuild")
        // Aggiornamenti da GitHub: da disattivare nella versione per il Play Store
        buildConfigField("boolean", "AGGIORNAMENTI_INTERNI", "true")
    }

    // Firma fissa per le build di prova: così l'app si aggiorna senza perdere i dati.
    // (Per il Play Store useremo una chiave diversa e privata.)
    signingConfigs {
        getByName("debug") {
            storeFile = file("debug.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = false
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions {
        jvmTarget = "17"
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.09.00")
    implementation(composeBom)
    implementation("androidx.core:core-ktx:1.13.1")
    implementation("androidx.activity:activity-compose:1.9.2")
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.8.1")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("androidx.work:work-runtime-ktx:2.9.1")
}
