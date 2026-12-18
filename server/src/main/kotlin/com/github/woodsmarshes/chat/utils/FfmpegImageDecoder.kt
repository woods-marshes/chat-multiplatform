package com.github.woodsmarshes.chat.utils

import java.io.File
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledFuture
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Decodes image formats that JDK ImageIO cannot read (HEIC/HEIF, AVIF, WebP)
 * through a managed ffmpeg subprocess. Subprocess isolation keeps native
 * decoder failures away from the JVM, and every process is bounded by a
 * hard wall-clock deadline.
 */
object FfmpegImageDecoder {
    /** Upper bound for the temporary decoded frame written by ffmpeg. */
    const val MAX_OUTPUT_BYTES: Long = 64L * 1024 * 1024

    enum class FailureReason {
        UNSUPPORTED,
        OUTPUT_EXCEEDED,
        TIMED_OUT,
        LAUNCH_FAILED,
        INTERRUPTED,
    }

    sealed interface ProbeResult {
        data class Dimensions(
            val width: Int,
            val height: Int,
        ) : ProbeResult

        data class Failure(
            val reason: FailureReason,
        ) : ProbeResult
    }

    /** Bounded wait for a forcibly destroyed process to reap OS resources. */
    private const val PROCESS_EXIT_CONFIRM_MS = 5_000L

    private val watchdogExecutor =
        Executors.newSingleThreadScheduledExecutor { runnable ->
            Thread(runnable, "ffmpeg-image-watchdog").apply { isDaemon = true }
        }

    fun probe(
        input: File,
        timeoutMs: Long,
    ): ProbeResult = probe(input, timeoutMs) { FfmpegExecutableResolver.resolve() }

    internal fun probe(
        input: File,
        timeoutMs: Long,
        executableResolver: () -> String,
    ): ProbeResult {
        if (timeoutMs <= 0L) return ProbeResult.Failure(FailureReason.TIMED_OUT)
        val ffmpegPath =
            try {
                executableResolver()
            } catch (e: Exception) {
                return ProbeResult.Failure(FailureReason.LAUNCH_FAILED)
            }
        val process =
            try {
                ProcessBuilder(ffmpegPath, "-hide_banner", "-nostdin", "-i", input.absolutePath)
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .start()
            } catch (e: Exception) {
                return ProbeResult.Failure(FailureReason.LAUNCH_FAILED)
            }
        val killedByWatchdog = AtomicBoolean(false)
        var watchdog: ScheduledFuture<*>? = null
        return try {
            watchdog =
                watchdogExecutor.schedule(
                    {
                        killedByWatchdog.set(true)
                        process.destroyForcibly()
                    },
                    timeoutMs,
                    TimeUnit.MILLISECONDS,
                )
            val report =
                try {
                    MediaProbe.readBounded(process.errorStream, MediaProbe.MAX_REPORT_BYTES)
                } catch (e: Exception) {
                    if (killedByWatchdog.get()) {
                        confirmProcessExit(process)
                        return ProbeResult.Failure(FailureReason.TIMED_OUT)
                    }
                    confirmProcessExit(process)
                    return ProbeResult.Failure(FailureReason.LAUNCH_FAILED)
                }
            when {
                report == null -> {
                    confirmProcessExit(process)
                    ProbeResult.Failure(FailureReason.OUTPUT_EXCEEDED)
                }

                killedByWatchdog.get() -> {
                    confirmProcessExit(process)
                    ProbeResult.Failure(FailureReason.TIMED_OUT)
                }

                else -> {
                    val exited =
                        try {
                            process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
                        } catch (e: InterruptedException) {
                            Thread.currentThread().interrupt()
                            confirmProcessExit(process)
                            return ProbeResult.Failure(FailureReason.INTERRUPTED)
                        }
                    if (killedByWatchdog.get() || !exited) {
                        confirmProcessExit(process)
                        ProbeResult.Failure(FailureReason.TIMED_OUT)
                    } else {
                        parseDimensions(report.decodeToString())
                            ?.let { (width, height) -> ProbeResult.Dimensions(width, height) }
                            ?: ProbeResult.Failure(FailureReason.UNSUPPORTED)
                    }
                }
            }
        } finally {
            watchdog?.cancel(false)
            if (process.isAlive) confirmProcessExit(process) else process.destroy()
        }
    }

    /**
     * Decodes the first frame of [input] into [output] (PNG or JPEG, selected
     * by the output extension). True when ffmpeg exited cleanly and produced a
     * non-empty file within [MAX_OUTPUT_BYTES].
     */
    fun decode(
        input: File,
        output: File,
        timeoutMs: Long,
    ): Boolean = decode(input, output, timeoutMs, MAX_OUTPUT_BYTES) { FfmpegExecutableResolver.resolve() }

    internal fun decode(
        input: File,
        output: File,
        timeoutMs: Long,
        maxOutputBytes: Long = MAX_OUTPUT_BYTES,
        executableResolver: () -> String,
    ): Boolean {
        if (timeoutMs <= 0L || maxOutputBytes <= 0L) return false
        val ffmpegPath =
            try {
                executableResolver()
            } catch (e: Exception) {
                return false
            }
        val process =
            try {
                ProcessBuilder(
                    ffmpegPath,
                    "-y",
                    "-hide_banner",
                    "-nostdin",
                    "-loglevel",
                    "error",
                    "-i",
                    input.absolutePath,
                    "-frames:v",
                    "1",
                    output.absolutePath,
                ).redirectErrorStream(true)
                    // Discarding merged output prevents a full stderr pipe from blocking ffmpeg.
                    .redirectOutput(ProcessBuilder.Redirect.DISCARD)
                    .start()
            } catch (e: Exception) {
                return false
            }
        return try {
            val exited =
                try {
                    process.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
                } catch (e: InterruptedException) {
                    Thread.currentThread().interrupt()
                    confirmProcessExit(process)
                    return false
                }
            if (!exited) {
                confirmProcessExit(process)
                false
            } else {
                process.exitValue() == 0 &&
                    output.isFile &&
                    output.length() in 1..maxOutputBytes
            }
        } finally {
            if (process.isAlive) confirmProcessExit(process) else process.destroy()
        }
    }

    internal fun parseDimensions(report: String): Pair<Int, Int>? {
        val videoLine = report.lineSequence().firstOrNull { "Video:" in it } ?: return null
        val details = videoLine.substringAfter("Video:")
        // Width starts with 1-9 so codec fourcc hex like "0x31637668" cannot match.
        val size =
            Regex("(?<![0-9A-Za-z])([1-9]\\d{0,9})x([1-9]\\d{0,9})(?![0-9A-Za-z])")
                .find(details)
                ?: return null
        val width = size.groupValues[1].toIntOrNull() ?: return null
        val height = size.groupValues[2].toIntOrNull() ?: return null
        if (width <= 0 || height <= 0) return null
        return width to height
    }

    private fun confirmProcessExit(process: Process) {
        process.destroyForcibly()
        try {
            process.waitFor(PROCESS_EXIT_CONFIRM_MS, TimeUnit.MILLISECONDS)
        } catch (e: InterruptedException) {
            Thread.currentThread().interrupt()
        }
    }
}
