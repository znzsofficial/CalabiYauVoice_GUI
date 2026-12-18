package com.nekolaska.calabiyau

import kotlinx.serialization.json.Json
import java.io.BufferedReader
import java.io.File
import java.util.IdentityHashMap
import java.util.UUID

internal const val MAX_CRASH_CHARS = 48 * 1024
private const val MAX_DIAGNOSTIC_CHARS = 4 * 1024
private const val MAX_CRASH_RECORDS = 4
private const val DIAGNOSTIC_PREFIX = "\u0000CYV-CRASH-DIAGNOSTIC "

internal data class StoredCrashReport(val log: String, val diagnostic: CrashDiagnostic?)

internal fun boundedStackTrace(failure: Throwable): String = buildString {
    var cause: Throwable? = failure
    val visited = IdentityHashMap<Throwable, Boolean>()
    while (cause != null && visited.size < 24 && length < MAX_CRASH_CHARS) {
        if (visited.put(cause, true) != null) { appendLine("[circular cause]"); break }
        if (visited.size > 1) append("Caused by: ")
        append(cause.javaClass.name); append(": "); appendLine(cause.message.orEmpty().take(2048))
        for (frame in cause.stackTrace.take(96)) {
            append("  at "); appendLine(frame.toString().take(512))
            if (length >= MAX_CRASH_CHARS) break
        }
        for (s in cause.suppressed.take(4)) appendLine("  Suppressed: ${s.javaClass.name}: ${s.message.orEmpty().take(256)}")
        cause = cause.cause
    }
}.take(MAX_CRASH_CHARS)

/** Pending records survive process death; viewed records survive report Activity recreation. */
internal class CrashReportStore(private val directory: File) {
    private fun valid(id: String): Boolean = runCatching { UUID.fromString(id).toString() == id }.getOrDefault(false)
    private fun record(id: String, suffix: String) = File(directory, "$id.$suffix")
    fun newestPending(): String? = directory.listFiles()?.filter { it.extension == "pending" && valid(it.nameWithoutExtension) }
        ?.maxByOrNull { it.lastModified() }?.nameWithoutExtension

    fun save(text: String, diagnostic: CrashDiagnostic? = null): String {
        val metadata = runCatching {
            diagnostic?.takeIf(CrashDiagnostic::isValid)?.let {
                Json.encodeToString(CrashDiagnostic.serializer(), it).takeIf { json -> json.length <= MAX_DIAGNOSTIC_CHARS }
            }
        }.getOrNull()
        directory.mkdirs()
        val id = UUID.randomUUID().toString()
        val tmp = record(id, "tmp")
        try {
            tmp.bufferedWriter().use { writer ->
                if (metadata != null) {
                    writer.write(DIAGNOSTIC_PREFIX)
                    writer.write(metadata)
                    writer.write("\n")
                }
                writer.write(text.take(MAX_CRASH_CHARS))
            }
            check(tmp.renameTo(record(id, "pending"))) { "Cannot publish crash log" }
        } finally { tmp.delete() }
        // Reserve a slot for the report just published, even if file timestamps tie.
        directory.listFiles()?.filter {
            it.nameWithoutExtension != id &&
                it.extension in setOf("pending", "viewed", "tmp") && valid(it.nameWithoutExtension)
        }?.sortedByDescending { it.lastModified() }?.drop(MAX_CRASH_RECORDS - 1)?.forEach { it.delete() }
        return id
    }

    fun open(id: String): StoredCrashReport? {
        if (!valid(id)) return null
        val seen = record(id, "viewed")
        val pending = record(id, "pending")
        if (!seen.exists() && !pending.renameTo(seen) && !seen.exists()) return null
        return runCatching {
            seen.bufferedReader().use { reader ->
                val diagnostic = reader.readDiagnostic()
                StoredCrashReport(reader.readLog(), diagnostic)
            }
        }.getOrNull()
    }

    private fun BufferedReader.readDiagnostic(): CrashDiagnostic? {
        // Structured records begin with a single versioned JSON line. Leave legacy text untouched.
        mark(DIAGNOSTIC_PREFIX.length + 1)
        for (expected in DIAGNOSTIC_PREFIX) {
            if (read() != expected.code) {
                reset()
                return null
            }
        }

        val header = StringBuilder()
        while (true) {
            val next = read()
            if (next == -1) return null
            if (next == '\n'.code) break
            // Consume an oversized header without keeping it or truncating the following log.
            if (header.length <= MAX_DIAGNOSTIC_CHARS) header.append(next.toChar())
        }
        if (header.length > MAX_DIAGNOSTIC_CHARS) return null
        return runCatching {
            Json.decodeFromString(CrashDiagnostic.serializer(), header.toString()).takeIf(CrashDiagnostic::isValid)
        }.getOrNull()
    }

    private fun BufferedReader.readLog(): String = buildString {
        val buffer = CharArray(DEFAULT_BUFFER_SIZE)
        while (length < MAX_CRASH_CHARS) {
            val count = this@readLog.read(buffer, 0, minOf(buffer.size, MAX_CRASH_CHARS - length))
            if (count == -1) break
            appendRange(buffer, 0, count)
        }
    }

    fun finish(id: String) { if (valid(id)) record(id, "viewed").delete() }
}
