package com.mimic.jarvis

import org.junit.Assert.assertEquals
import org.junit.Test

class SafetyGateTest {
    @Test
    fun otpIsBlocked() {
        val v = SafetyGate.evaluate(AppInfo.WHATSAPP, "Your OTP is 123456", "ok")
        assertEquals(GateAction.BLOCK, v.action)
    }

    @Test
    fun seriousTopicHandsOff() {
        val v = SafetyGate.evaluate(AppInfo.WHATSAPP, "yaar kuch ho gaya hai, call me", "bol")
        assertEquals(GateAction.HANDOFF, v.action)
    }

    @Test
    fun planNeedsApproval() {
        val v = SafetyGate.evaluate(AppInfo.WHATSAPP, "aaj da plan ki hai?", "main ready haan")
        assertEquals(GateAction.APPROVAL, v.action)
    }

    @Test
    fun snapchatIsAssistApproval() {
        val v = SafetyGate.evaluate(AppInfo.SNAPCHAT, "hello", "oye hoye")
        assertEquals(GateAction.APPROVAL, v.action)
    }

    @Test
    fun hangoutGoalFoodNeedsApproval() {
        val v = SafetyGate.evaluate(AppInfo.WHATSAPP, "chai peete hai?", "haan chai pakki", goal = "hangout")
        assertEquals(GateAction.APPROVAL, v.action)
    }

    @Test
    fun instagramWithDirectReplyActionCanAllow() {
        val v = SafetyGate.evaluate(AppInfo.INSTAGRAM, "kha liya?", "haan yaar", hasDirectReply = true)
        assertEquals(GateAction.ALLOW, v.action)
    }

    @Test
    fun normalChatAllowed() {
        val v = SafetyGate.evaluate(AppInfo.WHATSAPP, "kha liya tune?", "haan yaar, kha liya")
        assertEquals(GateAction.ALLOW, v.action)
    }
}
