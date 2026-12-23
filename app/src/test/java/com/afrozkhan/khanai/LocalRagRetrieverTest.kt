package com.afrozkhan.khanai

import com.afrozkhan.khanai.data.local.DocumentChunkEntity
import com.afrozkhan.khanai.engine.LocalRagRetriever
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalRagRetrieverTest {
    @Test
    fun ranksRelevantPageHighestWithCitationMetadata() {
        val chunks = listOf(
            DocumentChunkEntity(1, 10, "handbook.pdf", 1, 0, "Introduction and table of contents."),
            DocumentChunkEntity(2, 10, "handbook.pdf", 4, 1, "Snapdragon 870 Adreno 650 GPU supports Vulkan 1.1 and 4096 context."),
            DocumentChunkEntity(3, 10, "handbook.pdf", 9, 2, "Appendix and license notices.")
        )
        val hits = LocalRagRetriever.retrieveTopChunks("Snapdragon 870 Vulkan context", chunks, topK = 2)
        assertTrue(hits.isNotEmpty())
        assertEquals(4, hits.first().pageNumber)
        assertEquals("handbook.pdf", hits.first().documentTitle)
    }
}
