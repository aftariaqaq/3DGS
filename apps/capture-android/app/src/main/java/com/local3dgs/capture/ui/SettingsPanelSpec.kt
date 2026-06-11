package com.local3dgs.capture.ui

import com.local3dgs.capture.UiText
import com.local3dgs.capture.camera.CaptureSettings
import com.local3dgs.capture.camera.FocusMode
import com.local3dgs.capture.camera.StabilizationMode

enum class SettingControlType {
    SEGMENTED,
    SLIDER,
    SWITCH
}

data class SettingsOptionItem(
    val key: String,
    val label: String,
    val value: String,
    val options: List<String>,
    val controlType: SettingControlType,
    val sliderMinMbps: Int? = null,
    val sliderMaxMbps: Int? = null
)

data class SettingsSectionSpec(
    val title: String,
    val items: List<SettingsOptionItem>
)

data class SettingsPanelSpec(
    val sections: List<SettingsSectionSpec>
) {
    companion object {
        const val KEY_RESOLUTION = "resolution"
        const val KEY_FPS = "fps"
        const val KEY_BITRATE = "bitrate"
        const val KEY_FOCUS = "focus"
        const val KEY_STABILIZATION = "stabilization"

        val focusOptions = listOf("中心锁定", "连续对焦")
        val stabilizationOptions = listOf("关闭", "按需开启")

        fun from(settings: CaptureSettings): SettingsPanelSpec {
            return SettingsPanelSpec(
                sections = listOf(
                    SettingsSectionSpec(
                        title = "视频",
                        items = listOf(
                            SettingsOptionItem(
                                key = KEY_RESOLUTION,
                                label = UiText.SETTING_RESOLUTION,
                                value = "${settings.width}x${settings.height}",
                                options = CaptureSettings.resolutionLabels,
                                controlType = SettingControlType.SEGMENTED
                            ),
                            SettingsOptionItem(
                                key = KEY_FPS,
                                label = UiText.SETTING_FPS,
                                value = settings.fps.toString(),
                                options = CaptureSettings.fpsLabels,
                                controlType = SettingControlType.SEGMENTED
                            ),
                            SettingsOptionItem(
                                key = KEY_BITRATE,
                                label = UiText.SETTING_BITRATE,
                                value = CaptureSettings.labelForBitrate(settings.bitrateBps),
                                options = CaptureSettings.bitrateLabels,
                                controlType = SettingControlType.SLIDER,
                                sliderMinMbps = 10,
                                sliderMaxMbps = 120
                            )
                        )
                    ),
                    SettingsSectionSpec(
                        title = "相机",
                        items = listOf(
                            SettingsOptionItem(
                                key = KEY_FOCUS,
                                label = UiText.SETTING_FOCUS,
                                value = if (settings.focusMode == FocusMode.LOCK_CENTER_AFTER_WARMUP) "中心锁定" else "连续对焦",
                                options = focusOptions,
                                controlType = SettingControlType.SWITCH
                            ),
                            SettingsOptionItem(
                                key = KEY_STABILIZATION,
                                label = UiText.SETTING_STABILIZATION,
                                value = if (settings.stabilizationMode == StabilizationMode.ON_IF_NEEDED) "按需开启" else "关闭",
                                options = stabilizationOptions,
                                controlType = SettingControlType.SWITCH
                            )
                        )
                    )
                )
            )
        }
    }
}
