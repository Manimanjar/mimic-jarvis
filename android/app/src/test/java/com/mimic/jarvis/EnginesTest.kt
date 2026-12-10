package com.mimic.jarvis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class EnginesTest {
    @Test
    fun fetchModelsRequiresApiKey() {
        val (models, error) = ModelFetcher.fetchModels("https://openrouter.ai/api/v1", "")
        assertTrue(models.isEmpty())
        assertTrue((error ?: "").contains("API key"))
    }

    @Test
    fun providerPresetsHaveBaseUrls() {
        assertEquals("https://openrouter.ai/api/v1", ModelFetcher.presetFor("openrouter").baseUrl)
        assertEquals("https://api.groq.com/openai/v1", ModelFetcher.presetFor("groq").baseUrl)
        assertTrue(ModelFetcher.presetFor("gemini").baseUrl.contains("generativelanguage"))
        assertEquals(
            "https://openrouter.ai/api/v1/models",
            ModelFetcher.modelsEndpointFor("https://openrouter.ai/api/v1/chat/completions")
        )
    }

    @Test
    fun parseModelIdsFromOpenAiStyleJson() {
        val json = """{"data":[{"id":"google/gemini-2.0-flash-001"},{"id":"meta-llama/llama-3.3-70b-instruct"}]}"""
        assertEquals(
            listOf("google/gemini-2.0-flash-001", "meta-llama/llama-3.3-70b-instruct"),
            ModelFetcher.parseModelIds(json)
        )
        val geminiStyle = """{"models":[{"name":"models/gemini-2.0-flash"}]}"""
        assertEquals(listOf("gemini-2.0-flash"), ModelFetcher.parseModelIds(geminiStyle))
    }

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
