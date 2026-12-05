import java.io.File
import java.util.Properties

plugins {
    alias(libs.plugins.kotlin.multiplatform)
    alias(libs.plugins.android.application)
    alias(libs.plugins.compose.multiplatform)
    alias(libs.plugins.kotlin.compose)
    alias(libs.plugins.kotlin.serialization)
}

// Version de l'application, commune à Android et iOS : à augmenter à chaque publication.
val versionCodeFluxLite = 9
val versionNameFluxLite = "1.7.0"

/**
 * FluxLite pour Android ET iOS (Kotlin / Compose Multiplatform) :
 *  - commonMain : écrans, modèles, API du PC Flux, réglages (partagé) ;
 *  - androidMain : coque Android (service de veille, notifications, réseau OkHttp + relais) ;
 *  - iosMain : coque iOS (le réseau, les sons, le QR code… sont fournis par l'appli Swift d'iosApp).
 */
kotlin {
    androidTarget {
        compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
    }
    listOf(iosArm64(), iosSimulatorArm64()).forEach { cible ->
        cible.binaries.framework {
            baseName = "FluxLiteKit"
            isStatic = true
        }
    }
    sourceSets {
        commonMain.dependencies {
            implementation(compose.runtime)
            implementation(compose.foundation)
            implementation(compose.material3)
            implementation(compose.ui)
            implementation(compose.animation)
            implementation(compose.components.resources)
            implementation(libs.lifecycle.viewmodel.kmp)
            implementation(libs.lifecycle.runtime.kmp)
            implementation(libs.datastore.core.kmp)
            implementation(libs.kotlinx.serialization)
            implementation(libs.kotlinx.coroutines.core)
            implementation(libs.kotlinx.datetime)
        }
        androidMain.dependencies {
            implementation(libs.androidx.core.ktx)
            implementation(libs.androidx.activity.compose)
            implementation(libs.androidx.lifecycle.process)
            implementation(libs.androidx.datastore)
            implementation(compose.preview)
            implementation(libs.okhttp)
            implementation(libs.kotlinx.coroutines)
            implementation(libs.code.scanner)
        }
        iosMain.dependencies {
            implementation("com.squareup.okio:okio:3.9.1")
        }
        commonTest.dependencies {
            implementation(kotlin("test"))
        }
    }
}

// Signature de publication : créez « keystore.properties » à la racine du projet (voir LISEZMOI.md).
// La MÊME clé de signature doit servir pour toutes les versions, sinon Android refuse la mise à jour.
val signature = Properties().apply {
    val f = rootProject.file("keystore.properties")
    if (f.exists()) f.inputStream().use { load(it) }
    // Publication automatique (GitHub Actions) : la clé arrive par variables d'environnement.
    System.getenv("FLUXLITE_KEYSTORE")?.let { chemin ->
        setProperty("storeFile", chemin)
        setProperty("storePassword", System.getenv("FLUXLITE_KEYSTORE_PASSWORD") ?: "")
        setProperty("keyAlias", System.getenv("FLUXLITE_KEY_ALIAS") ?: "fluxlite")
        setProperty("keyPassword", System.getenv("FLUXLITE_KEYSTORE_PASSWORD") ?: "")
    }
}

android {
    namespace = "com.daoakashi.fluxlite"
    // Relais.java et PontWs.java (réseau Android, testés aussi hors d'Android)
    sourceSets["main"].java.srcDirs("src/androidMain/java")
    compileSdk = 36

    defaultConfig {
        applicationId = "com.daoakashi.fluxlite"
        minSdk = 26
        targetSdk = 36
        // À chaque nouvelle version publiée : augmenter versionCode (entier) ET versionName.
        versionCode = versionCodeFluxLite
        versionName = versionNameFluxLite
        // Site officiel (GitHub Pages) : l'application y vérifie ses mises à jour.
        // Si le site change d'adresse, modifiez ces deux lignes puis publiez une nouvelle version.
        buildConfigField("String", "SITE_URL", "\"https://daoakashi.github.io/flux-web\"")
        buildConfigField("String", "UPDATE_URL", "\"https://daoakashi.github.io/flux-web/fluxlite/version.json\"")
    }

    signingConfigs {
        if (signature.isNotEmpty()) {
            create("publication") {
                val chemin = signature.getProperty("storeFile")
                storeFile = File(chemin).let { if (it.isAbsolute) it else rootProject.file(chemin) }
                storePassword = signature.getProperty("storePassword")
                keyAlias = signature.getProperty("keyAlias")
                keyPassword = signature.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            // Réduction du code désactivée : compilation plus sûre (l'APK reste léger, ~10 Mo).
            isMinifyEnabled = false
            isShrinkResources = false
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            if (signature.isNotEmpty()) signingConfig = signingConfigs.getByName("publication")
        }
        debug {
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
        }
    }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    buildFeatures {
        compose = true
        buildConfig = true
    }
    packaging {
        resources.excludes += "/META-INF/{AL2.0,LGPL2.1}"
    }
}

dependencies {
    debugImplementation(compose.uiTooling)
}
