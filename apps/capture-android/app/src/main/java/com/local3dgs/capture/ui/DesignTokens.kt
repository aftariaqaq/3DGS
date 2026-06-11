package com.local3dgs.capture.ui

import android.graphics.Color

object DesignTokens {
    object Colors {
        const val background = "#0A0A0B"
        const val surface = "#1C1C1E"
        const val surfaceHigh = "#2A2A2B"
        const val outline = "#414755"
        const val outlineStrong = "#8B90A0"
        const val primary = "#4B8EFF"
        const val primarySoft = "#ADC6FF"
        const val onSurface = "#E5E2E3"
        const val onSurfaceVariant = "#C1C6D7"
        const val success = "#45E0A8"
        const val warning = "#F2C94C"
        const val error = "#FF8A80"
    }

    object Radius {
        const val chipDp = 999
        const val buttonDp = 12
        const val cardDp = 16
    }

    object Spacing {
        const val xsDp = 4
        const val smDp = 8
        const val mdDp = 16
        const val lgDp = 24
    }

    fun color(hex: String): Int = Color.parseColor(hex)
}
