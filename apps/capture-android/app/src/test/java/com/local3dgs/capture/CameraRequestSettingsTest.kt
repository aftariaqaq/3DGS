package com.local3dgs.capture

import com.local3dgs.capture.camera.CameraRequestSettings
import com.local3dgs.capture.camera.CaptureSettings
import com.local3dgs.capture.camera.FocusMode
import com.local3dgs.capture.camera.StabilizationMode
import org.junit.Assert.assertEquals
import org.junit.Test

class CameraRequestSettingsTest {
    @Test
    fun continuousFocusUsesContinuousVideoAf() {
        val request = CameraRequestSettings.from(CaptureSettings.defaults().copy(focusMode = FocusMode.CONTINUOUS))

        assertEquals(CameraRequestSettings.AF_CONTINUOUS_VIDEO, request.afMode)
    }

    @Test
    fun centerLockedFocusDisablesContinuousAf() {
        val request = CameraRequestSettings.from(
            CaptureSettings.defaults().copy(focusMode = FocusMode.LOCK_CENTER_AFTER_WARMUP)
        )

        assertEquals(CameraRequestSettings.AF_AUTO, request.afMode)
        assertEquals(true, request.lockFocusAfterWarmup)
        assertEquals(true, request.lockExposureAfterWarmup)
        assertEquals(true, request.lockWhiteBalanceAfterWarmup)
    }

    @Test
    fun stabilizationModesMapToExplicitRequestValues() {
        val enabled = CameraRequestSettings.from(
            CaptureSettings.defaults().copy(stabilizationMode = StabilizationMode.ON_IF_NEEDED)
        )
        val disabled = CameraRequestSettings.from(
            CaptureSettings.defaults().copy(stabilizationMode = StabilizationMode.OFF)
        )

        assertEquals(CameraRequestSettings.VIDEO_STABILIZATION_ON, enabled.videoStabilizationMode)
        assertEquals(CameraRequestSettings.OPTICAL_STABILIZATION_OFF, enabled.opticalStabilizationMode)
        assertEquals(CameraRequestSettings.VIDEO_STABILIZATION_OFF, disabled.videoStabilizationMode)
        assertEquals(CameraRequestSettings.OPTICAL_STABILIZATION_OFF, disabled.opticalStabilizationMode)
    }
}
