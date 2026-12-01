import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// api_id / api_hash di Telegram: da local.properties (mai nel repository).
val local = Properties().apply {
    rootProject.file("local.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}
val apiId = local.getProperty("telegram.apiId", "").ifBlank { "0" }
val apiHash = local.getProperty("telegram.apiHash", "")

// Firma di rilascio: valori da keystore.properties (storeFile, storePassword, keyAlias, keyPassword), mai nel repository.
// Senza quel file la build di rilascio è firmata con la chiave di debug: va bene per provarla, non per lo store.
val keystoreProps = Properties().apply {
    rootProject.file("keystore.properties").takeIf { it.exists() }?.inputStream()?.use { load(it) }
}

// TDLib compilata da tools/build-tdlib.sh: Client.java + TdApi.java e libtdjni.so.
val tdlib = rootProject.file("tdlib")

android {
    namespace = "app.paperchat"
    compileSdk = 35
    // Same NDK as :calls, so the native libraries are stripped of debug symbols when packaged.
    ndkVersion = "30.0.16248370"

    defaultConfig {
        applicationId = "app.paperchat"
        minSdk = 29
        targetSdk = 35
        versionCode = 11
        versionName = "1.0.0"
        buildConfigField("int", "TELEGRAM_API_ID", apiId)
        buildConfigField("String", "TELEGRAM_API_HASH", "\"$apiHash\"")
        ndk { abiFilters += "arm64-v8a" }
    }

    buildFeatures { buildConfig = true }

    signingConfigs {
        if (keystoreProps.isNotEmpty()) {
            create("release") {
                storeFile = rootProject.file(keystoreProps.getProperty("storeFile"))
                storePassword = keystoreProps.getProperty("storePassword")
                keyAlias = keystoreProps.getProperty("keyAlias")
                keyPassword = keystoreProps.getProperty("keyPassword")
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            signingConfig = if (keystoreProps.isNotEmpty()) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
        }
    }

    // TdApi.java / Client.java are compiled in the :calls module (the call engine reads TdApi objects).
    sourceSets["main"].jniLibs.srcDir(File(tdlib, "libs"))

    testOptions { unitTests.isIncludeAndroidResources = true }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
}

kotlin {
    compilerOptions { jvmTarget.set(org.jetbrains.kotlin.gradle.dsl.JvmTarget.JVM_17) }
}

dependencies {
    implementation(project(":paperkit"))
    implementation(project(":calls"))
    // Sticker animati di Telegram (.tgs = Lottie compresso): l'unica libreria indispensabile.
    implementation("com.airbnb.android:lottie:6.6.2")
    // FileProvider: per passare foto e file alla fotocamera e alle altre app.
    implementation("androidx.core:core:1.13.1")
    // Richiesta da TdApi.java (@IntDef sui costruttori).
    implementation("androidx.annotation:annotation:1.6.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.robolectric:robolectric:4.18.1")
}
