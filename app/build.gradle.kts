import java.util.zip.GZIPInputStream

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
}

// Номерът на версията идва от GitHub Actions (-PbuildNumber=N). Локално е 1.
val buildNumber = (project.findProperty("buildNumber") as String?)?.toIntOrNull() ?: 1
val keystore: String? = System.getenv("KEYSTORE_FILE")

// Кога е направено вграденото разписание (от tools/gtfs2pack.py). Приложението сваля по-ново от GitHub Releases.
val dataGenerated: String = run {
    val f = file("src/main/assets/bebus-data.json.gz")
    if (!f.exists()) "" else GZIPInputStream(f.inputStream()).bufferedReader().use { r ->
        val head = CharArray(400).let { buf: CharArray -> String(buf, 0, r.read(buf).coerceAtLeast(0)) }
        Regex("\"generated\":\"([^\"]+)\"").find(head)?.groupValues?.get(1) ?: ""
    }
}

android {
    namespace = "bg.be.bus"
    compileSdk = 36

    defaultConfig {
        applicationId = "bg.be.bus"
        minSdk = 26
        targetSdk = 36
        versionCode = buildNumber
        versionName = "1.0.$buildNumber"
        buildConfigField("String", "DATA_GENERATED", "\"$dataGenerated\"")
    }

    signingConfigs {
        create("release") {
            if (keystore != null) {
                storeFile = file(keystore)
                storePassword = System.getenv("KEYSTORE_PASSWORD")
                // Псевдонимът не е тайна: ако секретът KEY_ALIAS липсва, се ползва bebus.
                keyAlias = System.getenv("KEY_ALIAS")?.ifBlank { null } ?: "bebus"
                keyPassword = System.getenv("KEY_PASSWORD")
            }
        }
    }
    buildTypes {
        release {
            // R8: смалява и обфускира кода и маха неизползваните ресурси (изискване на Play за DEX).
            isMinifyEnabled = true
            isShrinkResources = true
            proguardFiles(getDefaultProguardFile("proguard-android-optimize.txt"), "proguard-rules.pro")
            // Без ключа от GitHub секретите се подписва с debug ключ (само за локални проби).
            signingConfig = if (keystore != null) signingConfigs.getByName("release") else signingConfigs.getByName("debug")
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
    testOptions {
        unitTests.all { it.testLogging { showStandardStreams = true; events("failed") } }
    }
    androidResources {
        // Файлът е вече компресиран (gzip).
        noCompress += "gz"
    }
}

dependencies {
    implementation(platform("androidx.compose:compose-bom:2024.12.01"))
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material:material-icons-core")
    implementation("androidx.activity:activity-compose:1.9.3")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:2.8.7")
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:1.9.0")
    // Карта: OpenStreetMap плочки, без API ключ.
    implementation("org.osmdroid:osmdroid-android:6.1.20")

    testImplementation("junit:junit:4.13.2")
    // На JVM org.json от Android е празен; за тестовете ползваме истинския.
    testImplementation("org.json:json:20240303")
}
