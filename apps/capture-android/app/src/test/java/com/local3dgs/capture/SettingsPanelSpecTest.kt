package com.local3dgs.capture

import com.local3dgs.capture.camera.CaptureSettings
import com.local3dgs.capture.ui.SettingControlType
import com.local3dgs.capture.ui.SettingsPanelSpec
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsPanelSpecTest {
    @Test
    fun groupsSettingsIntoVideoAndCameraSections() {
        val spec = SettingsPanelSpec.from(CaptureSettings.defaults())

        assertEquals(listOf("视频", "相机"), spec.sections.map { it.title })
        assertEquals(listOf("分辨率", "帧率", "码率"), spec.sections[0].items.map { it.label })
        assertEquals(listOf("对焦", "防抖"), spec.sections[1].items.map { it.label })
    }

    @Test
    fun exposesCurrentValuesAndOptionsForControlRows() {
        val spec = SettingsPanelSpec.from(CaptureSettings.defaults())
        val resolution = spec.sections[0].items.first { it.label == "分辨率" }
        val fps = spec.sections[0].items.first { it.label == "帧率" }
        val bitrate = spec.sections[0].items.first { it.label == "码率" }
        val stabilization = spec.sections[1].items.first { it.label == "防抖" }

        assertEquals("1920x1080", resolution.value)
        assertTrue("2560x1440" in resolution.options)
        assertTrue("3840x2160" in resolution.options)
        assertEquals(SettingControlType.SEGMENTED, resolution.controlType)
        assertEquals(SettingControlType.SEGMENTED, fps.controlType)
        assertEquals(SettingControlType.SLIDER, bitrate.controlType)
        assertEquals(10, bitrate.sliderMinMbps)
        assertEquals(120, bitrate.sliderMaxMbps)
        assertEquals("按需开启", stabilization.value)
        assertEquals(listOf("关闭", "按需开启"), stabilization.options)
        assertEquals(SettingControlType.SWITCH, stabilization.controlType)

        val focus = spec.sections[1].items.first { it.label == "对焦" }
        assertEquals("连续对焦", focus.value)
        assertEquals(listOf("中心锁定", "连续对焦"), focus.options)
    }
}
