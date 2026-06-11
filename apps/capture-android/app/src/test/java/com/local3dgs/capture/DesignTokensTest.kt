package com.local3dgs.capture

import com.local3dgs.capture.ui.DesignTokens
import org.junit.Assert.assertEquals
import org.junit.Test

class DesignTokensTest {
    @Test
    fun precisionVectorPaletteUsesDarkTechnicalColors() {
        assertEquals("#0A0A0B", DesignTokens.Colors.background)
        assertEquals("#1C1C1E", DesignTokens.Colors.surface)
        assertEquals("#4B8EFF", DesignTokens.Colors.primary)
        assertEquals("#E5E2E3", DesignTokens.Colors.onSurface)
        assertEquals(16, DesignTokens.Radius.cardDp)
    }
}
