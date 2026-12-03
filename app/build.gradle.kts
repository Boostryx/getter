import java.io.FileInputStream
import java.security.KeyStore
import java.security.MessageDigest
import java.util.Properties

plugins {
    id("com.android.application")
    id("org.jetbrains.kotlin.android")
    id("org.jetbrains.kotlin.plugin.compose")
    id("com.google.devtools.ksp")
}

val keystoreProps = Properties().apply {
    val propsFile = rootProject.file("keystore.properties")
    if (propsFile.exists() && propsFile.isFile) {
        FileInputStream(propsFile).use { load(it) }
    }
}

fun resolveSigningProp(propKey: String, envKey: String): String {
    return keystoreProps.getProperty(propKey)?.trim()?.takeIf { it.isNotEmpty() }
        ?: System.getenv(envKey)?.trim().orEmpty()
}

val releaseStoreFilePath = resolveSigningProp("storeFile", "GETTER_STORE_FILE")
val releaseStorePassword = resolveSigningProp("storePassword", "GETTER_STORE_PASSWORD")
val releaseKeyAlias = resolveSigningProp("keyAlias", "GETTER_KEY_ALIAS")
val releaseKeyPassword = resolveSigningProp("keyPassword", "GETTER_KEY_PASSWORD")
val releaseCertSha256 = resolveSigningProp("certSha256", "GETTER_CERT_SHA256")
    .replace(":", "")
    .replace(" ", "")
    .uppercase()
val updateManifestUrl = resolveSigningProp("updateManifestUrl", "GETTER_UPDATE_MANIFEST_URL")
    .replace("\"", "")
val gumroadUrl = resolveSigningProp("gumroadUrl", "GETTER_GUMROAD_URL")
    .ifEmpty { resolveSigningProp("donateUrl", "GETTER_DONATE_URL") }
    .replace("\"", "")
val gumroadProductId = resolveSigningProp("gumroadProductId", "GETTER_GUMROAD_PRODUCT_ID")
    .replace("\"", "")

val releaseStoreFile = releaseStoreFilePath.takeIf { it.isNotEmpty() }?.let { rootProject.file(it) }
val hasReleaseSigning = releaseStoreFile != null &&
    releaseStoreFile.exists() &&
    releaseStorePassword.isNotEmpty() &&
    releaseKeyAlias.isNotEmpty() &&
    releaseKeyPassword.isNotEmpty()

// The runtime signature check (AppIntegrityGuard) compares the installed APK's signing certificate with
// BuildConfig.EXPECTED_SIGNING_SHA256. That value used to come only from the optional `certSha256`
// property / GETTER_CERT_SHA256, and an empty value silently disabled the check, so re-signed copies
// passed as genuine. Derive it from the release keystore itself instead: it is by definition the
// certificate the release APK is signed with.
fun certSha256FromKeystore(storeFile: File, storePassword: String, alias: String): String =
    runCatching {
        val keyStore = KeyStore.getInstance(storeFile, storePassword.toCharArray())
        val cert = keyStore.getCertificate(alias) ?: return@runCatching ""
        MessageDigest.getInstance("SHA-256")
            .digest(cert.encoded)
            .joinToString("") { "%02X".format(it) }
    }.getOrDefault("")

val derivedCertSha256 = if (hasReleaseSigning) {
    certSha256FromKeystore(releaseStoreFile!!, releaseStorePassword, releaseKeyAlias)
} else {
    ""
}
if (releaseCertSha256.isNotEmpty() && derivedCertSha256.isNotEmpty() && releaseCertSha256 != derivedCertSha256) {
    logger.warn(
        "certSha256 ($releaseCertSha256) does not match the release keystore's certificate " +
            "($derivedCertSha256). Using the keystore's certificate."
    )
}
// The keystore is authoritative; an explicitly configured value only applies when no keystore is available.
val effectiveCertSha256 = derivedCertSha256.ifEmpty { releaseCertSha256 }

android {
    namespace = "com.getter"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.getter"
        minSdk = 26
        targetSdk = 35
        versionCode = 3
        versionName = "1.2.0"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "UPDATE_MANIFEST_URL", "\"$updateManifestUrl\"")
        buildConfigField("String", "GUMROAD_DONATE_URL", "\"$gumroadUrl\"")
        buildConfigField("String", "GUMROAD_PRODUCT_ID", "\"$gumroadProductId\"")

        vectorDrawables {
            useSupportLibrary = true
        }

        ndk {
            // ABI filters matching the bundled libtorrent4j native libraries
            abiFilters += listOf("arm64-v8a", "armeabi-v7a", "x86_64")
        }

        ksp {
            arg("room.schemaLocation", "$projectDir/schemas")
            arg("room.incremental", "true")
            arg("room.expandProjection", "true")
        }
    }

    signingConfigs {
        if (hasReleaseSigning) {
            create("release") {
                storeFile = releaseStoreFile
                storePassword = releaseStorePassword
                keyAlias = releaseKeyAlias
                keyPassword = releaseKeyPassword
                enableV1Signing = true
                enableV2Signing = true
                enableV3Signing = true
            }
        }
    }

    buildTypes {
        release {
            isMinifyEnabled = true
            isShrinkResources = true
            if (hasReleaseSigning) {
                signingConfig = signingConfigs.getByName("release")
            }
            buildConfigField("String", "EXPECTED_SIGNING_SHA256", "\"$effectiveCertSha256\"")
            proguardFiles(
                getDefaultProguardFile("proguard-android-optimize.txt"),
                "proguard-rules.pro"
            )
        }
        debug {
            isMinifyEnabled = false
            applicationIdSuffix = ".debug"
            versionNameSuffix = "-debug"
            buildConfigField("String", "EXPECTED_SIGNING_SHA256", "\"\"")
        }
    }

    compileOptions {
        sourceCompatibility = JavaVersion.VERSION_17
        targetCompatibility = JavaVersion.VERSION_17
    }

    kotlinOptions {
        jvmTarget = "17"
        freeCompilerArgs += listOf(
            "-opt-in=androidx.compose.material3.ExperimentalMaterial3Api",
            "-opt-in=kotlinx.coroutines.ExperimentalCoroutinesApi",
            "-opt-in=androidx.compose.foundation.layout.ExperimentalLayoutApi"
        )
    }

    buildFeatures {
        compose = true
        buildConfig = true
    }

    packaging {
        resources {
            excludes += "/META-INF/{AL2.0,LGPL2.1}"
        }
        jniLibs {
            // Extract native libraries to disk (matches android:extractNativeLibs in the manifest): libtorrent4j
            // loads them from there, and youtubedl-android runs its bundled Python / FFmpeg from that folder
            useLegacyPackaging = true
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    // Core AndroidX & Activity Compose
    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")

    // Jetpack Compose Material 3, Adaptive Navigation & Extended Icons
    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material3:material3-window-size-class")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.navigation:navigation-compose:2.8.4")

    // Lifecycle & ViewModel Compose
    val lifecycleVersion = "2.8.7"
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:$lifecycleVersion")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:$lifecycleVersion")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:$lifecycleVersion")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:$lifecycleVersion")
    implementation("androidx.lifecycle:lifecycle-service:$lifecycleVersion")

    // Coroutines Android
    val coroutinesVersion = "1.9.0"
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:$coroutinesVersion")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:$coroutinesVersion")

    // Room Database (Download queues, segments & history)
    val roomVersion = "2.6.1"
    implementation("androidx.room:room-runtime:$roomVersion")
    implementation("androidx.room:room-ktx:$roomVersion")
    ksp("androidx.room:room-compiler:$roomVersion")

    // AndroidX WebKit (Chromium WebView & Adblock interception)
    implementation("androidx.webkit:webkit:1.12.1")

    // Native BitTorrent Engine (libtorrent4j + Android ABI native libraries)
    val libtorrent4jVersion = "2.1.0-39"
    implementation("org.libtorrent4j:libtorrent4j:$libtorrent4jVersion")
    implementation("org.libtorrent4j:libtorrent4j-android-arm64:$libtorrent4jVersion")
    implementation("org.libtorrent4j:libtorrent4j-android-arm:$libtorrent4jVersion")
    implementation("org.libtorrent4j:libtorrent4j-android-x86_64:$libtorrent4jVersion")

    // Media extractor: yt-dlp (with its bundled Python) and FFmpeg, run as native processes
    val youtubedlAndroidVersion = "0.18.1"
    implementation("io.github.junkfood02.youtubedl-android:library:$youtubedlAndroidVersion")
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:$youtubedlAndroidVersion")

    // Testing & Debug Tooling
    testImplementation("junit:junit:4.13.2")
    // Real org.json for JVM unit tests (Android's copy is a stub there)
    testImplementation("org.json:json:20240303")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}
