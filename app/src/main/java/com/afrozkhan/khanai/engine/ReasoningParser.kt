package com.afrozkhan.khanai.engine

data class ParsedAssistantOutput(
    val thinking: String,
    val answer: String,
    val isCurrentlyThinking: Boolean
)

object ReasoningParser {
    private val openTags = listOf("<think>", "<|thought|>", "<reasoning>")
    private val closeTags = listOf("</think>", "<|/thought|>", "</reasoning>")

    fun supportsReasoningByName(modelName: String): Boolean {
        val lower = modelName.lowercase()
        return listOf("r1", "deepseek-r1", "qwq", "qwen3", "thinking", "reason", "o1-").any {
            lower.contains(it)
        }
    }

    fun parse(raw: String): ParsedAssistantOutput {
        for (i in openTags.indices) {
            val open = openTags[i]
            val close = closeTags[i]
            val startIdx = raw.indexOf(open)
            if (startIdx >= 0) {
                val afterOpen = startIdx + open.length
                val endIdx = raw.indexOf(close, afterOpen)
                return if (endIdx >= 0) {
                    val thought = raw.substring(afterOpen, endIdx).trim()
                    val before = raw.substring(0, startIdx)
                    val after = raw.substring(endIdx + close.length)
                    ParsedAssistantOutput(
                        thinking = thought,
                        answer = (before + after).trim(),
                        isCurrentlyThinking = false
                    )
                } else {
                    val thought = raw.substring(afterOpen).trim()
                    val before = raw.substring(0, startIdx).trim()
                    ParsedAssistantOutput(
                        thinking = thought,
                        answer = before,
                        isCurrentlyThinking = true
                    )
                }
            }
        }
        return ParsedAssistantOutput(thinking = "", answer = raw, isCurrentlyThinking = false)
    }
}
