package com.local3dgs.capture.camera

object CameraRequestSettings {
    const val AF_CONTINUOUS_VIDEO = 3
    const val AF_AUTO = 1
    const val VIDEO_STABILIZATION_OFF = 0
    const val VIDEO_STABILIZATION_ON = 1
    const val OPTICAL_STABILIZATION_OFF = 0

    data class Values(
        val afMode: Int,
        val videoStabilizationMode: Int,
        val opticalStabilizationMode: Int,
        val lockFocusAfterWarmup: Boolean,
        val lockExposureAfterWarmup: Boolean,
        val lockWhiteBalanceAfterWarmup: Boolean
    )

    fun from(settings: CaptureSettings): Values {
        val centerLock = settings.focusMode == FocusMode.LOCK_CENTER_AFTER_WARMUP
        return Values(
            afMode = when (settings.focusMode) {
                FocusMode.CONTINUOUS -> AF_CONTINUOUS_VIDEO
                FocusMode.LOCK_CENTER_AFTER_WARMUP -> AF_AUTO
            },
            videoStabilizationMode = when (settings.stabilizationMode) {
                StabilizationMode.OFF -> VIDEO_STABILIZATION_OFF
                StabilizationMode.ON_IF_NEEDED -> VIDEO_STABILIZATION_ON
            },
            opticalStabilizationMode = OPTICAL_STABILIZATION_OFF,
            lockFocusAfterWarmup = centerLock,
            lockExposureAfterWarmup = centerLock,
            lockWhiteBalanceAfterWarmup = centerLock
        )
    }
}
