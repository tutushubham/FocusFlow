package com.tutushubham.keeportoss

import org.junit.Assert.assertEquals
import org.junit.Test
import org.w3c.dom.Element
import java.io.File
import javax.xml.parsers.DocumentBuilderFactory

private val allowed =
    setOf(
        "android.permission.READ_MEDIA_IMAGES",
        "android.permission.READ_MEDIA_VIDEO",
        "android.permission.READ_MEDIA_VISUAL_USER_SELECTED",
        // Added by androidx.core; signature level, the app's own.
        "com.tutushubham.keeportoss.DYNAMIC_RECEIVER_NOT_EXPORTED_PERMISSION",
    )

/** Every permission the manifest requests or declares that is not on the list, INTERNET included (G7). */
private fun unexpectedPermissions(manifest: String): List<String> {
    val elements =
        DocumentBuilderFactory
            .newInstance()
            .newDocumentBuilder()
            .parse(manifest.byteInputStream())
            .getElementsByTagName("*")
    return (0 until elements.length)
        .map { elements.item(it) as Element }
        .filter { it.tagName.startsWith("uses-permission") || it.tagName.startsWith("permission") }
        .map { it.getAttribute("android:name") }
        .filterNot { it in allowed }
}

class PermissionGuardTest {
    @Test
    fun theMergedManifestsNameOnlyTheAllowedPermissions() {
        for (variant in listOf("debug", "release")) {
            val path = checkNotNull(System.getProperty("mergedManifest.$variant")) { "The build passes the $variant manifest" }
            assertEquals(variant, emptyList<String>(), unexpectedPermissions(File(path).readText()))
        }
    }

    @Test
    fun aPlantedPermissionIsReported() {
        val manifest =
            """
            <manifest xmlns:android="http://schemas.android.com/apk/res/android">
                <uses-permission android:name="android.permission.READ_MEDIA_IMAGES" />
                <uses-permission android:name="android.permission.INTERNET" />
                <uses-permission-sdk-23 android:name="android.permission.CAMERA" />
            </manifest>
            """.trimIndent()
        assertEquals(listOf("android.permission.INTERNET", "android.permission.CAMERA"), unexpectedPermissions(manifest))
    }
}
