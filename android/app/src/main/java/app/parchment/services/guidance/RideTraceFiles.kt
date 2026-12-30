package app.parchment.services.guidance

import android.content.Context
import app.parchment.lib.guidance.RideTraceRecorder
import java.io.File

private const val KEPT = 10

/**
 * Debug builds: each ride's trace as `files/ride-traces/ride-{epoch ms}.jsonl`, the latest [KEPT] kept. Pull them with
 * `adb shell run-as app.parchment.debug cat files/ride-traces/<name>` to replay in `RideReplayTest`.
 */
class RideTraceFiles(context: Context) {
    private val dir = File(context.filesDir, "ride-traces")

    fun open(): RideTraceRecorder? = runCatching {
        dir.mkdirs()
        dir.listFiles()?.sortedByDescending { it.name }?.drop(KEPT - 1)?.forEach { it.delete() }
        val out = File(dir, "ride-${System.currentTimeMillis()}.jsonl").bufferedWriter()
        RideTraceRecorder(write = { line -> runCatching { out.appendLine(line) } }, finish = { runCatching { out.close() } })
    }.getOrNull()
}
