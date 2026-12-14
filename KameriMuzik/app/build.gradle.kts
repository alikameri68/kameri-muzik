plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Sürüm numarası GitHub Actions'taki çalıştırma sayısından gelir; her yeni APK
// bir öncekinin üstüne güncelleme olarak kurulabilir.
val buildNumber = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()

android {
    namespace = "com.kameri.muzik"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.kameri.muzik"
        minSdk = 26
        targetSdk = 35
        versionCode = 300 + buildNumber
        versionName = "3.1.$buildNumber"
    }

    // Her derleme aynı anahtarla imzalanırsa yeni APK eskisini silmeden kurulur.
    // Anahtar depoya konmaz (depo herkese açık): GitHub Actions'ta KAMERI_KEYSTORE_BASE64
    // sırrından, bilgisayarda ise yerel keystore/kameri.jks dosyasından okunur.
    // İkisi de yoksa Android'in varsayılan hata ayıklama anahtarı kullanılır.
    val storePath = System.getenv("KAMERI_KEYSTORE_FILE").takeUnless { it.isNullOrBlank() }
        ?: rootProject.file("keystore/kameri.jks").takeIf { it.exists() }?.path
    val kameriSigning = storePath?.let { path ->
        signingConfigs.create("kameri") {
            storeFile = file(path)
            storePassword = System.getenv("KAMERI_KEYSTORE_PASSWORD").takeUnless { it.isNullOrBlank() } ?: "kamerimuzik"
            keyAlias = System.getenv("KAMERI_KEY_ALIAS").takeUnless { it.isNullOrBlank() } ?: "kameri"
            keyPassword = System.getenv("KAMERI_KEY_PASSWORD").takeUnless { it.isNullOrBlank() } ?: "kamerimuzik"
        }
    } ?: signingConfigs.getByName("debug")

    buildTypes {
        debug {
            signingConfig = kameriSigning
        }
        release {
            isMinifyEnabled = false
            signingConfig = kameriSigning
        }
    }

    lint {
        checkReleaseBuilds = false
        abortOnError = false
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
    }
}

dependencies {
    val media3 = "1.5.1"

    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.foundation:foundation")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-extended")

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:2.8.7")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")

    implementation("androidx.media3:media3-exoplayer:$media3")
    implementation("androidx.media3:media3-session:$media3")
    implementation("androidx.media3:media3-exoplayer-hls:$media3")
    implementation("androidx.media3:media3-ui:$media3")
    implementation("com.google.guava:guava:33.3.1-android")

    implementation("io.coil-kt:coil-compose:2.7.0")
    implementation("io.coil-kt:coil-video:2.7.0")
    implementation("androidx.palette:palette-ktx:1.0.0")
}
