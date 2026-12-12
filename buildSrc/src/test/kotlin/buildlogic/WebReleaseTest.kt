package buildlogic

import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.attribute.FileTime

class WebReleaseTest {
    @get:Rule
    val temporary = TemporaryFolder()

    private val identity = ReleaseApkIdentity("test.release", "3.4.5", 81)

    @Test
    fun selectsOnlyTheApkDescribedByTheReleaseVariant() {
        val output = temporary.newFolder().toPath()
        val release = Files.writeString(output.resolve("packaged.apk"), "release")
        val stale = Files.writeString(output.resolve("stale.apk"), "stale")
        Files.setLastModifiedTime(release, FileTime.fromMillis(1_000))
        writeMetadata(output, release.fileName.toString())
        assertTrue(Files.getLastModifiedTime(stale) > Files.getLastModifiedTime(release))
        assertEquals(release.toRealPath(), releaseApkFromMetadata(output, "release", identity))

        writeMetadata(output, release.fileName.toString(), versionCode = 80)
        assertThrows(IllegalArgumentException::class.java) { releaseApkFromMetadata(output, "release", identity) }

        Files.writeString(output.parent.resolve("outside.apk"), "outside")
        writeMetadata(output, "../outside.apk")
        assertThrows(IllegalArgumentException::class.java) { releaseApkFromMetadata(output, "release", identity) }
    }

    @Test
    fun validatesPackagedIdentityAgainstTheReleaseVariant() {
        val badging = "package: name='test.release' versionCode='81' versionName='3.4.5' compileSdkVersion='37'"
        requireMatchingApkManifest(badging, identity)
        assertThrows(IllegalArgumentException::class.java) {
            requireMatchingApkManifest(badging.replace("test.release", "test.debug"), identity)
        }
        assertThrows(IllegalArgumentException::class.java) {
            requireMatchingApkManifest(badging.replace("3.4.5", "3.4.4"), identity)
        }
    }

    @Test
    fun requiresTheConfiguredReleaseSigner() {
        val releaseCert = "ab".repeat(32)
        val wrongCert = "cd".repeat(32)
        val old = "Signer #1 certificate SHA-256 digest: $releaseCert"
        val v2 = "V2 Signer: certificate SHA-256 digest: ${releaseCert.uppercase()}"
        requireMatchingApkSigner(old, releaseCert)
        requireMatchingApkSigner("V2 Signer: certificate DN: CN=Release\r\n$v2\r\n", releaseCert)
        for (invalid in listOf(
            "", old.replace(releaseCert, wrongCert), "V2 Signer: certificate SHA-256 digest: $wrongCert",
            v2.dropLast(1), "$old\nSigner #2 certificate SHA-256 digest: $wrongCert",
            "$v2\n$v2", "$old\n$v2", "$old\nUnknown Signer: certificate SHA-256 digest: $wrongCert"
        )) {
            assertThrows(IllegalArgumentException::class.java) { requireMatchingApkSigner(invalid, releaseCert) }
        }
    }

    @Test
    fun keepsArchivedEntriesAndChineseChangelogAndProtectsPublishedBytes() {
        val notes = listOf("修复：保留引号 \"Wiki\"、路径 C:\\tmp 和字面 \\u4e2d")
        val archived = mapOf(
            "versionName" to "3.4.4", "versionCode" to 80,
            "apkUrl" to "/downloads/CalabiYauVoice-3.4.4.apk", "apkSize" to 99,
            "publishedAt" to "2026-11-29", "label" to "历史归档",
        )
        val previous = JsonOutput.toJson(archived + mapOf("changelog" to notes, "releases" to listOf(archived)))
        val fingerprint = "a001a001a001a001"
        val next = nextLatestJson(previous, identity, 100, fingerprint, "2026-12-03")
        val parsed = JsonSlurper().parseText(next) as Map<*, *>
        assertEquals(notes, parsed["changelog"])
        assertTrue("修复" in next)
        assertTrue("历史归档" in next)
        assertEquals("/downloads/${identity.fileName}?build=$fingerprint", parsed["apkUrl"])
        assertEquals(archived, (parsed["releases"] as List<*>).last())
        assertEquals(next, nextLatestJson(next, identity, 100, fingerprint, "2026-12-03"))
        assertThrows(IllegalArgumentException::class.java) {
            nextLatestJson(next, identity, 100, "b002b002b002b002", "2026-12-03")
        }
    }

    @Test
    fun replacesLatestOnlyAfterApkPublicationSucceeds() {
        val latest = temporary.newFile("latest.json").toPath()
        Files.writeString(latest, "旧清单")
        assertThrows(IllegalStateException::class.java) {
            publishLatestJson(latest, "新清单") {
                assertEquals("旧清单", Files.readString(latest))
                error("second upload failed")
            }
        }
        assertEquals("旧清单", Files.readString(latest))
        Files.list(latest.parent).use { assertEquals(listOf(latest), it.toList()) }

        publishLatestJson(latest, "新清单") {
            assertEquals("旧清单", Files.readString(latest))
        }
        assertEquals("新清单", Files.readString(latest))
    }

    private fun writeMetadata(directory: Path, output: String, versionCode: Int = identity.versionCode) {
        Files.writeString(directory.resolve("output-metadata.json"), """
            {
              "version": 3,
              "artifactType": {"type": "APK", "kind": "Directory"},
              "applicationId": "${identity.applicationId}",
              "variantName": "release",
              "elements": [{
                "type": "SINGLE", "filters": [],
                "versionName": "${identity.versionName}", "versionCode": $versionCode,
                "outputFile": "$output"
              }]
            }
        """.trimIndent())
    }
}
