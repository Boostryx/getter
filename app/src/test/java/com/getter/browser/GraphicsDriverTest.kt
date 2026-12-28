package com.getter.browser

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class GraphicsDriverTest {
    @Test
    fun oldAdrenoDrivers() {
        assertTrue(GraphicsDriver.isOldAdreno("Adreno (TM) 610", "OpenGL ES 3.2 V@415.0 (GIT@6cf6a1b, I4a1a, 1583736911)"))
        assertTrue(GraphicsDriver.isOldAdreno("Adreno (TM) 506", "OpenGL ES 3.2 V@258.0 (GIT@, I0b1c)"))
    }

    @Test
    fun othersPaintNormally() {
        assertFalse(GraphicsDriver.isOldAdreno("Adreno (TM) 710", "OpenGL ES 3.2 V@0676.32 (GIT@2f3a, I9d)"))
        assertFalse(GraphicsDriver.isOldAdreno("Adreno (TM) 619", "OpenGL ES 3.2 V@502.0 (GIT@1, I2)"))
        assertFalse(GraphicsDriver.isOldAdreno("Mali-G57 MC2", "OpenGL ES 3.2 v1.r26p0-01eac0"))
        assertFalse(GraphicsDriver.isOldAdreno("Adreno (TM) 610", ""))
    }
}
