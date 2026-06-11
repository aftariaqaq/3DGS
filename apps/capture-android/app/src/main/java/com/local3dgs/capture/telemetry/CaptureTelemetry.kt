package com.local3dgs.capture.telemetry

import com.local3dgs.capture.camera.CaptureSettings
import com.local3dgs.capture.camera.StabilizationMode
import com.local3dgs.capture.capture.ImuCaptureSnapshot
import com.local3dgs.capture.model.CameraSample

data class CaptureTelemetryStatus(
    val resolutionLabel: String,
    val fpsLabel: String,
    val stabilizationLabel: String,
    val imuLabel: String,
    val timestampLabel: String
)

object CaptureTelemetry {
    private const val WAITING_GRACE_NS = 1_000_000_000L
    private const val STALE_SAMPLE_NS = 1_500_000_000L

    fun evaluate(
        settings: CaptureSettings,
        isRecording: Boolean,
        nowNs: Long,
        imuSnapshot: ImuCaptureSnapshot,
        cameraSamples: List<CameraSample>
    ): CaptureTelemetryStatus {
        return CaptureTelemetryStatus(
            resolutionLabel = "▣ ${settings.width}×${settings.height} 请求",
            fpsLabel = fpsLabel(settings, cameraSamples),
            stabilizationLabel = stabilizationLabel(settings, cameraSamples.lastOrNull()),
            imuLabel = imuLabel(isRecording, nowNs, imuSnapshot),
            timestampLabel = timestampLabel(isRecording, nowNs, imuSnapshot.startedMonotonicNs, cameraSamples)
        )
    }

    private fun fpsLabel(settings: CaptureSettings, cameraSamples: List<CameraSample>): String {
        val recentSamples = cameraSamples.takeLast(30)
        if (recentSamples.size < 2) {
            return "◴ ${settings.fps} FPS 请求"
        }
        val firstNs = recentSamples.first().sensorTimestampNs
        val lastNs = recentSamples.last().sensorTimestampNs
        val durationNs = lastNs - firstNs
        if (durationNs <= 0) {
            return "◴ ${settings.fps} FPS 请求"
        }
        val fps = (recentSamples.size - 1) * 1_000_000_000.0 / durationNs
        return "◴ %.1f FPS".format(fps)
    }

    private fun stabilizationLabel(settings: CaptureSettings, latestCameraSample: CameraSample?): String {
        if (settings.stabilizationMode == StabilizationMode.OFF) {
            return "▥ 防抖: 关闭"
        }
        return when (latestCameraSample?.videoStabilizationMode) {
            "1" -> "▥ 防抖: 开启"
            "0" -> "▥ 防抖: 未启用"
            else -> "▥ 防抖: 请求"
        }
    }

    private fun imuLabel(isRecording: Boolean, nowNs: Long, imuSnapshot: ImuCaptureSnapshot): String {
        if (!isRecording) {
            return "✓ IMU 待采集"
        }
        if (imuSnapshot.imuSamples.isEmpty()) {
            return if (nowNs - imuSnapshot.startedMonotonicNs < WAITING_GRACE_NS) "✓ IMU 等待" else "✓ IMU 异常"
        }
        val latestNs = imuSnapshot.imuSamples.maxOf { it.timestampNs }
        if (nowNs - latestNs > STALE_SAMPLE_NS) {
            return "✓ IMU 异常"
        }
        val sampleTypes = imuSnapshot.imuSamples.map { it.type }.toSet()
        val hasRequiredMotion = "gyro" in sampleTypes && "accelerometer" in sampleTypes
        return if (hasRequiredMotion) "✓ IMU 正常" else "✓ IMU 部分"
    }

    private fun timestampLabel(
        isRecording: Boolean,
        nowNs: Long,
        startedNs: Long,
        cameraSamples: List<CameraSample>
    ): String {
        if (!isRecording) {
            return "◷ 时间戳 待采集"
        }
        val latestNs = cameraSamples.lastOrNull()?.sensorTimestampNs
        if (latestNs == null) {
            return if (nowNs - startedNs < WAITING_GRACE_NS) "◷ 时间戳 等待" else "◷ 时间戳 异常"
        }
        return if (nowNs - latestNs > STALE_SAMPLE_NS) "◷ 时间戳 异常" else "◷ 时间戳 正常"
    }
}
