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
        val previous = JsonOutput.toJson(archived + mapOf("changelog" to notes, "changelogEn" to listOf("Updated"), "releases" to listOf(archived)))
        val fingerprint = "a001a001a001a001"
        val next = nextLatestJson(previous, identity, 100, fingerprint, "2026-12-03")
        val parsed = JsonSlurper().parseText(next) as Map<*, *>
        assertEquals(notes, parsed["changelog"])
        assertEquals(listOf("Updated"), parsed["changelogEn"])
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
    fun newVersionMustAdvancePastPublishedHeadAndEveryArchiveEntry() {
        fun entry(version: String, code: Int, size: Long = 99) = mapOf(
            "versionName" to version, "versionCode" to code, "apkSize" to size, "publishedAt" to "2026-12-18",
            "apkUrl" to "/downloads/CalabiYauVoice-$version.apk?build=a001a001a001a001"
        )
        val latest = entry("3.4.4", 80)
        val older = entry("3.4.3", 79)
        fun prepare(head: Map<String, Any>, archive: List<Map<String, Any>>, candidate: ReleaseApkIdentity = identity) =
            nextLatestJson(JsonOutput.toJson(head + ("releases" to archive)), candidate, 99, "a001a001a001a001", "2026-12-19")

        for (code in listOf(79, 80)) {
            val candidate = identity.copy(versionCode = code)
            assertThrows(IllegalArgumentException::class.java) { prepare(latest, listOf(older), candidate) }
            assertThrows(IllegalArgumentException::class.java) { prepare(older, listOf(older, latest), candidate) }
        }
        // Neither a byte-identical older APK nor a renamed version code may repoint latest.
        assertThrows(IllegalArgumentException::class.java) {
            prepare(latest, listOf(older), identity.copy(versionName = "3.4.3", versionCode = 79))
        }
        assertThrows(IllegalArgumentException::class.java) { prepare(latest, emptyList(), identity.copy(versionName = "3.4.4")) }
        assertThrows(IllegalArgumentException::class.java) { prepare(latest, listOf(older - "versionCode")) }
        val draft = entry(identity.versionName, identity.versionCode, 0)
        val published = prepare(draft, listOf(latest, older))
        assertEquals(JsonSlurper().parseText(published), JsonSlurper().parseText(prepare(latest, listOf(older))))
        assertThrows(IllegalArgumentException::class.java) { prepare(draft, listOf(latest), identity.copy(versionCode = 80)) }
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
