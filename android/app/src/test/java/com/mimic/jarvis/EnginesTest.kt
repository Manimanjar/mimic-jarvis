package com.mimic.jarvis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Test

class EnginesTest {
    @Test
    fun endpointNormalization() {
        assertEquals(
            "https://openrouter.ai/api/v1/chat/completions",
            OpenAiCompatEngine.endpointFor("https://openrouter.ai/api/v1")
        )
        assertEquals(
            "https://openrouter.ai/api/v1/chat/completions",
            OpenAiCompatEngine.endpointFor("https://openrouter.ai/api/v1/")
        )
        assertEquals(
            "https://api.groq.com/openai/v1/chat/completions",
            OpenAiCompatEngine.endpointFor("https://api.groq.com/openai/v1/chat/completions")
        )
    }

    @Test
    fun mockEngineRepliesInRomanScript() {
        val engine = MockReplyEngine()
        val reply = engine.generate("system", "aaj da plan ki hai?", emptyList())
        assertNotNull(reply)
        assertFalse(BehaviorCore.containsBannedScript(reply!!))
        assertFalse(reply!!.contains("please"))
    }

    @Test
    fun mockEngineHandlesGreetingFoodAndMood() {
        val engine = MockReplyEngine()
        listOf("oye hor kithe hai tu", "mainu bhukh lagi hai", "yaar today i am stressed").forEach { msg ->
            val r = engine.generate("system", msg, emptyList())
            assertNotNull(r)
            assertFalse(BehaviorCore.containsBannedScript(r!!))
        }
    }

    @Test
    fun scriptGuardRejectsNativeScripts() {
        val hindi = String(charArrayOf(0x0915.toChar(), 0x0948.toChar(), 0x0938.toChar(), 0x0947.toChar()))
        assertEqualsNull(ScriptGuard.clean(hindi))
        assertEqualsNull(ScriptGuard.clean("   "))
        assertEqualsNull(ScriptGuard.clean(null))
    }

    private fun assertEqualsNull(v: Any?) = org.junit.Assert.assertNull(v)
}
