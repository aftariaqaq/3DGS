package com.local3dgs.capture

import com.local3dgs.capture.export.FrameTimestampMapper
import com.local3dgs.capture.model.CameraSample
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class FrameTimestampMapperTest {
    @Test
    fun mapsVideoPtsToCameraSensorTimestampsByOrder() {
        val result = FrameTimestampMapper().map(
            videoPtsUs = listOf(66_666, 0, 33_333),
            cameraSamples = listOf(
                CameraSample(sensorTimestampNs = 2_000_000),
                CameraSample(sensorTimestampNs = 1_000_000),
                CameraSample(sensorTimestampNs = 3_000_000)
            )
        )

        assertEquals("camera2_mapped", result.diagnostics.timestampQuality)
        assertEquals(3, result.frames.size)
        assertEquals(0, result.frames[0].frameIndex)
        assertEquals(0L, result.frames[0].ptsUs)
        assertEquals(1_000_000L, result.frames[0].sensorTimestampNs)
        assertEquals(33_333L, result.frames[1].ptsUs)
        assertEquals(2_000_000L, result.frames[1].sensorTimestampNs)
        assertEquals(66_666L, result.frames[2].ptsUs)
        assertEquals(3_000_000L, result.frames[2].sensorTimestampNs)
    }

    @Test
    fun reportsCountMismatchAndKeepsMappedPrefix() {
        val result = FrameTimestampMapper(maxCountDeltaRatio = 0.0).map(
            videoPtsUs = listOf(0, 33_333, 66_666),
            cameraSamples = listOf(CameraSample(sensorTimestampNs = 1_000_000))
        )

        assertEquals("camera2_mapped_with_warnings", result.diagnostics.timestampQuality)
        assertEquals(1, result.frames.size)
        assertEquals(2, result.diagnostics.unmatchedVideoFrames)
        assertTrue(result.diagnostics.warnings.contains("frame_camera_count_mismatch"))
    }
}
