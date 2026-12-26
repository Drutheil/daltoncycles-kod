plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}
android {
    namespace = "com.daltoncycles.interkom"
    compileSdk = if (project.hasProperty("play")) 36 else 35
    defaultConfig {
        applicationId = "com.daltoncycles.interkom"
        minSdk = 26
        targetSdk = if (project.hasProperty("play")) 36 else 34
        versionCode = 91
        versionName = "2.73"
        // Google Maps anahtari: ortam degiskeni, -PMAPS_KEY ya da depodaki maps.key dosyasi. Yoksa eski harita (MapLibre) kullanilir.
        val haritaAnahtari = (System.getenv("MAPS_KEY") ?: (project.findProperty("MAPS_KEY") as String?)
            ?: file("maps.key").takeIf { it.exists() }?.readText()).orEmpty().trim()
        manifestPlaceholders["MAPS_KEY"] = haritaAnahtari
        buildConfigField("boolean", "GOOGLE_HARITA", (haritaAnahtari.isNotEmpty()).toString())
        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        // Telefona dagitilan surumde sadece telefon islemcileri: dosya yarisina iner.
        if (project.hasProperty("dagitim")) {
            ndk { abiFilters += listOf("arm64-v8a", "armeabi-v7a") }
        }
    }
    // Sabit imza: yeni surum eskisinin ustune kurulabilsin.
    signingConfigs {
        // Gercek imza anahtari depoda sifreli (imza.enc); CI'da gizli sifreyle acilir. Yoksa varsayilan deneme imzasi.
        getByName("debug") { if (file("test.keystore").exists()) storeFile = file("test.keystore") }
    }
    buildTypes {
        // Google Play surumu: kendi kendini guncelleme ve kurulum izni yok (src/play altinda), hedef surum 36.
        create("play") {
            initWith(getByName("release"))
            matchingFallbacks += listOf("release")
            signingConfig = signingConfigs.getByName("debug")
        }
        // Telefona dagitilan surum hata ayiklanamaz: USB ile baglanan biri uygulama verilerini (davet, yonetici anahtari) okuyamasin.
        getByName("debug") { if (project.hasProperty("dagitim")) isDebuggable = false }
    }
    buildFeatures { buildConfig = true }
    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }
    kotlinOptions { jvmTarget = "17" }
}
dependencies {
    implementation("androidx.car.app:app:1.4.0")
    implementation("androidx.media:media:1.7.0")
    implementation("org.maplibre.gl:android-sdk:11.8.0")
    implementation("com.google.android.gms:play-services-maps:19.0.0")
    implementation("com.google.android.play:app-update:2.1.0")
    implementation("io.livekit:livekit-android:2.31.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:2.8.7")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    androidTestImplementation("androidx.test:runner:1.6.2")
    androidTestImplementation("androidx.test:rules:1.6.1")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.3.0")
}
