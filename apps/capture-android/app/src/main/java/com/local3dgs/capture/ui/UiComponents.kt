package com.local3dgs.capture.ui

import android.content.Context
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

fun Context.dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

fun roundedDrawable(
    fillHex: String,
    strokeHex: String? = null,
    radiusDp: Int = DesignTokens.Radius.cardDp,
    strokeWidthDp: Int = 1,
    context: Context
): GradientDrawable {
    return GradientDrawable().apply {
        setColor(DesignTokens.color(fillHex))
        cornerRadius = context.dp(radiusDp).toFloat()
        if (strokeHex != null) {
            setStroke(context.dp(strokeWidthDp), DesignTokens.color(strokeHex))
        }
    }
}

class StatusChip(context: Context) : TextView(context) {
    init {
        setTextColor(DesignTokens.color(DesignTokens.Colors.primarySoft))
        textSize = 12f
        typeface = Typeface.DEFAULT_BOLD
        gravity = Gravity.CENTER
        setPadding(context.dp(10), context.dp(6), context.dp(10), context.dp(6))
        background = roundedDrawable(
            fillHex = "#CC1C1B1C",
            strokeHex = "#5B6375",
            radiusDp = DesignTokens.Radius.chipDp,
            context = context
        )
    }
}

class ReticleView(context: Context) : View(context) {
    private val ringPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = DesignTokens.color("#AAB1C2")
        style = Paint.Style.STROKE
        strokeWidth = context.dp(1).toFloat()
        alpha = 150
    }
    private val tickPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = DesignTokens.color("#D8E2FF")
        style = Paint.Style.STROKE
        strokeWidth = context.dp(1).toFloat()
        alpha = 190
    }
    private val dotPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = DesignTokens.color(DesignTokens.Colors.primarySoft)
        style = Paint.Style.FILL
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val radius = minOf(width, height) * 0.35f
        val tickOuter = radius
        val tickInner = radius - context.dp(11)

        canvas.drawCircle(cx, cy, radius, ringPaint)
        canvas.drawLine(cx, cy - tickOuter, cx, cy - tickInner, tickPaint)
        canvas.drawLine(cx, cy + tickOuter, cx, cy + tickInner, tickPaint)
        canvas.drawLine(cx - tickOuter, cy, cx - tickInner, cy, tickPaint)
        canvas.drawLine(cx + tickOuter, cy, cx + tickInner, cy, tickPaint)
        canvas.drawCircle(cx, cy, context.dp(3).toFloat(), dotPaint)
    }
}

class RecordButton(context: Context) : View(context) {
    private val outerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = DesignTokens.color(DesignTokens.Colors.outline)
        style = Paint.Style.FILL
    }
    private val glowPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = DesignTokens.color("#4B8EFF")
        style = Paint.Style.FILL
        alpha = 64
        maskFilter = android.graphics.BlurMaskFilter(context.dp(14).toFloat(), android.graphics.BlurMaskFilter.Blur.NORMAL)
    }
    private val innerPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = DesignTokens.color("#0E0E0F")
        style = Paint.Style.FILL
    }
    private val redPaint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        color = DesignTokens.color("#EF4444")
        style = Paint.Style.FILL
    }
    private val stopRect = RectF()
    private var recording = false

    init {
        setLayerType(LAYER_TYPE_SOFTWARE, null)
        isClickable = true
        isFocusable = true
    }

    fun setRecording(value: Boolean) {
        if (recording == value) return
        recording = value
        invalidate()
    }

    override fun onDraw(canvas: Canvas) {
        super.onDraw(canvas)
        val cx = width / 2f
        val cy = height / 2f
        val radius = minOf(width, height) / 2f - context.dp(8)
        canvas.drawCircle(cx, cy, radius + context.dp(5), glowPaint)
        canvas.drawCircle(cx, cy, radius, outerPaint)
        canvas.drawCircle(cx, cy, radius - context.dp(4), innerPaint)

        if (recording) {
            val size = context.dp(32).toFloat()
            stopRect.set(cx - size / 2f, cy - size / 2f, cx + size / 2f, cy + size / 2f)
            canvas.drawRoundRect(stopRect, context.dp(6).toFloat(), context.dp(6).toFloat(), redPaint)
        } else {
            canvas.drawCircle(cx, cy, context.dp(15).toFloat(), redPaint)
        }
    }
}

class MetricCard(context: Context) : LinearLayout(context) {
    private val labelView = TextView(context)
    private val valueView = TextView(context)
    private val detailView = TextView(context)

    init {
        orientation = VERTICAL
        setPadding(context.dp(16), context.dp(14), context.dp(16), context.dp(14))
        background = roundedDrawable(
            fillHex = DesignTokens.Colors.surface,
            strokeHex = DesignTokens.Colors.outline,
            radiusDp = DesignTokens.Radius.cardDp,
            context = context
        )
        labelView.apply {
            setTextColor(DesignTokens.color(DesignTokens.Colors.onSurfaceVariant))
            textSize = 12f
            typeface = Typeface.DEFAULT_BOLD
        }
        valueView.apply {
            setTextColor(DesignTokens.color(DesignTokens.Colors.onSurface))
            textSize = 28f
            typeface = Typeface.MONOSPACE
            setPadding(0, context.dp(14), 0, 0)
        }
        detailView.apply {
            setTextColor(DesignTokens.color(DesignTokens.Colors.primarySoft))
            textSize = 12f
        }
        addView(labelView)
        addView(valueView)
        addView(detailView)
    }

    fun bind(label: String, value: String, detail: String = "") {
        labelView.text = label
        valueView.text = value
        detailView.text = detail
        detailView.visibility = if (detail.isBlank()) View.GONE else View.VISIBLE
    }
}

class PrimaryButton(context: Context) : Button(context) {
    init {
        minHeight = context.dp(52)
        isAllCaps = false
        textSize = 16f
        typeface = Typeface.DEFAULT_BOLD
        setTextColor(DesignTokens.color("#001A41"))
        background = roundedDrawable(
            fillHex = DesignTokens.Colors.primary,
            radiusDp = DesignTokens.Radius.buttonDp,
            context = context
        )
    }
}

class GhostButton(context: Context) : Button(context) {
    init {
        minHeight = context.dp(48)
        isAllCaps = false
        textSize = 15f
        setTextColor(DesignTokens.color(DesignTokens.Colors.onSurface))
        background = roundedDrawable(
            fillHex = DesignTokens.Colors.background,
            strokeHex = DesignTokens.Colors.outline,
            radiusDp = DesignTokens.Radius.buttonDp,
            context = context
        )
    }
}

class BottomNavBar(context: Context) : LinearLayout(context) {
    private val buttons = mutableListOf<TextView>()
    var onTabSelected: ((Int) -> Unit)? = null

    init {
        orientation = HORIZONTAL
        gravity = Gravity.CENTER
        setPadding(context.dp(8), context.dp(8), context.dp(8), context.dp(8))
        background = roundedDrawable(
            fillHex = "#F21C1B1C",
            strokeHex = DesignTokens.Colors.outline,
            radiusDp = 24,
            context = context
        )
    }

    fun setTabs(labels: List<String>) {
        removeAllViews()
        buttons.clear()
        labels.forEachIndexed { index, label ->
            val button = TextView(context).apply {
                text = label
                gravity = Gravity.CENTER
                textSize = 14f
                typeface = Typeface.DEFAULT_BOLD
                setPadding(context.dp(8), context.dp(10), context.dp(8), context.dp(10))
                layoutParams = LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                setOnClickListener { onTabSelected?.invoke(index) }
            }
            buttons.add(button)
            addView(button)
        }
        select(0)
    }

    fun select(index: Int) {
        buttons.forEachIndexed { buttonIndex, button ->
            val selected = buttonIndex == index
            button.setTextColor(
                DesignTokens.color(if (selected) DesignTokens.Colors.primarySoft else DesignTokens.Colors.onSurfaceVariant)
            )
            button.background = if (selected) {
                roundedDrawable(
                    fillHex = DesignTokens.Colors.surfaceHigh,
                    radiusDp = 20,
                    context = context
                )
            } else {
                null
            }
        }
    }
}
