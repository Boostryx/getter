package com.getter.core

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ResumeValidatorTest {
    @Test
    fun sameStrongTagIsUnchanged() {
        assertFalse(ResumeValidator.eTagChanged("\"abc\"", "\"abc\"", sizeKnownAndUnchanged = true))
    }

    @Test
    fun differentStrongTagIsChangedEvenWithSameSize() {
        assertTrue(ResumeValidator.eTagChanged("\"abc\"", "\"def\"", sizeKnownAndUnchanged = true))
    }

    @Test
    fun weakTagRotationWithSameSizeIsIgnored() {
        assertFalse(ResumeValidator.eTagChanged("W/\"abc\"", "W/\"def\"", sizeKnownAndUnchanged = true))
    }

    @Test
    fun weakTagRotationWithUnknownSizeStillCounts() {
        assertTrue(ResumeValidator.eTagChanged("W/\"abc\"", "W/\"def\"", sizeKnownAndUnchanged = false))
    }

    @Test
    fun weakAndStrongFormOfSameTagIsUnchanged() {
        assertFalse(ResumeValidator.eTagChanged("\"abc\"", "W/\"abc\"", sizeKnownAndUnchanged = false))
    }

    @Test
    fun missingTagIsNeverAChange() {
        assertFalse(ResumeValidator.eTagChanged(null, "\"abc\"", sizeKnownAndUnchanged = false))
        assertFalse(ResumeValidator.eTagChanged("\"abc\"", "", sizeKnownAndUnchanged = false))
    }
}
