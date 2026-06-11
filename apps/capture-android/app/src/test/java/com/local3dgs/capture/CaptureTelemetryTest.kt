package com.local3dgs.capture

import com.local3dgs.capture.camera.CaptureSettings
import com.local3dgs.capture.camera.StabilizationMode
import com.local3dgs.capture.capture.ImuCaptureSnapshot
import com.local3dgs.capture.model.CameraSample
import com.local3dgs.capture.model.ImuSample
import com.local3dgs.capture.telemetry.CaptureTelemetry
import org.junit.Assert.assertEquals
import org.junit.Test

class CaptureTelemetryTest {
    @Test
    fun reportsWaitingSensorsWhenRecordingJustStarted() {
        val status = CaptureTelemetry.evaluate(
            settings = CaptureSettings.defaults(),
            isRecording = true,
            nowNs = 1_000_000_000,
            imuSnapshot = imuSnapshot(startedNs = 900_000_000),
            cameraSamples = emptyList()
        )

        assertEquals("✓ IMU 等待", status.imuLabel)
        assertEquals("◷ 时间戳 等待", status.timestampLabel)
        assertEquals("◴ 30 FPS 请求", status.fpsLabel)
    }

    @Test
    fun reportsLiveTelemetryFromRecentSamples() {
        val status = CaptureTelemetry.evaluate(
            settings = CaptureSettings.defaults().copy(stabilizationMode = StabilizationMode.ON_IF_NEEDED),
            isRecording = true,
            nowNs = 2_000_000_000,
            imuSnapshot = imuSnapshot(
                startedNs = 1_000_000_000,
                samples = listOf(
                    imu("gyro", 1_950_000_000),
                    imu("accelerometer", 1_960_000_000),
                    imu("rotation_vector", 1_970_000_000)
                )
            ),
            cameraSamples = listOf(
                camera(1_900_000_000, stabilization = "1"),
                camera(1_933_333_333, stabilization = "1"),
                camera(1_966_666_666, stabilization = "1")
            )
        )

        assertEquals("✓ IMU 正常", status.imuLabel)
        assertEquals("◷ 时间戳 正常", status.timestampLabel)
        assertEquals("◴ 30.0 FPS", status.fpsLabel)
        assertEquals("▥ 防抖: 开启", status.stabilizationLabel)
    }

    @Test
    fun reportsStaleTelemetryAsAbnormal() {
        val status = CaptureTelemetry.evaluate(
            settings = CaptureSettings.defaults(),
            isRecording = true,
            nowNs = 4_000_000_000,
            imuSnapshot = imuSnapshot(
                startedNs = 1_000_000_000,
                samples = listOf(imu("gyro", 1_000_000_000), imu("accelerometer", 1_100_000_000))
            ),
            cameraSamples = listOf(camera(1_000_000_000), camera(1_033_333_333))
        )

        assertEquals("✓ IMU 异常", status.imuLabel)
        assertEquals("◷ 时间戳 异常", status.timestampLabel)
    }

    private fun imuSnapshot(startedNs: Long, samples: List<ImuSample> = emptyList()): ImuCaptureSnapshot {
        return ImuCaptureSnapshot(
            startedMonotonicNs = startedNs,
            stoppedMonotonicNs = startedNs,
            imuSamples = samples,
            events = emptyList()
        )
    }

    private fun imu(type: String, timestampNs: Long): ImuSample {
        return ImuSample(type = type, timestampNs = timestampNs, x = 0f, y = 0f, z = 0f)
    }

    private fun camera(timestampNs: Long, stabilization: String? = null): CameraSample {
        return CameraSample(sensorTimestampNs = timestampNs, videoStabilizationMode = stabilization)
    }
}
