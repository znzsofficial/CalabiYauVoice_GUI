package com.nekolaska.calabiyau.core.export

import java.io.File
import java.io.OutputStream
import java.util.UUID

/** One-use, process-independent handoff to the system document picker. */
internal class CsvSnapshotStore(private val privateRoot: File) {
    private val directory: File
        get() {
            val dir = File(privateRoot.canonicalFile, "csv-pending")
            check(dir.canonicalFile == dir)
            return dir
        }

    private fun snapshot(token: String): File {
        require(tokenPattern.matches(token))
        val file = File(directory, token)
        check(file.canonicalFile == file)
        return file
    }

    fun create(token: String, content: String) {
        val file = snapshot(token)
        check(file.parentFile!!.mkdirs() || file.parentFile!!.isDirectory)
        check(file.createNewFile())
        try {
            file.writeText(content, Charsets.UTF_8)
        } catch (e: Exception) {
            file.delete()
            throw e
        }
    }

    /** Open the destination only after validating and opening the source. */
    fun consume(token: String, destination: () -> OutputStream) {
        val file = snapshot(token)
        check(file.isFile)
        try {
            check(!expired(file))
            file.inputStream().use { input ->
                destination().use { output -> input.copyTo(output) }
            }
        } finally {
            file.delete()
        }
    }

    fun discard(token: String) {
        snapshot(token).takeIf { it.isFile }?.delete()
    }

    fun prune() {
        directory.listFiles()?.forEach { file ->
            if (tokenPattern.matches(file.name) && file.canonicalFile == file && file.isFile && expired(file)) {
                file.delete()
            }
        }
    }

    private fun expired(file: File) = System.currentTimeMillis() - file.lastModified() >= MAX_AGE_MS

    companion object {
        private const val MAX_AGE_MS = 24L * 60 * 60 * 1000
        private val tokenPattern = Regex("[0-9a-f]{32}")
        fun newToken(): String = UUID.randomUUID().toString().replace("-", "")
    }
}
