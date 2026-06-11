package com.local3dgs.capture.export

import com.local3dgs.capture.model.CameraSample
import com.local3dgs.capture.model.FrameTimestamp
import kotlin.math.abs
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable

@Serializable
data class TimestampMappingDiagnostics(
    @SerialName("timestamp_quality") val timestampQuality: String,
    @SerialName("video_frame_count") val videoFrameCount: Int,
    @SerialName("camera_sample_count") val cameraSampleCount: Int,
    @SerialName("mapped_frame_count") val mappedFrameCount: Int,
    @SerialName("unmatched_video_frames") val unmatchedVideoFrames: Int,
    @SerialName("unmatched_camera_samples") val unmatchedCameraSamples: Int,
    val warnings: List<String>
)

data class TimestampMappingResult(
    val frames: List<FrameTimestamp>,
    val cameraSamples: List<CameraSample>,
    val diagnostics: TimestampMappingDiagnostics
)

class FrameTimestampMapper(
    private val maxCountDeltaRatio: Double = 0.05
) {
    fun map(videoPtsUs: List<Long>, cameraSamples: List<CameraSample>): TimestampMappingResult {
        val sortedPts = videoPtsUs.filter { it >= 0 }.sorted()
        val sortedSamples = cameraSamples.sortedBy { it.sensorTimestampNs }
        val mappedCount = minOf(sortedPts.size, sortedSamples.size)
        val warnings = mutableListOf<String>()

        if (sortedPts.isEmpty()) {
            warnings.add("video_pts_missing")
        }
        if (sortedSamples.isEmpty()) {
            warnings.add("camera_samples_missing")
        }
        if (!isNearlySameCount(sortedPts.size, sortedSamples.size)) {
            warnings.add("frame_camera_count_mismatch")
        }

        val frames = (0 until mappedCount).map { index ->
            FrameTimestamp(
                frameIndex = index,
                ptsUs = sortedPts[index],
                sensorTimestampNs = sortedSamples[index].sensorTimestampNs,
                monotonicNs = sortedSamples[index].sensorTimestampNs
            )
        }

        val quality = when {
            frames.isEmpty() -> "estimated"
            warnings.isEmpty() -> "camera2_mapped"
            else -> "camera2_mapped_with_warnings"
        }

        return TimestampMappingResult(
            frames = frames,
            cameraSamples = sortedSamples,
            diagnostics = TimestampMappingDiagnostics(
                timestampQuality = quality,
                videoFrameCount = sortedPts.size,
                cameraSampleCount = sortedSamples.size,
                mappedFrameCount = frames.size,
                unmatchedVideoFrames = (sortedPts.size - mappedCount).coerceAtLeast(0),
                unmatchedCameraSamples = (sortedSamples.size - mappedCount).coerceAtLeast(0),
                warnings = warnings
            )
        )
    }

    private fun isNearlySameCount(videoCount: Int, cameraCount: Int): Boolean {
        if (videoCount == cameraCount) {
            return true
        }
        val larger = maxOf(videoCount, cameraCount)
        if (larger == 0) {
            return true
        }
        return abs(videoCount - cameraCount).toDouble() / larger.toDouble() <= maxCountDeltaRatio
    }
}
