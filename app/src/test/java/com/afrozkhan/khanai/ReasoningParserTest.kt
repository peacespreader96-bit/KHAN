package com.afrozkhan.khanai

import com.afrozkhan.khanai.engine.ReasoningParser
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ReasoningParserTest {
    @Test
    fun separatesCompletedThinkTagsWithoutFabrication() {
        val parsed = ReasoningParser.parse("<think>Step 1: check RAM</think>Final answer: 4096.")
        assertEquals("Step 1: check RAM", parsed.thinking)
        assertEquals("Final answer: 4096.", parsed.answer)
        assertFalse(parsed.isCurrentlyThinking)
    }

    @Test
    fun leavesStandardModelsUntouched() {
        val parsed = ReasoningParser.parse("Direct answer without reasoning tags.")
        assertEquals("", parsed.thinking)
        assertEquals("Direct answer without reasoning tags.", parsed.answer)
        assertFalse(parsed.isCurrentlyThinking)
    }

    @Test
    fun detectsReasoningModelNames() {
        assertTrue(ReasoningParser.supportsReasoningByName("DeepSeek-R1-Distill-Qwen-1.5B-Q4_K_M.gguf"))
        assertFalse(ReasoningParser.supportsReasoningByName("Llama-3.2-3B-Instruct-Q4_K_M.gguf"))
    }
}
