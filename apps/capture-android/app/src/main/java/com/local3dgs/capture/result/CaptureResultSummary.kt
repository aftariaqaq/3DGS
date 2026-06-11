package com.local3dgs.capture.result

import com.local3dgs.capture.camera.CaptureSettings
import com.local3dgs.capture.capture.ImuCaptureSnapshot
import com.local3dgs.capture.capture.RecordedVideo
import com.local3dgs.capture.export.FrameTimestampMapper
import com.local3dgs.capture.export.VideoPtsReader
import java.io.File

data class ResultFileStatus(
    val icon: String,
    val name: String,
    val detail: String,
    val available: Boolean
)

data class CaptureResultSummary(
    val hasCapture: Boolean,
    val durationText: String,
    val frameCountText: String,
    val frameCountDetail: String,
    val videoFrameCount: Int,
    val imuSampleCount: Int,
    val cameraSampleCount: Int,
    val mappedFrameCount: Int,
    val timestampRatio: Double,
    val timestampQuality: String,
    val imuSampleText: String,
    val cameraSampleText: String,
    val files: List<ResultFileStatus>
) {
    companion object {
        fun from(
            snapshot: ImuCaptureSnapshot,
            recordedVideo: RecordedVideo?,
            settings: CaptureSettings,
            videoPtsReader: (File) -> List<Long> = VideoPtsReader::readPtsUs
        ): CaptureResultSummary {
            val hasVideo = recordedVideo?.file?.let { it.exists() && it.length() > 0 } == true
            val videoPts = if (hasVideo) {
                runCatching { videoPtsReader(requireNotNull(recordedVideo).file) }.getOrDefault(emptyList())
            } else {
                emptyList()
            }
            val cameraSamples = recordedVideo?.cameraSamples.orEmpty()
            val mapping = FrameTimestampMapper().map(videoPts, cameraSamples)
            val estimatedFrames = estimateFrameCount(snapshot, recordedVideo?.fps ?: settings.fps)
            val actualFrameCount = videoPts.size.takeIf { it > 0 } ?: if (hasVideo) estimatedFrames else 0
            val mappedFrameCount = if (videoPts.isNotEmpty()) {
                mapping.diagnostics.mappedFrameCount
            } else {
                minOf(actualFrameCount, cameraSamples.size)
            }
            val timestampRatio = if (actualFrameCount > 0) {
                mappedFrameCount * 100.0 / actualFrameCount
            } else {
                0.0
            }
            val frameDetail = when {
                videoPts.isNotEmpty() -> "实际 PTS 帧"
                hasVideo -> "${recordedVideo?.fps ?: settings.fps} fps 估算"
                else -> "等待采集"
            }

            return CaptureResultSummary(
                hasCapture = hasVideo,
                durationText = durationText(snapshot),
                frameCountText = actualFrameCount.toString(),
                frameCountDetail = frameDetail,
                videoFrameCount = actualFrameCount,
                imuSampleCount = snapshot.imuSamples.size,
                cameraSampleCount = cameraSamples.size,
                mappedFrameCount = mappedFrameCount,
                timestampRatio = timestampRatio,
                timestampQuality = mapping.diagnostics.timestampQuality,
                imuSampleText = snapshot.imuSamples.size.toString(),
                cameraSampleText = cameraSamples.size.toString(),
                files = listOf(
                    ResultFileStatus(
                        icon = "▣",
                        name = "video.mp4",
                        detail = videoDetail(recordedVideo, settings, hasVideo),
                        available = hasVideo
                    ),
                    ResultFileStatus(
                        icon = "▦",
                        name = "imu_samples.jsonl",
                        detail = "${snapshot.imuSamples.size} samples",
                        available = snapshot.imuSamples.isNotEmpty()
                    ),
                    ResultFileStatus(
                        icon = "◉",
                        name = "camera_samples.jsonl",
                        detail = "${cameraSamples.size} Camera2 samples",
                        available = cameraSamples.isNotEmpty()
                    ),
                    ResultFileStatus(
                        icon = "◷",
                        name = "timestamp_diagnostics.json",
                        detail = "${mapping.diagnostics.timestampQuality} · ${mapping.diagnostics.mappedFrameCount}/${mapping.diagnostics.videoFrameCount} mapped",
                        available = mapping.frames.isNotEmpty()
                    )
                )
            )
        }

        private fun durationText(snapshot: ImuCaptureSnapshot): String {
            val durationNs = (snapshot.stoppedMonotonicNs - snapshot.startedMonotonicNs).coerceAtLeast(0L)
            val seconds = durationNs / 1_000_000_000L
            return "%02d:%02d".format(seconds / 60, seconds % 60)
        }

        private fun estimateFrameCount(snapshot: ImuCaptureSnapshot, fps: Int): Int {
            val durationNs = (snapshot.stoppedMonotonicNs - snapshot.startedMonotonicNs).coerceAtLeast(0L)
            return ((durationNs / 1_000_000_000.0) * fps).toInt()
        }

        private fun videoDetail(recordedVideo: RecordedVideo?, settings: CaptureSettings, hasVideo: Boolean): String {
            val width = recordedVideo?.width ?: settings.width
            val height = recordedVideo?.height ?: settings.height
            val fps = recordedVideo?.fps ?: settings.fps
            val size = if (hasVideo && recordedVideo != null) " · ${formatBytes(recordedVideo.file.length())}" else ""
            return "${width}x${height} · ${fps}fps$size"
        }

        private fun formatBytes(bytes: Long): String {
            val units = listOf("B", "KB", "MB", "GB")
            var value = bytes.toDouble()
            var unit = 0
            while (value >= 1024.0 && unit < units.lastIndex) {
                value /= 1024.0
                unit += 1
            }
            return if (unit == 0) {
                "${bytes} B"
            } else {
                "%.1f %s".format(value, units[unit])
            }
        }
    }
}
