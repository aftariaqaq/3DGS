package com.local3dgs.capture

import com.local3dgs.capture.capture.ImuCaptureSnapshot
import com.local3dgs.capture.capture.LastCaptureStore
import com.local3dgs.capture.capture.RecordedVideo
import com.local3dgs.capture.model.CameraSample
import com.local3dgs.capture.model.CaptureEvent
import com.local3dgs.capture.model.ImuSample
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Test

class LastCaptureStoreTest {
    @Test
    fun persistsAndRestoresRecordedVideoAndSensorSnapshot() {
        val root = kotlin.io.path.createTempDirectory(prefix = "last-capture-store").toFile()
        val video = File(root, "recording.mp4").apply { writeBytes(byteArrayOf(1, 2, 3)) }
        val store = LastCaptureStore(root)

        store.save(
            snapshot = ImuCaptureSnapshot(
                startedMonotonicNs = 10,
                stoppedMonotonicNs = 20,
                imuSamples = listOf(ImuSample(type = "gyro", timestampNs = 11, x = 1f, y = 2f, z = 3f)),
                events = listOf(CaptureEvent(timestampNs = 10, type = "capture_started"))
            ),
            recordedVideo = RecordedVideo(
                file = video,
                width = 1920,
                height = 1080,
                fps = 30,
                bitrateBps = 40_000_000,
                codec = "video/avc",
                cameraId = "0",
                lensFacing = "back",
                sensorOrientationDegrees = 90,
                stabilizationMode = "on_if_needed",
                focusMode = "continuous",
                cameraSamples = listOf(CameraSample(sensorTimestampNs = 12))
            )
        )

        val restored = store.load()

        assertNotNull(restored)
        requireNotNull(restored)
        assertEquals(video.absolutePath, restored.recordedVideo.file.absolutePath)
        assertEquals(1920, restored.recordedVideo.width)
        assertEquals(1, restored.recordedVideo.cameraSamples.size)
        assertEquals(1, restored.snapshot.imuSamples.size)
        assertEquals("capture_started", restored.snapshot.events.single().type)

        root.deleteRecursively()
    }
}
