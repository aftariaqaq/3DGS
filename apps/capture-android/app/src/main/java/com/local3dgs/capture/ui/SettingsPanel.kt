package com.local3dgs.capture.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView
import com.local3dgs.capture.camera.CaptureSettings
import com.local3dgs.capture.camera.FocusMode
import com.local3dgs.capture.camera.StabilizationMode

class SettingsPanel(
    context: Context,
    initialSettings: CaptureSettings = CaptureSettings.defaults()
) : LinearLayout(context) {
    private val selectedValues = mutableMapOf<String, String>()
    private val segmentButtons = mutableMapOf<String, List<TextView>>()
    var onSettingsChanged: ((CaptureSettings) -> Unit)? = null

    init {
        orientation = VERTICAL
        setPadding(0, 0, 0, 0)
        bindSpec(SettingsPanelSpec.from(initialSettings))
    }

    fun currentSettings(): CaptureSettings {
        val resolution = selectedValues.getValue(SettingsPanelSpec.KEY_RESOLUTION)
        val parts = resolution.split("x")
        return CaptureSettings(
            width = parts[0].toInt(),
            height = parts[1].toInt(),
            fps = selectedValues.getValue(SettingsPanelSpec.KEY_FPS).toInt(),
            bitrateBps = selectedValues.getValue(SettingsPanelSpec.KEY_BITRATE).removeSuffix(" Mbps").toInt() * 1_000_000,
            focusMode = if (selectedValues.getValue(SettingsPanelSpec.KEY_FOCUS) == "中心锁定") {
                FocusMode.LOCK_CENTER_AFTER_WARMUP
            } else {
                FocusMode.CONTINUOUS
            },
            stabilizationMode = if (selectedValues.getValue(SettingsPanelSpec.KEY_STABILIZATION) == "按需开启") {
                StabilizationMode.ON_IF_NEEDED
            } else {
                StabilizationMode.OFF
            },
            warmupMs = CaptureSettings.defaults().warmupMs
        )
    }

    private fun bindSpec(spec: SettingsPanelSpec) {
        removeAllViews()
        selectedValues.clear()
        segmentButtons.clear()
        spec.sections.forEach { section ->
            addView(sectionCard(section), LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                setMargins(0, context.dp(14), 0, 0)
            })
        }
    }

    private fun sectionCard(section: SettingsSectionSpec): LinearLayout {
        return LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(context.dp(14), context.dp(12), context.dp(14), context.dp(8))
            background = roundedDrawable(
                fillHex = DesignTokens.Colors.surface,
                strokeHex = DesignTokens.Colors.outline,
                radiusDp = DesignTokens.Radius.cardDp,
                context = context
            )
            addView(TextView(context).apply {
                text = section.title
                textSize = 15f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(DesignTokens.color(DesignTokens.Colors.onSurface))
                setPadding(0, 0, 0, context.dp(6))
            })
            section.items.forEachIndexed { index, item ->
                selectedValues[item.key] = item.value
                addView(optionControl(item), LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT).apply {
                    setMargins(0, if (index == 0) 0 else context.dp(8), 0, 0)
                })
            }
        }
    }

    private fun optionControl(item: SettingsOptionItem): LinearLayout {
        return LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(0, context.dp(4), 0, context.dp(4))
            if (item.controlType != SettingControlType.SWITCH) {
                addView(TextView(context).apply {
                    text = displayLabel(item)
                    textSize = 13f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(DesignTokens.color(DesignTokens.Colors.onSurfaceVariant))
                    setPadding(0, 0, 0, context.dp(8))
                })
            }
            addView(
                when (item.controlType) {
                    SettingControlType.SEGMENTED -> segmentedControl(item)
                    SettingControlType.SLIDER -> sliderControl(item)
                    SettingControlType.SWITCH -> switchControl(item)
                },
                LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT)
            )
        }
    }

    private fun segmentedControl(item: SettingsOptionItem): LinearLayout {
        val buttons = mutableListOf<TextView>()
        return LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(context.dp(4), context.dp(4), context.dp(4), context.dp(4))
            background = roundedDrawable(
                fillHex = "#F20F1012",
                strokeHex = "#414755",
                radiusDp = DesignTokens.Radius.buttonDp,
                context = context
            )
            item.options.forEach { option ->
                val selected = option == selectedValues[item.key]
                val button = TextView(context).apply {
                    text = displayOption(item, option)
                    textSize = 16f
                    typeface = Typeface.DEFAULT_BOLD
                    gravity = Gravity.CENTER
                    setTextColor(DesignTokens.color(if (selected) DesignTokens.Colors.primarySoft else DesignTokens.Colors.onSurface))
                    background = segmentBackground(selected)
                    setOnClickListener {
                        selectedValues[item.key] = option
                        updateSegmentSelection(item.key)
                        onSettingsChanged?.invoke(currentSettings())
                    }
                }
                buttons.add(button)
                addView(button, LayoutParams(0, context.dp(42), 1f).apply {
                    setMargins(context.dp(2), 0, context.dp(2), 0)
                })
            }
            segmentButtons[item.key] = buttons
        }
    }

    private fun sliderControl(item: SettingsOptionItem): LinearLayout {
        val valueView = TextView(context)
        val minMbps = item.sliderMinMbps ?: 10
        val maxMbps = item.sliderMaxMbps ?: 120
        val initialMbps = item.value.removeSuffix(" Mbps").toIntOrNull()?.coerceIn(minMbps, maxMbps) ?: minMbps
        val seekBar = SeekBar(context).apply {
            max = maxMbps - minMbps
            progress = initialMbps - minMbps
            progressTintList = android.content.res.ColorStateList.valueOf(DesignTokens.color(DesignTokens.Colors.primarySoft))
            progressBackgroundTintList = android.content.res.ColorStateList.valueOf(DesignTokens.color("#505050"))
            thumbTintList = android.content.res.ColorStateList.valueOf(DesignTokens.color(DesignTokens.Colors.primarySoft))
        }
        fun updateValue(progress: Int) {
            val value = "${(minMbps + progress).coerceIn(minMbps, maxMbps)} Mbps"
            selectedValues[item.key] = value
            valueView.text = value
            onSettingsChanged?.invoke(currentSettings())
        }
        return LinearLayout(context).apply {
            orientation = VERTICAL
            setPadding(0, 0, 0, context.dp(2))
            addView(LinearLayout(context).apply {
                orientation = HORIZONTAL
                gravity = Gravity.CENTER_VERTICAL
                addView(TextView(context).apply {
                    text = "动态码率上限"
                    textSize = 13f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(DesignTokens.color(DesignTokens.Colors.onSurfaceVariant))
                }, LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                valueView.apply {
                    text = item.value
                    textSize = 13f
                    typeface = Typeface.DEFAULT_BOLD
                    setTextColor(DesignTokens.color(DesignTokens.Colors.primarySoft))
                }
                addView(valueView)
            })
            addView(seekBar, LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, context.dp(42)))
            addView(LinearLayout(context).apply {
                orientation = HORIZONTAL
                listOf(minMbps, (minMbps + maxMbps) / 2, maxMbps).forEachIndexed { index, mbps ->
                    addView(TextView(context).apply {
                        text = "${mbps}M"
                        textSize = 11f
                        gravity = when (index) {
                            0 -> Gravity.START
                            2 -> Gravity.END
                            else -> Gravity.CENTER
                        }
                        setTextColor(DesignTokens.color(DesignTokens.Colors.onSurfaceVariant))
                    }, LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
                }
            })
            seekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    if (fromUser) updateValue(progress)
                }

                override fun onStartTrackingTouch(seekBar: SeekBar?) = Unit
                override fun onStopTrackingTouch(seekBar: SeekBar?) {
                    updateValue(seekBar?.progress ?: 0)
                }
            })
        }
    }

    private fun switchControl(item: SettingsOptionItem): LinearLayout {
        val onValue = item.options.last()
        val offValue = item.options.first()
        val switch = ToggleSwitchView(context).apply {
            setLabels(
                onLabel = displaySwitchValue(item.key, onValue),
                offLabel = displaySwitchValue(item.key, offValue)
            )
            setChecked(selectedValues[item.key] == onValue)
            setOnClickListener {
                val nextValue = if (isChecked()) offValue else onValue
                selectedValues[item.key] = nextValue
                setChecked(nextValue == onValue)
                onSettingsChanged?.invoke(currentSettings())
            }
        }
        return LinearLayout(context).apply {
            orientation = HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(context.dp(14), context.dp(8), context.dp(14), context.dp(8))
            background = roundedDrawable(
                fillHex = "#F21A1A1C",
                strokeHex = "#363C4A",
                radiusDp = DesignTokens.Radius.buttonDp,
                context = context
            )
            addView(TextView(context).apply {
                text = item.label
                textSize = 16f
                typeface = Typeface.DEFAULT_BOLD
                setTextColor(DesignTokens.color(DesignTokens.Colors.onSurface))
            }, LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f))
            addView(switch, LayoutParams(context.dp(128), context.dp(40)))
        }
    }

    private fun updateSegmentSelection(key: String) {
        val buttons = segmentButtons[key] ?: return
        val value = selectedValues[key] ?: return
        buttons.forEach { button ->
            val selected = button.text.toString() == displayOption(key, value)
            button.setTextColor(DesignTokens.color(if (selected) DesignTokens.Colors.primarySoft else DesignTokens.Colors.onSurface))
            button.background = segmentBackground(selected)
        }
    }

    private fun segmentBackground(selected: Boolean) = roundedDrawable(
        fillHex = if (selected) "#332D4E78" else "#00101012",
        strokeHex = if (selected) DesignTokens.Colors.primary else "#00101012",
        radiusDp = 8,
        context = context
    )

    private fun displayLabel(item: SettingsOptionItem): String {
        return if (item.key == SettingsPanelSpec.KEY_FPS) "帧率 (FPS)" else item.label
    }

    private fun displayOption(item: SettingsOptionItem, option: String): String = displayOption(item.key, option)

    private fun displayOption(key: String, option: String): String {
        return when (key) {
            SettingsPanelSpec.KEY_RESOLUTION -> when (option) {
                "1280x720" -> "720p"
                "1920x1080" -> "1080p"
                "2560x1440" -> "2K"
                "3840x2160" -> "4K"
                else -> option
            }
            SettingsPanelSpec.KEY_FPS -> "${option}fps"
            SettingsPanelSpec.KEY_STABILIZATION -> if (option == "按需开启") "开启" else option
            else -> option
        }
    }

    private fun displaySwitchValue(key: String, option: String): String {
        return when (key) {
            SettingsPanelSpec.KEY_STABILIZATION -> if (option == "按需开启") "ON" else "OFF"
            else -> option
        }
    }

}

private class ToggleSwitchView(context: Context) : View(context) {
    private val trackRect = RectF()
    private val thumbRect = RectF()
    private val trackPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val trackStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = DesignTokens.color("#414755")
        style = Paint.Style.STROKE
        strokeWidth = context.dp(1).toFloat()
    }
    private val thumbPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.FILL
    }
    private val thumbStrokePaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = DesignTokens.color(DesignTokens.Colors.primary)
        style = Paint.Style.STROKE
        strokeWidth = context.dp(1).toFloat()
    }
    private val textPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        textAlign = Paint.Align.CENTER
        typeface = Typeface.DEFAULT_BOLD
        textSize = context.dp(11).toFloat()
    }
    private var checked = false
    private var onLabel = "ON"
    private var offLabel = "OFF"

    init {
        isClickable = true
        isFocusable = true
    }

    fun setChecked(value: Boolean) {
        if (checked == value) return
        checked = value
        invalidate()
    }

    fun setLabels(onLabel: String, offLabel: String) {
        this.onLabel = onLabel
        this.offLabel = offLabel
        invalidate()
    }

    fun isChecked(): Boolean = checked

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val padding = context.dp(2).toFloat()
        val radius = (height - padding * 2) / 2f
        trackRect.set(padding, padding, width - padding, height - padding)
        trackPaint.color = DesignTokens.color("#0F1012")
        canvas.drawRoundRect(trackRect, radius, radius, trackPaint)
        canvas.drawRoundRect(trackRect, radius, radius, trackStrokePaint)

        val thumbWidth = width * 0.68f
        val thumbLeft = if (checked) width - padding - thumbWidth else padding
        thumbRect.set(thumbLeft, padding, thumbLeft + thumbWidth, height - padding)
        thumbPaint.color = DesignTokens.color(if (checked) "#332D4E78" else "#1A1A1C")
        canvas.drawRoundRect(thumbRect, radius, radius, thumbPaint)
        canvas.drawRoundRect(thumbRect, radius, radius, thumbStrokePaint)

        textPaint.color = DesignTokens.color(if (checked) DesignTokens.Colors.primarySoft else DesignTokens.Colors.onSurfaceVariant)
        val baseline = thumbRect.centerY() - (textPaint.ascent() + textPaint.descent()) / 2f
        canvas.drawText(if (checked) onLabel else offLabel, thumbRect.centerX(), baseline, textPaint)
    }
}
