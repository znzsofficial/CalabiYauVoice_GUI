package com.nekolaska.calabiyau.feature.tools

import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import kotlin.test.*
import kotlinx.coroutines.*

class ToolTaskRunnerTest {
    @Test fun repeatedActionsAreNotQueuedAndCancellationReleasesOnlyItsEditor() = runBlocking {
        val events = mutableListOf<String>()
        val audio = ToolTaskRunner { events += "audio:$it" }
        val image = ToolTaskRunner { events += "image:$it" }
        val fail: (Exception) -> Unit = { throw AssertionError(it) }
        val edit = audio.start(this, fail) { awaitCancellation() }
        val export = image.start(this, fail) { awaitCancellation() }
        audio.start(this, fail) { events += "duplicate" }.join()
        edit.cancelAndJoin()
        audio.start(this, fail) { events += "retry" }.join()
        image.start(this, fail) { events += "duplicate" }.join()
        export.cancelAndJoin()
        assertEquals(listOf("audio:true", "image:true", "audio:false", "audio:true", "retry", "audio:false", "image:false"), events)
    }

    @Test fun cancelledOwnerRejectsLatePickAndIoFailureAllowsRetry() = runBlocking {
        val events = mutableListOf<String>()
        val runner = ToolTaskRunner { events += "busy:$it" }
        val closed = CoroutineScope(coroutineContext + Job()).also { it.cancel() }
        val failure: (Exception) -> Unit = { events += it.javaClass.simpleName }
        runner.start(closed, failure) { events += "late" }.join()
        runner.start(this, failure) { withToolIo { throw IOException() } }.join()
        runner.start(this, failure) { events += "retry" }.join()
        assertEquals(listOf("busy:true", "IOException", "busy:false", "busy:true", "retry", "busy:false"), events)
    }

    @Test fun cancellationDuringLastRenameRollsBackOnlyNewMembers() = runBlocking {
        val dir = Files.createTempDirectory("tool-grid").toFile()
        try {
            val original = dir.resolve("tile.png").apply { writeText("original") }
            val job = launch {
                val owner = currentCoroutineContext().job
                withToolIo {
                    var published = 0
                    ToolOutputBatch { from, to ->
                        Files.move(from.toPath(), to.toPath(), REPLACE_EXISTING)
                        if (++published == 2) owner.cancel()
                    }.use { batch ->
                        batch.stage(original) { it.writeText("first") }
                        batch.stage(original) { it.writeText("second") }
                        batch.commit()
                    }
                }
            }
            job.join()
            assertTrue(job.isCancelled)
            assertEquals(listOf(original), dir.listFiles()!!.toList())
            assertEquals("original", original.readText())
        } finally { dir.deleteRecursively() }
    }
}
