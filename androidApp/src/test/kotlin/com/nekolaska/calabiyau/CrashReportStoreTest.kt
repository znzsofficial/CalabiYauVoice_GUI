package com.nekolaska.calabiyau

import kotlinx.serialization.json.Json
import java.util.UUID
import kotlin.io.path.createTempDirectory
import kotlin.test.*

class CrashReportStoreTest {
    @Test fun legacyReportReopensAcrossOwnersWithoutDiagnostic() {
        val dir = createTempDirectory().toFile()
        try {
            val id = UUID.randomUUID().toString()
            val log = "==== Crash Report ====\r\n旧日志\r\n" + "x".repeat(MAX_CRASH_CHARS)
            dir.resolve("$id.pending").writeText(log)
            val reader = CrashReportStore(dir)
            assertEquals(id, reader.newestPending())
            val expected = StoredCrashReport(log.take(MAX_CRASH_CHARS), null)
            assertEquals(expected, reader.open(id))
            assertNull(reader.newestPending())
            assertEquals(expected, CrashReportStore(dir).open(id))
            reader.finish(id)
            assertNull(reader.open(id))
            assertNull(reader.open("../outside"))
        } finally { dir.deleteRecursively() }
    }

    @Test fun structuredReportReopensAndPrunesTheLogAndDiagnosticTogether() {
        val dir = createTempDirectory().toFile()
        try {
            val writer = CrashReportStore(dir)
            val diagnostic = assertNotNull(capture(IllegalStateException()))
            val log = "Local report\r\n" + "文".repeat(MAX_CRASH_CHARS)
            val id = writer.save(log, diagnostic)
            assertEquals(listOf("$id.pending"), dir.list()?.toList())

            val expected = StoredCrashReport(log.take(MAX_CRASH_CHARS), diagnostic)
            assertEquals(expected, CrashReportStore(dir).open(id))
            assertEquals(listOf("$id.viewed"), dir.list()?.toList())
            assertEquals(expected, CrashReportStore(dir).open(id))

            val viewed = dir.resolve("$id.viewed")
            assertTrue(viewed.setLastModified(viewed.lastModified() - 60_000L))
            repeat(4) { writer.save("Report $it", diagnostic) }
            assertEquals(4, dir.list()?.size)
            assertNull(writer.open(id))
        } finally { dir.deleteRecursively() }
    }

    @Test fun invalidAndOversizedMetadataLeaveTheRawLogAvailable() {
        val dir = createTempDirectory().toFile()
        try {
            val store = CrashReportStore(dir)
            val diagnostic = assertNotNull(capture(IllegalStateException()))
            val log = "私有日志\r\n".padEnd(MAX_CRASH_CHARS, 'x')
            val expected = StoredCrashReport(log, null)

            val rawOnly = store.save(log, diagnostic.copy(androidApi = 0))
            assertEquals(log, dir.resolve("$rawOnly.pending").readText())
            assertEquals(expected, store.open(rawOnly))

            val id = store.save(log, diagnostic)
            val pending = dir.resolve("$id.pending")
            val header = assertNotNull(pending.bufferedReader().use { it.readLine() })
            val prefix = header.substringBefore('{')
            val unknownSchema = header.replaceFirst("\"schema\":1", "\"schema\":2")
            pending.writeText("$unknownSchema\n$log")
            assertEquals(expected, store.open(id))

            val viewed = dir.resolve("$id.viewed")
            viewed.writeText("$prefix{\n$log")
            assertEquals(expected, store.open(id))
            val oversized = "x".repeat(5 * 1024)
            viewed.writeText("$prefix$oversized\n$log")
            assertEquals(expected, store.open(id))
        } finally { dir.deleteRecursively() }
    }

    @Test fun diagnosticUsesOnlyBuildCauseAndValidFrameCoordinates() {
        val path = "C:/Users/alice/private/Source.kt"
        val cause = IllegalStateException("https://example.test/path?private=value").apply {
            stackTrace = arrayOf(
                StackTraceElement("a.invalid/path", "run", path, 42),
                StackTraceElement("a.B", "invalid method", path, 42),
                StackTraceElement("a.B\$Nested", "<init>", path, -2),
                StackTraceElement("a.B", "run-name", path, 42),
                StackTraceElement("a.B", "<clinit>", path, 1_000_001),
            )
        }
        val diagnostic = assertNotNull(capture(RuntimeException("private outer message", cause)))
        val expected = Json.parseToJsonElement(
            """
            {
                "schema": 1, "versionName": "2.3.4", "versionCode": 71, "androidApi": 37,
                "exception": "java.lang.IllegalStateException",
                "frames": [
                    {"className": "a.B${'$'}Nested", "methodName": "<init>", "line": 0},
                    {"className": "a.B", "methodName": "run-name", "line": 42},
                    {"className": "a.B", "methodName": "<clinit>", "line": 0}
                ]
            }
            """.trimIndent()
        )
        assertEquals(expected, Json.parseToJsonElement(Json.encodeToString(CrashDiagnostic.serializer(), diagnostic)))
    }

    @Test fun diagnosticCapsFramesAndSettingsCrashStaysLocal() {
        val failure = IllegalStateException().apply {
            stackTrace = Array(13) { index -> StackTraceElement("a.B", "run", null, index) }
        }
        assertEquals((0 until 12).toList(), assertNotNull(capture(failure)).frames.map { it.line })
        failure.stackTrace = emptyArray()
        assertTrue(assertNotNull(capture(failure)).frames.isEmpty())
        assertNull(capture(SettingsTestCrash()))
        assertNull(capture(IllegalStateException("wrapper", SettingsTestCrash())))
        assertNull(CrashDiagnostic.capture(failure, "2.3.4-debug", 71, 37))
    }

    @Test fun cyclicCausesAreBoundedAndNotDuplicated() {
        val a = Exception("unique-first")
        val b = IllegalStateException("unique-second", a)
        a.initCause(b)
        val trace = boundedStackTrace(a)
        assertEquals(1, Regex("unique-second").findAll(trace).count())
        assertTrue("[circular cause]" in trace)
        assertEquals(b.javaClass.name, capture(a)?.exception)
    }

    private fun capture(failure: Throwable): CrashDiagnostic? = CrashDiagnostic.capture(failure, "2.3.4", 71, 37)
}
