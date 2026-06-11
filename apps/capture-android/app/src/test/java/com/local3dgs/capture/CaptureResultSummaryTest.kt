package com.local3dgs.capture

import com.local3dgs.capture.camera.CaptureSettings
import com.local3dgs.capture.capture.ImuCaptureSnapshot
import com.local3dgs.capture.capture.RecordedVideo
import com.local3dgs.capture.model.CameraSample
import com.local3dgs.capture.model.CaptureEvent
import com.local3dgs.capture.model.ImuSample
import com.local3dgs.capture.result.CaptureResultSummary
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class CaptureResultSummaryTest {
    @Test
    fun usesRecordedArtifactsForResultPageValues() {
        val video = kotlin.io.path.createTempFile(prefix = "result-summary", suffix = ".mp4").toFile()
        video.writeBytes(ByteArray(2_500_000))

        val summary = CaptureResultSummary.from(
            snapshot = ImuCaptureSnapshot(
                startedMonotonicNs = 0,
                stoppedMonotonicNs = 2_000_000_000,
                imuSamples = listOf(ImuSample(type = "gyro", timestampNs = 1, x = 0f, y = 0f, z = 0f)),
                events = listOf(CaptureEvent(timestampNs = 0, type = "capture_started"))
            ),
            recordedVideo = RecordedVideo(
                file = video,
                width = 2560,
                height = 1440,
                fps = 60,
                bitrateBps = 120_000_000,
                codec = "video/avc",
                cameraId = "0",
                lensFacing = "back",
                sensorOrientationDegrees = 90,
                stabilizationMode = "on_if_needed",
                focusMode = "continuous",
                cameraSamples = listOf(CameraSample(sensorTimestampNs = 10), CameraSample(sensorTimestampNs = 20))
            ),
            settings = CaptureSettings.defaults(),
            videoPtsReader = { listOf(0, 16_666) }
        )

        assertTrue(summary.hasCapture)
        assertEquals("00:02", summary.durationText)
        assertEquals("2", summary.frameCountText)
        assertEquals("实际 PTS 帧", summary.frameCountDetail)
        assertEquals(2, summary.videoFrameCount)
        assertEquals(2, summary.cameraSampleCount)
        assertEquals(2, summary.mappedFrameCount)
        assertEquals(100.0, summary.timestampRatio, 0.01)
        assertEquals("camera2_mapped", summary.timestampQuality)
        assertEquals("1", summary.imuSampleText)
        assertEquals("2", summary.cameraSampleText)
        assertTrue(summary.files.first { it.name == "video.mp4" }.available)
        assertTrue(summary.files.first { it.name == "video.mp4" }.detail.contains("2.4 MB"))
        assertTrue(summary.files.first { it.name == "camera_samples.jsonl" }.available)
        assertTrue(summary.files.first { it.name == "timestamp_diagnostics.json" }.available)

        video.delete()
    }

    @Test
    fun reportsUnavailableFilesBeforeCapture() {
        val summary = CaptureResultSummary.from(
            snapshot = ImuCaptureSnapshot(0, 0, emptyList(), emptyList()),
            recordedVideo = null,
            settings = CaptureSettings.defaults(),
            videoPtsReader = { emptyList() }
        )

        assertFalse(summary.hasCapture)
        assertEquals("0", summary.frameCountText)
        assertEquals("等待采集", summary.frameCountDetail)
        assertTrue(summary.files.none { it.available })
    }

    @Test
    fun exposesRealPtsDiagnosticsForMismatchedCameraSamples() {
        val video = kotlin.io.path.createTempFile(prefix = "result-summary-mismatch", suffix = ".mp4").toFile()
        video.writeBytes(ByteArray(32))

        val summary = CaptureResultSummary.from(
            snapshot = ImuCaptureSnapshot(
                startedMonotonicNs = 0,
                stoppedMonotonicNs = 1_000_000_000,
                imuSamples = emptyList(),
                events = emptyList()
            ),
            recordedVideo = RecordedVideo(
                file = video,
                width = 1920,
                height = 1080,
                fps = 30,
                bitrateBps = 120_000_000,
                codec = "video/avc",
                cameraId = "0",
                lensFacing = "back",
                sensorOrientationDegrees = 90,
                stabilizationMode = "off",
                focusMode = "continuous",
                cameraSamples = listOf(CameraSample(sensorTimestampNs = 10), CameraSample(sensorTimestampNs = 20))
            ),
            settings = CaptureSettings.defaults(),
            videoPtsReader = { listOf(0, 33_333, 66_666) }
        )

        assertEquals(3, summary.videoFrameCount)
        assertEquals(2, summary.cameraSampleCount)
        assertEquals(2, summary.mappedFrameCount)
        assertEquals(66.67, summary.timestampRatio, 0.01)
        assertEquals("camera2_mapped_with_warnings", summary.timestampQuality)

        video.delete()
    }
}
