package com.local3dgs.capture.camera

import android.annotation.SuppressLint
import android.content.Context
import android.graphics.Rect
import android.hardware.camera2.CameraCaptureSession
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraDevice
import android.hardware.camera2.CameraManager
import android.hardware.camera2.CaptureRequest
import android.hardware.camera2.CaptureResult
import android.hardware.camera2.TotalCaptureResult
import android.media.MediaRecorder
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.util.Range
import android.view.Surface
import com.local3dgs.capture.capture.RecordedVideo
import com.local3dgs.capture.model.CameraSample
import java.io.File
import java.util.Collections
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import android.hardware.camera2.params.MeteringRectangle

class CameraVideoRecorder(
    private val context: Context
) {
    private val cameraManager = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
    private val settingsStore = CaptureSettingsStore(context)
    private val cameraThread = HandlerThread("capture-camera")
    private val cameraHandler: Handler by lazy {
        cameraThread.start()
        Handler(cameraThread.looper)
    }
    private var cameraDevice: CameraDevice? = null
    private var captureSession: CameraCaptureSession? = null
    private var mediaRecorder: MediaRecorder? = null
    private var activeVideo: RecordedVideo? = null
    private var activeCameraSamples: MutableList<CameraSample> = Collections.synchronizedList(mutableListOf())
    private var previewSurface: Surface? = null

    fun bindPreview(surface: Surface) {
        previewSurface = surface
        runCatching { startPreview() }
    }

    fun unbindPreview() {
        stopCameraSession()
        previewSurface = null
    }

    fun start(outputDir: File, settings: CaptureSettings = CaptureSettings.defaults()): RecordedVideo {
        stopCameraSession()
        outputDir.mkdirs()
        val cameraId = selectBackCameraId()
        val characteristics = cameraManager.getCameraCharacteristics(cameraId)
        val sensorOrientation = characteristics.get(CameraCharacteristics.SENSOR_ORIENTATION) ?: 90
        val videoFile = File(outputDir, "recording_${System.currentTimeMillis()}.mp4")
        val recorder = createMediaRecorder(videoFile, settings)
        val device = openCameraBlocking(cameraId)
        val surface = recorder.surface
        val targets = listOfNotNull(previewSurface, surface)
        val session = createSessionBlocking(device, targets)
        activeCameraSamples = Collections.synchronizedList(mutableListOf())
        val requestSettings = CameraRequestSettings.from(settings)
        val callback = cameraSampleCallback()
        val requestBuilder = device.createCaptureRequest(CameraDevice.TEMPLATE_RECORD).apply {
            targets.forEach { target -> addTarget(target) }
            set(CaptureRequest.CONTROL_AE_TARGET_FPS_RANGE, Range(settings.fps, settings.fps))
            applyRequestSettings(requestSettings)
            applyCenterMeteringRegion(characteristics)
        }
        session.setRepeatingRequest(requestBuilder.build(), callback, cameraHandler)
        recorder.start()
        val recording = RecordedVideo(
            file = videoFile,
            width = settings.width,
            height = settings.height,
            fps = settings.fps,
            bitrateBps = settings.bitrateBps,
            codec = "video/avc",
            cameraId = cameraId,
            lensFacing = "back",
            sensorOrientationDegrees = sensorOrientation,
            stabilizationMode = settings.stabilizationMode.name.lowercase(),
            focusMode = settings.focusMode.name.lowercase()
        )
        mediaRecorder = recorder
        cameraDevice = device
        captureSession = session
        activeVideo = recording
        scheduleFocusLockIfNeeded(session, requestBuilder, requestSettings, settings.warmupMs, callback)
        return recording
    }

    fun stop(): RecordedVideo? {
        val recording = activeVideo
        captureSession?.runCatching { stopRepeating() }
        captureSession?.runCatching { abortCaptures() }
        mediaRecorder?.runCatching { stop() }
        mediaRecorder?.reset()
        mediaRecorder?.release()
        stopCameraSession()
        mediaRecorder = null
        activeVideo = null
        val samples = synchronized(activeCameraSamples) { activeCameraSamples.toList() }
        activeCameraSamples = Collections.synchronizedList(mutableListOf())
        runCatching { startPreview() }
        return recording?.copy(cameraSamples = samples)
    }

    fun isRecording(): Boolean = activeVideo != null

    fun cameraSamplesSnapshot(): List<CameraSample> {
        return synchronized(activeCameraSamples) { activeCameraSamples.toList() }
    }

    fun release() {
        if (isRecording()) {
            stop()
        }
        if (cameraThread.isAlive) {
            cameraThread.quitSafely()
        }
    }

    private fun createMediaRecorder(videoFile: File, settings: CaptureSettings): MediaRecorder {
        val recorder = if (Build.VERSION.SDK_INT >= 31) MediaRecorder(context) else MediaRecorder()
        recorder.setVideoSource(MediaRecorder.VideoSource.SURFACE)
        recorder.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
        recorder.setOutputFile(videoFile.absolutePath)
        recorder.setVideoEncodingBitRate(settings.bitrateBps)
        recorder.setVideoFrameRate(settings.fps)
        recorder.setVideoSize(settings.width, settings.height)
        recorder.setVideoEncoder(MediaRecorder.VideoEncoder.H264)
        recorder.prepare()
        return recorder
    }

    private fun cameraSampleCallback(): CameraCaptureSession.CaptureCallback {
        return object : CameraCaptureSession.CaptureCallback() {
            override fun onCaptureCompleted(
                session: CameraCaptureSession,
                request: CaptureRequest,
                result: TotalCaptureResult
            ) {
                val timestamp = result.get(CaptureResult.SENSOR_TIMESTAMP) ?: return
                activeCameraSamples.add(
                    CameraSample(
                        sensorTimestampNs = timestamp,
                        exposureTimeNs = result.get(CaptureResult.SENSOR_EXPOSURE_TIME),
                        iso = result.get(CaptureResult.SENSOR_SENSITIVITY),
                        focalLengthMm = result.get(CaptureResult.LENS_FOCAL_LENGTH),
                        focusDistanceDiopters = result.get(CaptureResult.LENS_FOCUS_DISTANCE),
                        aperture = result.get(CaptureResult.LENS_APERTURE),
                        zoomRatio = if (Build.VERSION.SDK_INT >= 30) result.get(CaptureResult.CONTROL_ZOOM_RATIO) else null,
                        scalerCropRegion = result.get(CaptureResult.SCALER_CROP_REGION)?.let { rect ->
                            listOf(rect.left, rect.top, rect.right, rect.bottom)
                        },
                        videoStabilizationMode = result.get(CaptureResult.CONTROL_VIDEO_STABILIZATION_MODE)?.toString(),
                        aeState = result.get(CaptureResult.CONTROL_AE_STATE)?.toString(),
                        afState = result.get(CaptureResult.CONTROL_AF_STATE)?.toString(),
                        awbState = result.get(CaptureResult.CONTROL_AWB_STATE)?.toString()
                    )
                )
            }
        }
    }

    private fun startPreview() {
        val surface = previewSurface ?: return
        if (activeVideo != null || captureSession != null || cameraDevice != null) {
            return
        }
        val cameraId = selectBackCameraId()
        val settings = settingsStore.load()
        val device = openCameraBlocking(cameraId)
        val session = createSessionBlocking(device, listOf(surface))
        val requestSettings = CameraRequestSettings.from(settings)
        val request = device.createCaptureRequest(CameraDevice.TEMPLATE_PREVIEW).apply {
            addTarget(surface)
            applyRequestSettings(requestSettings)
        }.build()
        session.setRepeatingRequest(request, null, cameraHandler)
        cameraDevice = device
        captureSession = session
    }

    private fun CaptureRequest.Builder.applyRequestSettings(settings: CameraRequestSettings.Values) {
        set(CaptureRequest.CONTROL_AF_MODE, settings.afMode)
        set(CaptureRequest.CONTROL_VIDEO_STABILIZATION_MODE, settings.videoStabilizationMode)
        set(CaptureRequest.LENS_OPTICAL_STABILIZATION_MODE, settings.opticalStabilizationMode)
    }

    private fun CaptureRequest.Builder.applyCenterMeteringRegion(characteristics: CameraCharacteristics) {
        val activeArray = characteristics.get(CameraCharacteristics.SENSOR_INFO_ACTIVE_ARRAY_SIZE) ?: return
        val region = centerMeteringRegion(activeArray)
        set(CaptureRequest.CONTROL_AF_REGIONS, arrayOf(region))
        set(CaptureRequest.CONTROL_AE_REGIONS, arrayOf(region))
        set(CaptureRequest.CONTROL_AWB_REGIONS, arrayOf(region))
    }

    private fun centerMeteringRegion(activeArray: Rect): MeteringRectangle {
        val boxWidth = (activeArray.width() * 0.22f).toInt().coerceAtLeast(1)
        val boxHeight = (activeArray.height() * 0.22f).toInt().coerceAtLeast(1)
        val left = activeArray.centerX() - boxWidth / 2
        val top = activeArray.centerY() - boxHeight / 2
        return MeteringRectangle(
            left.coerceIn(activeArray.left, activeArray.right - boxWidth),
            top.coerceIn(activeArray.top, activeArray.bottom - boxHeight),
            boxWidth,
            boxHeight,
            MeteringRectangle.METERING_WEIGHT_MAX
        )
    }

    private fun scheduleFocusLockIfNeeded(
        session: CameraCaptureSession,
        requestBuilder: CaptureRequest.Builder,
        requestSettings: CameraRequestSettings.Values,
        warmupMs: Long,
        callback: CameraCaptureSession.CaptureCallback
    ) {
        if (!requestSettings.lockFocusAfterWarmup) {
            return
        }
        cameraHandler.postDelayed(
            {
                if (activeVideo == null || captureSession != session) {
                    return@postDelayed
                }
                requestBuilder.set(CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_START)
                session.capture(requestBuilder.build(), callback, cameraHandler)
                requestBuilder.set(CaptureRequest.CONTROL_AF_TRIGGER, CaptureRequest.CONTROL_AF_TRIGGER_IDLE)
                if (requestSettings.lockExposureAfterWarmup) {
                    requestBuilder.set(CaptureRequest.CONTROL_AE_LOCK, true)
                }
                if (requestSettings.lockWhiteBalanceAfterWarmup) {
                    requestBuilder.set(CaptureRequest.CONTROL_AWB_LOCK, true)
                }
                session.setRepeatingRequest(requestBuilder.build(), callback, cameraHandler)
            },
            warmupMs.coerceAtLeast(0L)
        )
    }

    private fun stopCameraSession() {
        captureSession?.runCatching { stopRepeating() }
        captureSession?.runCatching { abortCaptures() }
        captureSession?.close()
        cameraDevice?.close()
        captureSession = null
        cameraDevice = null
    }

    private fun selectBackCameraId(): String {
        return cameraManager.cameraIdList.firstOrNull { cameraId ->
            val characteristics = cameraManager.getCameraCharacteristics(cameraId)
            characteristics.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
        } ?: cameraManager.cameraIdList.first()
    }

    @SuppressLint("MissingPermission")
    private fun openCameraBlocking(cameraId: String): CameraDevice {
        val latch = CountDownLatch(1)
        var device: CameraDevice? = null
        var error: RuntimeException? = null
        cameraManager.openCamera(
            cameraId,
            object : CameraDevice.StateCallback() {
                override fun onOpened(camera: CameraDevice) {
                    device = camera
                    latch.countDown()
                }

                override fun onDisconnected(camera: CameraDevice) {
                    camera.close()
                    error = RuntimeException("camera disconnected")
                    latch.countDown()
                }

                override fun onError(camera: CameraDevice, code: Int) {
                    camera.close()
                    error = RuntimeException("camera open failed: $code")
                    latch.countDown()
                }
            },
            cameraHandler
        )
        if (!latch.await(5, TimeUnit.SECONDS)) {
            throw RuntimeException("camera open timed out")
        }
        error?.let { throw it }
        return requireNotNull(device) { "camera did not open" }
    }

    private fun createSessionBlocking(camera: CameraDevice, surfaces: List<Surface>): CameraCaptureSession {
        val latch = CountDownLatch(1)
        var session: CameraCaptureSession? = null
        var error: RuntimeException? = null
        camera.createCaptureSession(
            surfaces,
            object : CameraCaptureSession.StateCallback() {
                override fun onConfigured(configuredSession: CameraCaptureSession) {
                    session = configuredSession
                    latch.countDown()
                }

                override fun onConfigureFailed(failedSession: CameraCaptureSession) {
                    error = RuntimeException("camera session configure failed")
                    latch.countDown()
                }
            },
            cameraHandler
        )
        if (!latch.await(5, TimeUnit.SECONDS)) {
            throw RuntimeException("camera session configure timed out")
        }
        error?.let { throw it }
        return requireNotNull(session) { "camera session was not configured" }
    }
}
