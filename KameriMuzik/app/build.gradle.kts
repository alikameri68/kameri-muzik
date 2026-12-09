plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
}

// Sürüm numarası GitHub Actions'taki çalıştırma sayısından gelir; her yeni APK
// bir öncekinin üstüne güncelleme olarak kurulabilir. 2.x sürümleri 1.1.x'in üstündedir.
val buildNumber = (System.getenv("GITHUB_RUN_NUMBER") ?: "1").toInt()

android {
    namespace = "com.kameri.muzik"
    compileSdk = 36

    defaultConfig {
        applicationId = "com.kameri.muzik"
        minSdk = 24
        targetSdk = 36
        versionCode = 200 + buildNumber
        versionName = "2.4.$buildNumber"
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
}

dependencies {
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-ktx:1.9.3")
    implementation("androidx.webkit:webkit:1.12.1")
    implementation("androidx.media:media:1.7.0")
}
