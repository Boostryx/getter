package com.getter.core

import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class UpdateManifestApkTest {

    private val base = "https://github.com/Boostryx/getter/releases/download/v1.0.1"

    private val manifest = JSONObject(
        """
        {
          "versionCode": 6,
          "versionName": "1.0.1",
          "apkUrl": "$base/Getter-v1.0.1.apk",
          "apkSha256": "UNIVERSAL",
          "apks": {
            "arm64-v8a": { "url": "$base/Getter-v1.0.1-arm64-v8a.apk", "sha256": "ARM64" },
            "armeabi-v7a": { "url": "$base/Getter-v1.0.1-armeabi-v7a.apk", "sha256": "ARM32" },
            "x86_64": { "url": "$base/Getter-v1.0.1-x86_64.apk", "sha256": "X64" }
          }
        }
        """
    )

    private fun choose(vararg abis: String) = AppUpdateManager.chooseManifestApk(manifest, abis.toList())

    @Test
    fun eachDeviceGetsItsOwnApk() {
        assertEquals("ARM64", choose("arm64-v8a", "armeabi-v7a", "armeabi")!!.sha256)
        assertEquals("ARM32", choose("armeabi-v7a", "armeabi")!!.sha256)
        assertEquals("X64", choose("x86_64", "x86", "arm64-v8a", "armeabi-v7a")!!.sha256)
        assertEquals("$base/Getter-v1.0.1-arm64-v8a.apk", choose("arm64-v8a")!!.url)
    }

    @Test
    fun unsupportedDeviceFallsBackToUniversal() {
        val choice = choose("x86", "armeabi")!!
        assertEquals("$base/Getter-v1.0.1.apk", choice.url)
        assertEquals("UNIVERSAL", choice.sha256)
        assertNull(choice.abi)
    }

    @Test
    fun oldStyleManifestStillWorks() {
        val old = JSONObject("""{"versionCode": 5, "apkUrl": "$base/Getter-v1.0.0.apk", "apkSha256": "OLD"}""")
        val choice = AppUpdateManager.chooseManifestApk(old, listOf("arm64-v8a"))!!
        assertEquals("$base/Getter-v1.0.0.apk", choice.url)
        assertEquals("OLD", choice.sha256)
    }

    @Test
    fun brokenEntriesAreSkipped() {
        val odd = JSONObject(
            """
            {
              "apkUrl": "$base/Getter-v1.0.1.apk",
              "apks": {
                "arm64-v8a": { "url": "http://insecure.example/Getter.apk" },
                "armeabi-v7a": "not-an-object"
              }
            }
            """
        )
        assertEquals("$base/Getter-v1.0.1.apk", AppUpdateManager.chooseManifestApk(odd, listOf("arm64-v8a", "armeabi-v7a"))!!.url)
        assertNull(AppUpdateManager.chooseManifestApk(JSONObject("{}"), listOf("arm64-v8a")))
    }

    @Test
    fun plainHttpUniversalApkIsRejected() {
        val insecure = JSONObject("""{"versionCode": 7, "apkUrl": "http://example.com/Getter.apk"}""")
        assertNull(AppUpdateManager.chooseManifestApk(insecure, listOf("arm64-v8a")))
    }
}
