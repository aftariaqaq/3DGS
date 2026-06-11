package com.local3dgs.capture.capture

import com.local3dgs.capture.model.CameraSample
import com.local3dgs.capture.model.CaptureEvent
import com.local3dgs.capture.model.ImuSample
import java.io.File
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json

data class LastCapture(
    val snapshot: ImuCaptureSnapshot,
    val recordedVideo: RecordedVideo
)

class LastCaptureStore(
    private val rootDir: File,
    private val json: Json = Json {
        encodeDefaults = true
        explicitNulls = false
        prettyPrint = true
    }
) {
    private val manifestFile: File = File(rootDir, "last_capture.json")

    fun save(snapshot: ImuCaptureSnapshot, recordedVideo: RecordedVideo) {
        rootDir.mkdirs()
        val manifest = LastCaptureManifest(
            startedMonotonicNs = snapshot.startedMonotonicNs,
            stoppedMonotonicNs = snapshot.stoppedMonotonicNs,
            imuSamples = snapshot.imuSamples,
            events = snapshot.events,
            videoPath = recordedVideo.file.absolutePath,
            width = recordedVideo.width,
            height = recordedVideo.height,
            fps = recordedVideo.fps,
            bitrateBps = recordedVideo.bitrateBps,
            codec = recordedVideo.codec,
            cameraId = recordedVideo.cameraId,
            lensFacing = recordedVideo.lensFacing,
            sensorOrientationDegrees = recordedVideo.sensorOrientationDegrees,
            stabilizationMode = recordedVideo.stabilizationMode,
            focusMode = recordedVideo.focusMode,
            cameraSamples = recordedVideo.cameraSamples
        )
        manifestFile.writeText(json.encodeToString(manifest), charset = Charsets.UTF_8)
    }

    fun load(): LastCapture? {
        if (!manifestFile.exists()) {
            return null
        }
        val manifest = runCatching {
            json.decodeFromString(LastCaptureManifest.serializer(), manifestFile.readText(charset = Charsets.UTF_8))
        }.getOrNull() ?: return null
        val videoFile = File(manifest.videoPath)
        if (!videoFile.exists() || videoFile.length() <= 0) {
            return null
        }
        return LastCapture(
            snapshot = ImuCaptureSnapshot(
                startedMonotonicNs = manifest.startedMonotonicNs,
                stoppedMonotonicNs = manifest.stoppedMonotonicNs,
                imuSamples = manifest.imuSamples,
                events = manifest.events
            ),
            recordedVideo = RecordedVideo(
                file = videoFile,
                width = manifest.width,
                height = manifest.height,
                fps = manifest.fps,
                bitrateBps = manifest.bitrateBps,
                codec = manifest.codec,
                cameraId = manifest.cameraId,
                lensFacing = manifest.lensFacing,
                sensorOrientationDegrees = manifest.sensorOrientationDegrees,
                stabilizationMode = manifest.stabilizationMode,
                focusMode = manifest.focusMode,
                cameraSamples = manifest.cameraSamples
            )
        )
    }

    fun clear() {
        manifestFile.delete()
    }
}

@Serializable
private data class LastCaptureManifest(
    @SerialName("started_monotonic_ns") val startedMonotonicNs: Long,
    @SerialName("stopped_monotonic_ns") val stoppedMonotonicNs: Long,
    @SerialName("imu_samples") val imuSamples: List<ImuSample>,
    val events: List<CaptureEvent>,
    @SerialName("video_path") val videoPath: String,
    val width: Int,
    val height: Int,
    val fps: Int,
    @SerialName("bitrate_bps") val bitrateBps: Int,
    val codec: String,
    @SerialName("camera_id") val cameraId: String,
    @SerialName("lens_facing") val lensFacing: String,
    @SerialName("sensor_orientation_degrees") val sensorOrientationDegrees: Int,
    @SerialName("stabilization_mode") val stabilizationMode: String,
    @SerialName("focus_mode") val focusMode: String,
    @SerialName("camera_samples") val cameraSamples: List<CameraSample>
)
