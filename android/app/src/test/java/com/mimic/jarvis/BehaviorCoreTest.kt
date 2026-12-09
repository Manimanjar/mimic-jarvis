package com.mimic.jarvis

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class BehaviorCoreTest {
    @Test
    fun promptContainsIdentityContactAndRules() {
        val mem = TwinMemory()
        mem.identity = "test owner voice"
        mem.contactNotes["simran"] = "roast ok with simran"
        val prompt = BehaviorCore.buildPrompt(mem, "Simran", AppInfo.WHATSAPP, emptyList())
        assertTrue(prompt.contains("test owner voice"))
        assertTrue(prompt.contains("roast ok with simran"))
        assertTrue(prompt.contains("Never Gurmukhi"))
    }

    @Test
    fun bannedScriptDetection() {
        val devanagari = String(charArrayOf(0x0915.toChar(), 0x0948.toChar(), 0x0938.toChar(), 0x0947.toChar()))
        val gurmukhi = String(charArrayOf(0x0A15.toChar(), 0x0A3F.toChar(), 0x0A35.toChar(), 0x0A3E.toChar()))
        assertTrue(BehaviorCore.containsBannedScript(devanagari))
        assertTrue(BehaviorCore.containsBannedScript(gurmukhi))
        assertFalse(BehaviorCore.containsBannedScript("oye fer, scene set hai"))
    }

    @Test
    fun promptIncludesStatsAndStoredProfile() {
        val mem = TwinMemory()
        mem.stats = TwinStats(samples = 10, words = 80, emoji = 2, slang = 5, lower = 7)
        mem.people["simran"] = PersonProfileMemory(
            goal = "hangout",
            topics = mutableListOf("Music"),
            likes = mutableListOf("music"),
            dislikes = mutableListOf(),
            summary = "music lover, short texter"
        )
        val prompt = BehaviorCore.buildPrompt(mem, "Simran", AppInfo.WHATSAPP, emptyList())
        assertTrue(prompt.contains("typing fingerprint"))
        assertTrue(prompt.contains("music lover"))
        assertTrue(prompt.contains("hangout"))
    }

    @Test
    fun rawChatAnalyzerSkipsOwnerLines() {
        val p = TopicAnalyzer.analyzeRawChat("You: hello there gym plan?\nHer: i love movies\nHer: gym is boring, i hate it")
        assertTrue(p.topics.contains("Movies"))
        assertTrue(p.likes.any { it.contains("movies", ignoreCase = true) })
    }

    @Test
    fun topicAnalyzerFindsTopicsLikesDislikes() {
        val p = TopicAnalyzer.analyze(
            listOf(
                "i love music and chai",
                "cricket is boring, i really hate it",
                "kal saturday ko plan karte hai kya?"
            )
        )
        assertTrue(p.topics.contains("Music"))
        assertTrue(p.topics.contains("Food"))
        assertTrue(p.likes.any { it.contains("music", ignoreCase = true) })
        assertTrue(p.dislikes.isNotEmpty())
    }
}
