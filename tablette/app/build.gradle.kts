plugins {
    id("com.android.application")
    kotlin("android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("app.cash.paparazzi")  // captures d'écran des maquettes, sans tablette : gradle :app:recordPaparazziDebug
}

android {
    namespace = "fr.ridesight.tablette"
    compileSdk = 35
    defaultConfig {
        applicationId = "fr.ridesight.tablette"
        minSdk = 29          // Android 10 ou plus (cahier des charges)
        targetSdk = 35
        versionCode = 12
        versionName = "0.3.9-prototype"
        // Tablettes ARM uniquement : la carte embarque du code natif, inutile de livrer les autres processeurs.
        ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
    }
    // Clé de la version d'essai gardée dans le dépôt : chaque machine de compilation signe pareil, sinon la
    // tablette refuse la mise à jour (« application non installée »). Clé de débogage standard, sans valeur.
    signingConfigs {
        getByName("debug") {
            storeFile = file("signature-essai.keystore")
            storePassword = "android"
            keyAlias = "androiddebugkey"
            keyPassword = "android"
        }
    }
    buildTypes {
        debug {
            // Le mode simulation (trajet rejoué) n'existe que dans la version d'essai.
            buildConfigField("boolean", "SIMULATION", "true")
        }
        release {
            buildConfigField("boolean", "SIMULATION", "false")
            isMinifyEnabled = false
        }
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
    sourceSets["main"].assets.srcDir(layout.buildDirectory.dir("generated/contours"))
}

// Les contours des départements viennent du dépôt (scripts/contours.json), comme pour la règle Python.
val copierContours by tasks.registering(Copy::class) {
    from(rootProject.file("../scripts/contours.json"))
    into(layout.buildDirectory.dir("generated/contours"))
}
tasks.named("preBuild") { dependsOn(copierContours) }

dependencies {
    implementation(project(":regles"))
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("org.maplibre.gl:android-sdk:11.13.5")  // carte vectorielle hors connexion (PMTiles)
}
