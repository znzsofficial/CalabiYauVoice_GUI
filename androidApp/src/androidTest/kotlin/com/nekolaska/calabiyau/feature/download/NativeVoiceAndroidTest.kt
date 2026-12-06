package com.nekolaska.calabiyau.feature.download

import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import data.NativeVoiceRepository
import java.io.File
import java.util.UUID
import kotlinx.coroutines.runBlocking
import kotlinx.serialization.json.JsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith

/** Exercises the Android SAX implementation via the normal repository read. */
@RunWith(AndroidJUnit4::class)
class NativeVoiceAndroidTest {
    @Test fun parsesVoiceHeadingsAndMultilingualPositions() = runBlocking {
        val context = InstrumentationRegistry.getInstrumentation().targetContext
        val directory = File(context.cacheDir, "voice-parser-test-${UUID.randomUUID()}")
        assertTrue(directory.mkdir())
        try {
            val tree = """<root><h level="2">== 问候 ==</h><template><title>语音台词</title>
                <part><name>ja</name><value>1</value></part>
                <part><name index="1"/><value>见面</value></part>
                <part><name index="2"/><value>File:问候.mp3</value></part>
                <part><name index="3"/><value>今天见！</value></part>
                <part><name index="5"/><value>またね！</value></part>
                </template></root>""".trimIndent()
            var requests = 0
            val repository = NativeVoiceRepository(directory) { _, _ ->
                requests++
                """{"parse":{"title":"星绘/语音台词","parsetree":{"*":${JsonPrimitive(tree)}}}}"""
            }
            val section = repository.sections("星绘").single()
            assertEquals("问候", section.title)
            val line = section.lines.single()
            assertEquals("见面", line.category)
            assertEquals("问候.mp3", line.cnAudio)
            assertEquals("今天见！", line.cnText)
            assertEquals("またね！", line.jpText)
            assertEquals(1, requests)
        } finally {
            directory.deleteRecursively()
        }
    }
}
