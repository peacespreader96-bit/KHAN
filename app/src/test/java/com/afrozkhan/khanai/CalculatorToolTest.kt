package com.afrozkhan.khanai

import com.afrozkhan.khanai.engine.SafeCalculator
import org.junit.Assert.assertEquals
import org.junit.Test

class CalculatorToolTest {
    @Test
    fun evaluatesPrecedenceAndFunctions() {
        assertEquals(14.0, SafeCalculator.evaluate("2 + 3 * 4"), 1e-6)
        assertEquals(20.0, SafeCalculator.evaluate("(2 + 3) * 4"), 1e-6)
        assertEquals(9.0, SafeCalculator.evaluate("3 ^ 2"), 1e-6)
        assertEquals(5.0, SafeCalculator.evaluate("sqrt(25)"), 1e-6)
    }
}
