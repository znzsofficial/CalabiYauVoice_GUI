package buildlogic

import groovy.json.JsonOutput
import groovy.json.JsonSlurper
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING

private val downloadVersion = Regex("[0-9]+\\.[0-9]+\\.[0-9]+")
private val packageBadging = Regex("""package: name='([^']+)' versionCode='([0-9]+)' versionName='([^']+)'.*""")
private val signerSha256 = Regex("(?:Signer #[0-9]+|V2 Signer:) certificate SHA-256 digest: ([0-9a-fA-F]{64})")

internal data class ReleaseApkIdentity(val applicationId: String, val versionName: String, val versionCode: Int) {
    init {
        require(applicationId.isNotBlank() && versionCode > 0) { "Invalid release APK package or versionCode" }
        // This is the version format accepted by the download Worker's APK route.
        require(downloadVersion.matches(versionName)) { "Unsupported download versionName: $versionName" }
    }

    val fileName: String = "CalabiYauVoice-$versionName.apk"
}

internal fun releaseApkFromMetadata(directory: Path, variantName: String, identity: ReleaseApkIdentity): Path {
    val outputDirectory = directory.toRealPath()
    val metadataFile = outputDirectory.resolve("output-metadata.json")
    check(Files.isRegularFile(metadataFile)) { "Missing AGP APK metadata: $metadataFile" }
    val metadata = jsonObject(Files.readString(metadataFile, Charsets.UTF_8), metadataFile.toString())
    val artifactType = (metadata["artifactType"] as? Map<*, *>)?.get("type")
    require(artifactType == "APK" && metadata["variantName"] == variantName && metadata["applicationId"] == identity.applicationId) {
        "$metadataFile does not describe the $variantName APK for ${identity.applicationId}"
    }

    val output = (metadata["elements"] as? List<*>)?.singleOrNull() as? Map<*, *>
        ?: error("Expected exactly one APK output in $metadataFile")
    require(output["type"] == "SINGLE" && (output["filters"] as? List<*>)?.isEmpty() == true) {
        "Expected a single, unfiltered APK in $metadataFile"
    }
    require(output["versionName"] == identity.versionName && output["versionCode"] == identity.versionCode) {
        "AGP APK metadata version ${output["versionName"]} (${output["versionCode"]}) does not match " +
            "the release variant ${identity.versionName} (${identity.versionCode})"
    }

    val outputFile = output["outputFile"] as? String ?: error("Missing APK outputFile in $metadataFile")
    val apk = outputDirectory.resolve(outputFile).normalize()
    require(apk.startsWith(outputDirectory) && apk.fileName.toString().endsWith(".apk", ignoreCase = true) && Files.isRegularFile(apk)) {
        "AGP APK metadata points outside its output directory or to a missing APK: $outputFile"
    }
    val realApk = apk.toRealPath()
    require(realApk.startsWith(outputDirectory) && Files.size(realApk) > 0) { "Invalid release APK: $apk" }
    return realApk
}

internal fun requireMatchingApkManifest(badging: String, identity: ReleaseApkIdentity) {
    val line = badging.lineSequence().firstOrNull { it.startsWith("package:") }.orEmpty()
    val match = packageBadging.matchEntire(line) ?: error("Cannot read package and version from the staged APK")
    val (applicationId, versionCode, versionName) = match.destructured
    require(applicationId == identity.applicationId && versionName == identity.versionName && versionCode.toIntOrNull() == identity.versionCode) {
        "Staged APK contains $applicationId $versionName ($versionCode), expected " +
            "${identity.applicationId} ${identity.versionName} (${identity.versionCode})"
    }
}

internal fun requireMatchingApkSigner(apksignerOutput: String, expectedSha256: String) {
    // Reject extra certificate records even when a newer tool uses an unfamiliar signer label.
    val record = apksignerOutput.lineSequence().filter { "certificate SHA-256 digest:" in it }.singleOrNull()
    val digest = record?.let { signerSha256.matchEntire(it)?.groupValues?.get(1) }
    require(digest.equals(expectedSha256, ignoreCase = true)) {
        "Staged APK was not signed with the configured release certificate"
    }
}

internal fun nextLatestJson(
    previousJson: String,
    identity: ReleaseApkIdentity,
    apkSize: Long,
    fingerprint: String,
    publishedAt: String,
): String {
    val previous = jsonObject(previousJson, "latest.json")
    val existing = when (val releases = previous["releases"]) {
        null -> emptyList()
        is List<*> -> releases.map { it as? Map<*, *> ?: error("Invalid entry in latest.json releases") }
        else -> error("Invalid latest.json releases archive")
    }
    val apkPath = "/downloads/${identity.fileName}"
    val apkUrl = "$apkPath?build=$fingerprint"
    // A zero-size head stages the next changelog. Published entries have immutable names and codes.
    val publishedHead = previous.takeIf { (it["apkSize"] as? Number)?.toLong() != 0L && it["versionName"] != null }
    val published = listOfNotNull(publishedHead) + existing
    for (release in published) {
        val code = release["versionCode"]?.toString()?.toIntOrNull()
        require(code != null && code > 0) { "Invalid published versionCode for ${release["versionName"]}" }
        val url = release["apkUrl"] as? String
        val sameName = release["versionName"] == identity.versionName
        if (sameName || url?.substringBefore('?') == apkPath) {
            require(sameName && code == identity.versionCode && url == apkUrl &&
                (release["apkSize"] as? Number)?.toLong() == apkSize) {
                "${identity.fileName} is already published; use a new version"
            }
        } else {
            require(identity.versionCode > code) {
                "New versionCode ${identity.versionCode} must exceed published versionCode $code"
            }
        }
    }

    val current = linkedMapOf(
        "versionName" to identity.versionName,
        "versionCode" to identity.versionCode,
        "apkUrl" to apkUrl,
        "apkSize" to apkSize,
        "publishedAt" to publishedAt,
    )
    val previousLatest = publishedHead?.takeUnless { head -> existing.any { it["versionName"] == head["versionName"] } }
        ?.let { head -> current.keys.associateWith { head[it] } }
    val next = linkedMapOf(
        "versionName" to identity.versionName,
        "versionCode" to identity.versionCode,
        "apkUrl" to apkUrl,
        "apkSize" to apkSize,
        "releaseUrl" to "/",
        "changelog" to (previous["changelog"] ?: emptyList<String>()),
        "changelogEn" to (previous["changelogEn"] ?: emptyList<String>()),
        "publishedAt" to publishedAt,
        "releases" to (listOfNotNull(current, previousLatest) + existing).distinctBy { it["versionName"] },
    )
    // Preserve readable Chinese text and valid JSON escaping for quotes and literal backslashes.
    return JsonOutput.prettyPrint(JsonOutput.toJson(next), true) + "\n"
}

internal fun publishLatestJson(latestJson: Path, json: String, publishApks: () -> Unit) {
    val stagedJson = Files.createTempFile(latestJson.parent, ".latest-", ".json.tmp")
    try {
        Files.writeString(stagedJson, json, Charsets.UTF_8)
        publishApks()
        replaceAtomically(stagedJson, latestJson)
    } finally {
        Files.deleteIfExists(stagedJson)
    }
}

internal fun replaceAtomically(source: Path, target: Path) {
    Files.move(source, target, ATOMIC_MOVE, REPLACE_EXISTING)
}

private fun jsonObject(json: String, source: String): Map<*, *> =
    JsonSlurper().parseText(json) as? Map<*, *> ?: error("Expected a JSON object in $source")
