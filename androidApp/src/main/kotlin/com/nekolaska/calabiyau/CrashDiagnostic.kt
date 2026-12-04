package com.nekolaska.calabiyau

import kotlinx.serialization.Required
import kotlinx.serialization.Serializable
import java.util.IdentityHashMap

private const val DIAGNOSTIC_SCHEMA = 1
private const val MAX_CAUSES = 24
private const val MAX_SCANNED_FRAMES = 96
private const val MAX_FRAMES = 12
private const val MAX_LINE = 1_000_000

private val versionPattern = Regex("""[0-9]{1,3}\.[0-9]{1,3}\.[0-9]{1,3}""")
private val classPattern = Regex("[A-Za-z0-9_$.]{1,160}")
private val methodPattern = Regex("[A-Za-z0-9_$-]{1,100}|<init>|<clinit>")

/** The only crash fields eligible for submission after consent. */
@Serializable
internal data class CrashDiagnostic(
    @Required val schema: Int = DIAGNOSTIC_SCHEMA,
    val versionName: String,
    val versionCode: Int,
    val androidApi: Int,
    val exception: String,
    val frames: List<Frame>,
) {
    fun isValid(): Boolean =
        schema == DIAGNOSTIC_SCHEMA && versionPattern.matches(versionName) && versionCode > 0 &&
            androidApi in 1..1000 && classPattern.matches(exception) &&
            frames.size <= MAX_FRAMES && frames.all(Frame::isValid)

    @Serializable
    data class Frame(val className: String, val methodName: String, val line: Int) {
        fun isValid(): Boolean =
            classPattern.matches(className) && methodPattern.matches(methodName) && line in 0..MAX_LINE
    }

    companion object {
        fun capture(failure: Throwable, versionName: String, versionCode: Int, androidApi: Int): CrashDiagnostic? {
            val cause = diagnosticCause(failure) ?: return null
            val frames = cause.stackTrace.asSequence()
                .take(MAX_SCANNED_FRAMES)
                .map { frame ->
                    Frame(frame.className, frame.methodName, frame.lineNumber.takeIf { it in 1..MAX_LINE } ?: 0)
                }
                .filter(Frame::isValid)
                .take(MAX_FRAMES)
                .toList()
            return CrashDiagnostic(
                versionName = versionName,
                versionCode = versionCode,
                androidApi = androidApi,
                exception = cause.javaClass.name,
                frames = frames,
            ).takeIf(CrashDiagnostic::isValid)
        }

        private fun diagnosticCause(failure: Throwable): Throwable? {
            val seen = IdentityHashMap<Throwable, Boolean>()
            var current = failure
            while (true) {
                if (current is SettingsTestCrash) return null
                seen[current] = true
                if (seen.size >= MAX_CAUSES) return current
                val next = current.cause ?: return current
                if (seen.containsKey(next)) return current
                current = next
            }
        }
    }
}

internal class SettingsTestCrash : RuntimeException("手动触发的测试崩溃 - CrashHandler 功能验证")
