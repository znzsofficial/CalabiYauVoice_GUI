package buildlogic

import org.gradle.api.DefaultTask
import org.gradle.api.file.DirectoryProperty
import org.gradle.api.file.RegularFile
import org.gradle.api.file.RegularFileProperty
import org.gradle.api.provider.Property
import org.gradle.api.provider.Provider
import org.gradle.api.tasks.Input
import org.gradle.api.tasks.InputDirectory
import org.gradle.api.tasks.InputFile
import org.gradle.api.tasks.Internal
import org.gradle.api.tasks.Optional
import org.gradle.api.tasks.PathSensitive
import org.gradle.api.tasks.PathSensitivity
import org.gradle.api.tasks.TaskAction
import org.gradle.api.tasks.UntrackedTask
import org.gradle.process.ExecOperations
import java.io.ByteArrayOutputStream
import java.io.File
import java.nio.channels.FileChannel
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardOpenOption.CREATE
import java.nio.file.StandardOpenOption.WRITE
import java.security.KeyStore
import java.security.MessageDigest
import java.time.LocalDate
import java.util.HexFormat
import java.util.Properties
import javax.inject.Inject

private const val LATEST_APK_NAME = "CalabiYauVoice-latest.apk"

@UntrackedTask(because = "Uploads APK to remote R2 and rewrites latest.json on each release")
abstract class WebDistTask : DefaultTask() {
    @get:Input
    @get:Optional
    abstract val releaseConfigurationError: Property<String>

    @get:Internal
    abstract val repositoryDirectory: DirectoryProperty

    @get:InputFile
    @get:PathSensitive(PathSensitivity.NONE)
    val latestJsonFile: Provider<RegularFile>
        get() = repositoryDirectory.file("downloadPage/downloads/latest.json")

    @get:InputDirectory
    @get:Optional
    @get:PathSensitive(PathSensitivity.RELATIVE)
    abstract val apkOutputDirectory: DirectoryProperty

    @get:Input
    @get:Optional
    abstract val releaseVariantName: Property<String>

    @get:Input
    @get:Optional
    abstract val releaseApplicationId: Property<String>

    @get:Input
    @get:Optional
    abstract val releaseVersionName: Property<String>

    @get:Input
    @get:Optional
    abstract val releaseVersionCode: Property<Int>

    @get:Internal
    abstract val buildToolsDirectory: DirectoryProperty

    @get:Internal
    abstract val releaseKeystoreFile: RegularFileProperty

    @get:Internal
    abstract val releaseKeyAlias: Property<String>

    @get:Input
    abstract val r2Bucket: Property<String>

    @get:Inject
    abstract val execOperations: ExecOperations

    @TaskAction
    fun prepare() {
        releaseConfigurationError.orNull?.let { error(it) }
        val apkDirectory = apkOutputDirectory.orNull?.asFile?.toPath()
            ?: error("No Android release variant was wired into webDist")
        val identity = ReleaseApkIdentity(
            releaseApplicationId.get(),
            releaseVersionName.orNull ?: error("Release APK has no versionName"),
            releaseVersionCode.orNull ?: error("Release APK has no versionCode"),
        )
        val apkFile = releaseApkFromMetadata(apkDirectory, releaseVariantName.get(), identity)

        // Keep publication ordered across concurrent Gradle invocations in this checkout.
        val lockFile = repositoryDirectory.file(".gradle/web-dist.lock").get().asFile.toPath()
        Files.createDirectories(lockFile.parent)
        FileChannel.open(lockFile, CREATE, WRITE).use { channel ->
            val lock = channel.tryLock() ?: error("Another webDist is publishing from this checkout")
            lock.use { publish(apkFile, identity) }
        }
    }

    private fun publish(apk: Path, identity: ReleaseApkIdentity) {
        val latestJson = latestJsonFile.get().asFile.toPath()
        val downloads = latestJson.parent
        val staging = Files.createTempDirectory(downloads, ".web-dist-")
        val stagedApk = staging.resolve(LATEST_APK_NAME)
        val stagedVersionedApk = staging.resolve(identity.fileName)
        try {
            Files.copy(apk, stagedApk)
            verifyStagedApk(stagedApk, identity)
            val metadata = nextLatestJson(
                Files.readString(latestJson, Charsets.UTF_8),
                identity,
                apkSize = Files.size(stagedApk),
                fingerprint = sha256(stagedApk.toFile()).take(16),
                publishedAt = LocalDate.now().toString(),
            )
            Files.copy(stagedApk, stagedVersionedApk)
            val bucket = r2Bucket.get()
            publishLatestJson(latestJson, metadata) {
                uploadToR2(bucket, stagedApk, identity.fileName, immutable = true)
                uploadToR2(bucket, stagedApk, LATEST_APK_NAME, immutable = false)
                replaceAtomically(stagedVersionedApk, downloads.resolve(identity.fileName))
                replaceAtomically(stagedApk, downloads.resolve(LATEST_APK_NAME))
            }
            logger.lifecycle("Uploaded ${identity.fileName} and $LATEST_APK_NAME to R2 $bucket")
            logger.lifecycle("Updated $latestJson to version ${identity.versionName} (${identity.versionCode})")
        } finally {
            Files.deleteIfExists(stagedApk)
            Files.deleteIfExists(stagedVersionedApk)
            Files.deleteIfExists(staging)
        }
    }

    private fun verifyStagedApk(apk: Path, identity: ReleaseApkIdentity) {
        val windows = System.getProperty("os.name").startsWith("Windows", ignoreCase = true)
        val buildTools = buildToolsDirectory.get().asFile
        val signer = buildTools.resolve("lib/apksigner.jar")
        val aapt2 = buildTools.resolve(if (windows) "aapt2.exe" else "aapt2")
        check(signer.isFile && aapt2.isFile) { "APK verification requires apksigner and aapt2 in $buildTools" }

        // Launch the SDK's signer with Gradle's JVM so this does not depend on a .bat wrapper or Java on PATH.
        val java = File(System.getProperty("java.home"), if (windows) "bin/java.exe" else "bin/java")
        val certificates = ByteArrayOutputStream()
        val verification = execOperations.exec {
            commandLine(java, "-jar", signer, "verify", "--print-certs", apk.toFile())
            standardOutput = certificates
            isIgnoreExitValue = true
        }
        check(verification.exitValue == 0) { "Release APK is unsigned or signature verification failed: $apk" }
        requireMatchingApkSigner(certificates.toString(Charsets.UTF_8), releaseCertificateSha256())

        val badging = ByteArrayOutputStream()
        execOperations.exec {
            commandLine(aapt2, "dump", "badging", apk.toFile())
            standardOutput = badging
        }
        requireMatchingApkManifest(badging.toString(Charsets.UTF_8), identity)
    }

    private fun releaseCertificateSha256(): String {
        // Read the existing signing password only at execution; do not store it in task properties.
        val properties = Properties()
        repositoryDirectory.file("local.properties").get().asFile.inputStream().use { properties.load(it) }
        val password = properties.getProperty("KEYSTORE_PASSWORD")?.toCharArray()
            ?: error("Release keystore password is missing from local.properties")
        val certificate = try {
            val keystore = KeyStore.getInstance(releaseKeystoreFile.get().asFile, password)
            keystore.getCertificate(releaseKeyAlias.get()) ?: error("Release certificate not found in the configured keystore")
        } finally {
            password.fill('\u0000')
        }
        return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(certificate.encoded))
    }

    private fun uploadToR2(bucket: String, file: Path, filename: String, immutable: Boolean) {
        val key = "android/$filename"
        val npx = if (System.getProperty("os.name").lowercase().contains("windows")) "npx.cmd" else "npx"
        val cacheControl = if (immutable) "public, max-age=31536000, immutable" else "public, max-age=300"
        val result = execOperations.exec {
            workingDir(repositoryDirectory.get().asFile)
            commandLine(
                npx, "wrangler", "r2", "object", "put", "$bucket/$key",
                "--file=${file.toAbsolutePath()}",
                "--content-type=application/vnd.android.package-archive",
                "--content-disposition=attachment; filename=\"$filename\"",
                "--cache-control=$cacheControl",
                "--remote",
            )
            isIgnoreExitValue = true
        }.exitValue
        if (result != 0) error("Failed to upload $key to R2 bucket $bucket (exit $result)")
    }

    private fun sha256(file: File): String {
        val digest = MessageDigest.getInstance("SHA-256")
        file.inputStream().use { input ->
            val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
            while (true) {
                val read = input.read(buffer)
                if (read < 0) break
                digest.update(buffer, 0, read)
            }
        }
        return HexFormat.of().formatHex(digest.digest())
    }
}
