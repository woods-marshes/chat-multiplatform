package com.github.woodsmarshes.chat.utils

import java.io.File
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNull

class FfmpegImageDecoderTest {
    @Test
    fun parsesDimensionsFromHeicProbeReport() {
        val report =
            """
            Input #0, mov,mp4,m4a,3gp,3g2,mj2, from '/tmp/upload_problem.heic':
              Metadata:
                major_brand     : heic
                minor_version   : 0
                compatible_brands: mif1heicmiaf
              Duration: N/A, start: 0.000000, bitrate: N/A
              Stream #0:0[0x1]: Video: hevc (Main) (hvc1 / 0x31637668), yuv420p(tv), 1206x600, 1 fps, 1 tbr, 1 tbn (default)
            At least one output file must be specified
            """.trimIndent()

        assertEquals(1206 to 600, FfmpegImageDecoder.parseDimensions(report))
    }

    @Test
    fun parsesSmallDimensionsAndIgnoresCodecHex() {
        val report = "Stream #0:0[0x1]: Video: hevc (hvc1 / 0x10), yuv420p, 8x9, 1 fps"

        assertEquals(8 to 9, FfmpegImageDecoder.parseDimensions(report))
    }

    @Test
    fun rejectsReportsWithoutImageDimensions() {
        assertNull(FfmpegImageDecoder.parseDimensions("Invalid data found when processing input"))
        assertNull(FfmpegImageDecoder.parseDimensions("Stream #0:0: Audio: aac (LC), 44100 Hz, mono"))
    }

    @Test
    fun probeReturnsLaunchFailedWhenExecutableResolutionFails() {
        val outcome =
            FfmpegImageDecoder.probe(
                input = File("dummy.heic"),
                timeoutMs = 5_000L,
                executableResolver = { throw IllegalStateException("Missing ffmpeg") },
            )

        assertEquals(FfmpegImageDecoder.ProbeResult.Failure(FfmpegImageDecoder.FailureReason.LAUNCH_FAILED), outcome)
    }

    @Test
    fun probeReturnsTimedOutWhenBudgetIsNonPositive() {
        val outcome =
            FfmpegImageDecoder.probe(
                input = File("dummy.heic"),
                timeoutMs = 0L,
                executableResolver = { "ffmpeg" },
            )

        assertEquals(FfmpegImageDecoder.ProbeResult.Failure(FfmpegImageDecoder.FailureReason.TIMED_OUT), outcome)
    }

    @Test
    fun decodeReturnsFalseWhenExecutableResolutionFails() {
        val decoded =
            FfmpegImageDecoder.decode(
                input = File("input.heic"),
                output = File("output.jpg"),
                timeoutMs = 5_000L,
                executableResolver = { throw IllegalStateException("Missing ffmpeg") },
            )

        assertFalse(decoded)
    }

    @Test
    fun decodeReturnsFalseWhenBudgetIsNonPositive() {
        val decoded =
            FfmpegImageDecoder.decode(
                input = File("input.heic"),
                output = File("output.jpg"),
                timeoutMs = 0L,
                executableResolver = { "ffmpeg" },
            )

        assertFalse(decoded)
    }
}
