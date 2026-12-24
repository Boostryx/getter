import java.io.FileInputStream
import java.security.KeyStore
import java.security.MessageDigest
import java.util.Locale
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
val supportersUrl = resolveSigningProp("supportersUrl", "GETTER_SUPPORTERS_URL")
    .replace("\"", "")
val feedbackUrl = resolveSigningProp("feedbackUrl", "GETTER_FEEDBACK_URL")
    .replace("\"", "")

val releaseStoreFile = releaseStoreFilePath.takeIf { it.isNotEmpty() }?.let { rootProject.file(it) }
val hasReleaseSigning = releaseStoreFile != null &&
    releaseStoreFile.exists() &&
    releaseStorePassword.isNotEmpty() &&
    releaseKeyAlias.isNotEmpty() &&
    releaseKeyPassword.isNotEmpty()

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
val effectiveCertSha256 = derivedCertSha256.ifEmpty { releaseCertSha256 }

val releaseAbis = listOf("arm64-v8a", "armeabi-v7a", "x86_64")
val isReleaseBuildRequested = gradle.startParameter.taskNames.any {
    it.contains("Release", ignoreCase = true) || it.contains("GitHubRelease", ignoreCase = true)
}

android {
    namespace = "com.getter"
    compileSdk = 35

    defaultConfig {
        applicationId = "com.getter"
        minSdk = 26
        targetSdk = 35
        versionCode = 10
        versionName = "1.0.1"

        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"
        buildConfigField("String", "UPDATE_MANIFEST_URL", "\"$updateManifestUrl\"")
        buildConfigField("String", "GUMROAD_DONATE_URL", "\"$gumroadUrl\"")
        buildConfigField("String", "GUMROAD_PRODUCT_ID", "\"$gumroadProductId\"")
        buildConfigField("String", "SUPPORTERS_FEED_URL", "\"$supportersUrl\"")
        buildConfigField("String", "FEEDBACK_FORM_URL", "\"$feedbackUrl\"")

        vectorDrawables {
            useSupportLibrary = true
        }

        ksp {
            arg("room.schemaLocation", "$projectDir/schemas")
            arg("room.incremental", "true")
            arg("room.expandProjection", "true")
        }
    }

    // Release builds produce one APK per CPU type plus a universal APK. Every APK has the
    // same versionCode, so a device can move between the universal and its own APK freely.
    splits {
        abi {
            isEnable = isReleaseBuildRequested
            reset()
            include(*releaseAbis.toTypedArray())
            isUniversalApk = true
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
            useLegacyPackaging = true
            // 32-bit x86 is not supported; keep its libraries out of every APK.
            excludes += "lib/x86/**"
        }
    }
}

dependencies {
    val composeBom = platform("androidx.compose:compose-bom:2024.10.01")
    implementation(composeBom)
    androidTestImplementation(composeBom)

    implementation("androidx.core:core-ktx:1.15.0")
    implementation("androidx.activity:activity-compose:1.9.3")

    implementation("androidx.compose.ui:ui")
    implementation("androidx.compose.ui:ui-graphics")
    implementation("androidx.compose.ui:ui-tooling-preview")
    implementation("androidx.compose.material3:material3")
    implementation("androidx.compose.material3:material3-window-size-class")
    implementation("androidx.compose.material:material-icons-extended")
    implementation("androidx.navigation:navigation-compose:2.8.4")

    val lifecycleVersion = "2.8.7"
    implementation("androidx.lifecycle:lifecycle-runtime-ktx:$lifecycleVersion")
    implementation("androidx.lifecycle:lifecycle-runtime-compose:$lifecycleVersion")
    implementation("androidx.lifecycle:lifecycle-viewmodel-ktx:$lifecycleVersion")
    implementation("androidx.lifecycle:lifecycle-viewmodel-compose:$lifecycleVersion")
    implementation("androidx.lifecycle:lifecycle-service:$lifecycleVersion")

    val coroutinesVersion = "1.9.0"
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-core:$coroutinesVersion")
    implementation("org.jetbrains.kotlinx:kotlinx-coroutines-android:$coroutinesVersion")

    val roomVersion = "2.6.1"
    implementation("androidx.room:room-runtime:$roomVersion")
    implementation("androidx.room:room-ktx:$roomVersion")
    ksp("androidx.room:room-compiler:$roomVersion")

    implementation("androidx.webkit:webkit:1.12.1")

    val libtorrent4jVersion = "2.1.0-39"
    implementation("org.libtorrent4j:libtorrent4j:$libtorrent4jVersion")
    implementation("org.libtorrent4j:libtorrent4j-android-arm64:$libtorrent4jVersion")
    implementation("org.libtorrent4j:libtorrent4j-android-arm:$libtorrent4jVersion")
    implementation("org.libtorrent4j:libtorrent4j-android-x86_64:$libtorrent4jVersion")

    val youtubedlAndroidVersion = "0.18.1"
    implementation("io.github.junkfood02.youtubedl-android:library:$youtubedlAndroidVersion")
    implementation("io.github.junkfood02.youtubedl-android:ffmpeg:$youtubedlAndroidVersion")

    testImplementation("junit:junit:4.13.2")
    testImplementation("org.json:json:20240303")
    testImplementation("org.xerial:sqlite-jdbc:3.46.1.3")
    androidTestImplementation("androidx.test.ext:junit:1.2.1")
    androidTestImplementation("androidx.test.espresso:espresso-core:3.6.1")
    androidTestImplementation("androidx.compose.ui:ui-test-junit4")
    debugImplementation("androidx.compose.ui:ui-tooling")
    debugImplementation("androidx.compose.ui:ui-test-manifest")
}

class ReleaseAsset(val abi: String?, val file: File, val sha: String)

fun releaseSha256(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(1 shl 16)
        while (true) {
            val read = input.read(buffer)
            if (read <= 0) break
            digest.update(buffer, 0, read)
        }
    }
    return digest.digest().joinToString("") { "%02X".format(it) }
}

fun releaseJsonString(value: String): String = buildString {
    append('"')
    for (c in value) {
        when (c) {
            '"' -> append("\\\"")
            '\\' -> append("\\\\")
            '\n' -> append("\\n")
            '\r' -> {}
            '\t' -> append("\\t")
            else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c)
        }
    }
    append('"')
}

/**
 * Builds the release APKs and collects everything for a GitHub release in
 * build/github-release/v<version>: the renamed APKs, version.json for the update feed,
 * SHA256SUMS.txt and RELEASE_NOTES.md. Optional: -PreleaseChangelogFile=<path> fills
 * the changelog in version.json and the release notes.
 */
tasks.register("prepareGitHubRelease") {
    group = "distribution"
    description = "Builds and collects the per-CPU and universal APKs for a GitHub release."
    dependsOn("assembleRelease")
    doLast {
        val versionName = android.defaultConfig.versionName!!
        val versionCode = android.defaultConfig.versionCode!!
        val tag = "v$versionName"
        val downloadBase = "https://github.com/Boostryx/getter/releases/download/$tag"
        val apkDir = layout.buildDirectory.dir("outputs/apk/release").get().asFile
        val outDir = layout.buildDirectory.dir("github-release/$tag").get().asFile
        outDir.deleteRecursively()
        outDir.mkdirs()

        fun collect(abi: String?): ReleaseAsset {
            val source = File(apkDir, "app-${abi ?: "universal"}-release.apk")
            check(source.isFile) { "Missing ${source.name}. Is release signing configured?" }
            val target = File(outDir, if (abi == null) "Getter-$tag.apk" else "Getter-$tag-$abi.apk")
            source.copyTo(target, overwrite = true)
            return ReleaseAsset(abi, target, releaseSha256(target))
        }

        val universal = collect(null)
        val perAbi = releaseAbis.map { collect(it) }
        val all = perAbi + universal

        val changelogPath = (findProperty("releaseChangelogFile") as String?)?.trim().orEmpty()
        val changelog = if (changelogPath.isNotEmpty()) file(changelogPath).readText().trim() else ""

        val apksJson = perAbi.joinToString(",\n") { asset ->
            "    ${releaseJsonString(asset.abi!!)}: {\n" +
                "      \"url\": ${releaseJsonString("$downloadBase/${asset.file.name}")},\n" +
                "      \"sha256\": ${releaseJsonString(asset.sha)},\n" +
                "      \"size\": ${asset.file.length()}\n" +
                "    }"
        }
        File(outDir, "version.json").writeText(
            "{\n" +
                "  \"versionCode\": $versionCode,\n" +
                "  \"versionName\": ${releaseJsonString(versionName)},\n" +
                "  \"apkUrl\": ${releaseJsonString("$downloadBase/${universal.file.name}")},\n" +
                "  \"apkSha256\": ${releaseJsonString(universal.sha)},\n" +
                "  \"apks\": {\n$apksJson\n  },\n" +
                "  \"changelog\": ${releaseJsonString(changelog)},\n" +
                "  \"mandatory\": false,\n" +
                "  \"releasePageUrl\": ${releaseJsonString("https://github.com/Boostryx/getter/releases/tag/$tag")}\n" +
                "}\n"
        )

        File(outDir, "SHA256SUMS.txt").writeText(
            all.joinToString("") { "${it.sha.lowercase()}  ${it.file.name}\n" }
        )

        fun mb(file: File) = "%.1f MB".format(Locale.ROOT, file.length() / 1_048_576.0)
        val abiLabels = mapOf(
            "arm64-v8a" to "Almost all phones and tablets (64-bit ARM)",
            "armeabi-v7a" to "Older or budget phones running 32-bit Android",
            "x86_64" to "Emulators, Chromebooks and x86 tablets"
        )
        val notes = buildString {
            if (changelog.isNotEmpty()) {
                append("## What's new\n\n").append(changelog).append("\n\n")
            }
            append("## Download\n\n")
            append("**Not sure which file? Download [`${universal.file.name}`]($downloadBase/${universal.file.name})** (${mb(universal.file)}). It works on every Android 8.0+ device.\n\n")
            append("<details>\n<summary>Smaller download for your device's CPU (optional)</summary>\n\n")
            append("| File | For | Size |\n|---|---|---|\n")
            perAbi.forEach { asset ->
                append("| [`${asset.file.name}`]($downloadBase/${asset.file.name}) | ${abiLabels[asset.abi]} | ${mb(asset.file)} |\n")
            }
            append("\nIf a file won't install, use the universal APK above. Every APK is signed with the same key, ")
            append("and in-app updates download the smaller APK for your device automatically.\n\n</details>\n\n")
            append("<details>\n<summary>SHA-256 checksums</summary>\n\n```\n")
            all.forEach { append("${it.sha}  ${it.file.name}\n") }
            append("```\n\n</details>\n")
        }
        File(outDir, "RELEASE_NOTES.md").writeText(notes)

        logger.lifecycle("GitHub release files are in ${outDir.absolutePath}")
        all.forEach { logger.lifecycle("  ${it.file.name}  ${mb(it.file)}  ${it.sha}") }
    }
}
