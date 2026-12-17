package com.nekolaska.calabiyau.core.export

import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import kotlin.io.path.createTempDirectory
import kotlin.test.*

class CsvSnapshotStoreTest {
    private val root = createTempDirectory("csv-test").toFile()
    private val store = CsvSnapshotStore(root)

    @AfterTest fun cleanup() {
        root.deleteRecursively()
    }

    @Test fun restoredTokenStreamsOriginalBytesOnce() {
        val token = CsvSnapshotStore.newToken()
        val csv = csvText(listOf(listOf("角色", "阵营"), listOf("白墨", "进攻方")))
        store.create(token, csv)
        val output = ByteArrayOutputStream()
        CsvSnapshotStore(root).consume(token) { output }
        assertContentEquals(csv.toByteArray(), output.toByteArray())
        assertFailsWith<IllegalStateException> { store.consume(token) { error("must not open") } }
    }

    @Test fun cancellationAndProviderFailureCleanUp() {
        val cancelled = CsvSnapshotStore.newToken()
        val failed = CsvSnapshotStore.newToken()
        store.create(cancelled, "A")
        store.create(failed, "B")
        store.discard(cancelled)
        assertFailsWith<IOException> { store.consume(failed) { throw IOException("no destination") } }
        assertTrue(root.walkTopDown().none { it.isFile })
    }

    @Test fun invalidTokenCannotTouchAnUnrelatedFile() {
        val other = File(root, "other").apply { writeText("keep") }
        for (invalid in listOf("../other", other.absolutePath, "", "a".repeat(33))) {
            assertFailsWith<IllegalArgumentException> { store.discard(invalid) }
            assertFailsWith<IllegalArgumentException> { store.create(invalid, "replace") }
        }
        assertEquals("keep", other.readText())
    }

    @Test fun expiredSnapshotsAreNeverWrittenAndPrunedSelectively() {
        val stale = CsvSnapshotStore.newToken()
        val pending = CsvSnapshotStore.newToken()
        val expired = CsvSnapshotStore.newToken()
        for (token in listOf(stale, pending, expired)) store.create(token, "data")
        val files = root.walkTopDown().filter { it.isFile }.associateBy { it.name }
        assertTrue(files.getValue(stale).setLastModified(1000))
        assertTrue(files.getValue(expired).setLastModified(1000))
        var opened = false
        assertFailsWith<IllegalStateException> {
            store.consume(expired) { opened = true; ByteArrayOutputStream() }
        }
        assertFalse(opened)
        store.prune()
        assertFalse(files.getValue(stale).exists())
        assertFalse(files.getValue(expired).exists())
        assertTrue(files.getValue(pending).exists())
    }
}
