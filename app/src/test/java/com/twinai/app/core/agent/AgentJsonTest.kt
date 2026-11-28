package com.twinai.app.core.agent

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AgentJsonTest {
    @Test
    fun parsesToolCall() {
        val action = AgentJson.parse("""{"tool":"open_app","args":{"name":"Maps"}}""")
        assertTrue(action is AgentAction.Call)
        action as AgentAction.Call
        assertEquals("open_app", action.tool)
        assertEquals("""{"name":"Maps"}""", action.args)
    }

    @Test
    fun parsesFinalAnswer() {
        val action = AgentJson.parse("""{"final":"Готово"}""")
        assertEquals(AgentAction.Final("Готово"), action)
    }

    @Test
    fun acceptsJsonCodeFence() {
        val action = AgentJson.parse("""```json
{"final":"Ответ"}
```""")
        assertEquals(AgentAction.Final("Ответ"), action)
    }

    @Test
    fun rejectsPlainTextInsteadOfPretendingTaskSucceeded() {
        val action = AgentJson.parse("Я уже всё сделал.")
        assertTrue(action is AgentAction.Invalid)
    }

    @Test
    fun rejectsMultipleActionsInOneResponse() {
        val action = AgentJson.parse("""{"tool":"open_app","final":"Готово"}""")
        assertTrue(action is AgentAction.Invalid)
    }

    @Test
    fun parsesJsonAfterShortModelPreamble() {
        val action = AgentJson.parse("""Вот команда:
{"final":"Ответ"}""")
        assertEquals(AgentAction.Final("Ответ"), action)
    }

    @Test
    fun rejectsArgumentsThatAreNotJsonObjects() {
        val action = AgentJson.parse("""{"tool":"open_app","args":"not-an-object"}""")
        assertTrue(action is AgentAction.Invalid)
    }

    @Test
    fun rejectsNonStringToolName() {
        val action = AgentJson.parse("""{"tool":42,"args":{}}""")
        assertTrue(action is AgentAction.Invalid)
    }

    @Test
    fun rejectsOversizedModelResponse() {
        val action = AgentJson.parse("""{"final":"${"x".repeat(AgentSafety.MAX_MODEL_RESPONSE_CHARS)}"}""")
        assertTrue(action is AgentAction.Invalid)
    }

    @Test
    fun rejectsOversizedToolArguments() {
        val oversized = "x".repeat(AgentSafety.MAX_TOOL_ARGUMENT_CHARS + 1)
        val action = AgentJson.parse(org.json.JSONObject().put("tool", "write_file")
            .put("args", org.json.JSONObject().put("content", oversized)).toString())
        assertTrue(action is AgentAction.Invalid)
    }
}
