package com.mimic.jarvis

object AppInfo {
    const val WHATSAPP = "com.whatsapp"
    const val WHATSAPP_W4B = "com.whatsapp.w4b"
    const val INSTAGRAM = "com.instagram.android"
    const val SNAPCHAT = "com.snapchat.android"
    const val TELEGRAM = "org.telegram.messenger"
    const val SMS_GOOGLE = "com.google.android.apps.messaging"
    const val SMS_DEFAULT = "com.android.mms"

    val SUPPORTED = setOf(WHATSAPP, WHATSAPP_W4B, INSTAGRAM, SNAPCHAT, TELEGRAM, SMS_GOOGLE, SMS_DEFAULT)

    fun label(pkg: String): String = when (pkg) {
        WHATSAPP, WHATSAPP_W4B -> "WhatsApp"
        INSTAGRAM -> "Instagram"
        SNAPCHAT -> "Snapchat"
        TELEGRAM -> "Telegram"
        SMS_GOOGLE, SMS_DEFAULT -> "SMS"
        else -> "Chat"
    }

    /** Apps whose notifications usually lack a direct-reply action: draft + copy/open assist. */
    fun isAssist(pkg: String): Boolean = pkg == INSTAGRAM || pkg == SNAPCHAT
}

object TopicAnalyzer {
    private val TOPICS: List<Pair<String, Regex>> = listOf(
        "Cricket" to Regex("(?i)\\b(cricket|ipl|match|kohli|rohit|wicket|batting|football)\\b"),
        "Music" to Regex("(?i)\\b(singing|song|songs|music|playlist|gaana|gana|concert|album)\\b"),
        "Food" to Regex("(?i)\\b(food|eat|hungry|khana|parantha|pizza|biryani|chai|coffee|cake|momos|restaurant|bhukh)\\b"),
        "Travel" to Regex("(?i)\\b(travel|trip|vacation|ghum|pahad|goa|manali|jaipur|delhi|leh|ladakh)\\b"),
        "Movies" to Regex("(?i)\\b(movie|movies|film|series|show|netflix|actor|actress)\\b"),
        "Shopping" to Regex("(?i)\\b(shopping|clothes|dress|sale|jewellery|makeup|sneakers)\\b"),
        "Fitness" to Regex("(?i)\\b(gym|workout|yoga|fitness|diet|running|weight|exercise)\\b"),
        "Work/Study" to Regex("(?i)\\b(work|office|exam|study|college|job|boss|meeting|class|assignment)\\b"),
        "Family" to Regex("(?i)\\b(mummy|papa|mom|dad|bhai|behen|sister|brother|family|cousin)\\b"),
        "Memes/Gossip" to Regex("(?i)\\b(meme|memes|funny|gossip|drama|crush|posted|viral|reel|reels)\\b")
    )

    private const val LIKE_WORDS = "love|like|favourite|favorite|pasand|best|mast|obsessed"
    private val likeRe = Regex("(?i)\\b($LIKE_WORDS)\\b\\s+([^.\\n]{2,34})")
    private val dislikeRe = Regex("(?i)\\b(hate|hated|dislike|boring|bore|annoying)\\b\\s+([^.\\n]{2,34})")

    data class Profile(
        val topics: List<String>,
        val likes: List<String>,
        val dislikes: List<String>,
        val summary: String
    )

    fun analyzeRawChat(raw: String): Profile {
        val hers = mutableListOf<String>()
        raw.lineSequence().map { it.trim() }.filter { it.isNotBlank() }.forEach { line ->
            val idx = line.indexOf(':')
            if (idx in 1..30) {
                val who = line.substring(0, idx).trim().lowercase()
                if (who in setOf("you", "me", "user", "mimic", "tu", "i")) return@forEach
                val body = line.substring(idx + 1).trim()
                if (body.isNotBlank()) hers += body
            } else {
                hers += line
            }
        }
        return analyze(hers)
    }

    fun analyze(incomingTexts: List<String>): Profile {
        if (incomingTexts.isEmpty()) return Profile(emptyList(), emptyList(), emptyList(), "no history yet")
        val text = incomingTexts.joinToString("\n")
        val topics = TOPICS.filter { it.second.containsMatchIn(text) }.map { it.first }
        fun capture(re: Regex): List<String> {
            val seen = mutableSetOf<String>()
            val out = mutableListOf<String>()
            re.findAll(text).forEach { m ->
                val v = m.groupValues[2].trim().trim(',', ' ', '.', '!', '?')
                val key = v.lowercase()
                if (v.length >= 2 && seen.add(key)) out += v
            }
            return out.take(5)
        }
        val likes = capture(likeRe)
        val dislikes = capture(dislikeRe)
        val words = text.split(Regex("\\s+")).filter { it.isNotBlank() }.size
        val avg = words / incomingTexts.size
        val style = when {
            avg <= 7 -> "short-burst texter"
            avg >= 18 -> "detailed texter"
            else -> "medium texter"
        }
        val parts = mutableListOf(style)
        if (topics.isNotEmpty()) parts += "big topics: " + topics.take(3).joinToString(", ")
        if (likes.isNotEmpty()) parts += "likes: " + likes.take(3).joinToString(", ")
        if (dislikes.isNotEmpty()) parts += "avoids: " + dislikes.take(2).joinToString(", ")
        return Profile(topics, likes, dislikes, parts.joinToString(" · "))
    }
}

object BehaviorCore {

    /** Pure lesson extraction from a draft -> owner edit. Unit-tested. */
    fun editLesson(original: String, edited: String): String? {
        val o = original.trim(); val e = edited.trim()
        if (o.isBlank() || e.isBlank() || o.equals(e, ignoreCase = true)) return null
        val ow = o.split(Regex("\\s+")).size
        val ew = e.split(Regex("\\s+")).size
        val jokes = mutableListOf<String>()
        if (ew < ow) jokes += "prefers shorter replies (draft $ow words -> sent $ew)"
        if (ew > ow + 3) jokes += "likes fuller replies than drafts ($ow -> $ew words)"
        if (e.firstOrNull()?.isLowerCase() == true && o.firstOrNull()?.isUpperCase() == true) jokes += "prefers lowercase starts"
        val emojiRe = Regex("[\u2600-\u27BF\uD83C-\uDFFF]")
        val oEm = emojiRe.containsMatchIn(o); val eEm = emojiRe.containsMatchIn(e)
        if (!oEm && eEm) jokes += "adds emoji where drafts had none"
        if (oEm && !eEm) jokes += "drops emoji from drafts"
        val slang = Regex("(?i)\\b(oye|yaar|fer|haan|hor|bas|kya|chal|bilkul|veere|kida)\\b")
        if (!slang.containsMatchIn(o) && slang.containsMatchIn(e)) jokes += "adds desi slang/flavour"
        if (jokes.isEmpty()) jokes += "rewrites drafts in own words"
        return "Owner edit lesson: " + jokes.joinToString("; ")
    }

    fun buildPrompt(
        memory: TwinMemory,
        contact: String,
        pkg: String,
        recent: List<ChatMessage>
    ): String {
        val incoming = recent.filter { !it.outgoing && it.contact.equals(contact, true) }.map { it.text }
        val derived = TopicAnalyzer.analyze(incoming)
        val stored = memory.people[contact.lowercase()]
        val profile = if (stored != null && (stored.summary.isNotBlank() || stored.topics.isNotEmpty())) {
            TopicAnalyzer.Profile(stored.topics, stored.likes, stored.dislikes, stored.summary.ifBlank { derived.summary })
        } else derived
        val note = memory.contactNotes[contact.lowercase()] ?: ""
        val appLabel = AppInfo.label(pkg)
        val lines = mutableListOf<String>()
        lines += "You are the owner's chat twin on $appLabel. Owner identity: ${memory.identity}"
        lines += "Language: romanized Punjabi/Hinglish first, Hindi rare. Never Gurmukhi or Devanagari. Short casual messages; split into at most 2 bubbles separated by a newline. Use 'tu' with friends and 'tusi' with elders."
        if (memory.interests.isNotBlank()) lines += "Owner interests/vibe: ${memory.interests}"
        val st = memory.stats
        if (st.samples > 0) {
            val avg = st.words / st.samples
            lines += "Owner typing fingerprint from ${st.samples} own messages: avg $avg words/msg, desi slang in ${st.slang * 100 / st.samples}%, emoji in ${st.emoji * 100 / st.samples}%, lowercase starts ${st.lower * 100 / st.samples}%. Match it."
        }
        val d = memory.dials
        lines += "Style dials (self-adjusting): humour ${d.humor}/100, warmth ${d.warmth}/100, chaos ${d.chaos}/100, emoji ${d.emoji}/100, slang ${d.slang}/100, brevity ${d.brevity}/100, punjabi ${d.punjabi}/100, hindi-rare ${d.hindi}/100."
        if (memory.lessons.isNotEmpty()) {
            lines += "Learned from the owner's own behaviour:"
            memory.lessons.takeLast(10).forEach { lines += "- $it" }
        }
        if (memory.examples.isNotEmpty()) {
            lines += "Write exactly like these owner lines:"
            memory.examples.take(10).forEach { lines += "- $it" }
        }
        if (note.isNotBlank()) lines += "This friend ($contact): $note"
        lines += "Person profile from past chats with $contact: ${profile.summary}"
        if (profile.topics.isNotEmpty()) lines += "Her topics: ${profile.topics.joinToString(", ")}. Use them naturally; do not repeat a topic already used in the last replies."
        if (profile.likes.isNotEmpty()) lines += "She likes: ${profile.likes.joinToString(", ")}"
        if (profile.dislikes.isNotEmpty()) lines += "She dislikes/avoids: ${profile.dislikes.joinToString(", ")} — never push these."
        val goal = stored?.goal ?: "chat"
        lines += "Conversation goal with this friend: $goal. Keep it natural and consistent; use her interests as callbacks and do not repeat a topic you already used in recent replies. Only move toward a hangout if she clearly shows interest, and never pressure."
        lines += "Hard rules:"
        memory.rules.forEach { lines += "- $it" }
        lines += "If the topic is serious, emotional, money-related, or an emergency, do not reply — stop."
        val history = recent.takeLast(12).joinToString("\n") { m ->
            (if (m.outgoing) "Owner: " else "$contact: ") + m.text
        }
        if (history.isNotBlank()) lines += "\nRecent conversation:\n$history"
        return lines.joinToString("\n")
    }

    fun containsBannedScript(text: String): Boolean =
        text.any { it.code in 0x0900..0x097F || it.code in 0x0A00..0x0A7F }
}

enum class GateAction { ALLOW, APPROVAL, HANDOFF, BLOCK }

data class Verdict(val action: GateAction, val reason: String = "")

object SafetyGate {
    private val SENSITIVE = listOf(
        "emergency", "hospital", "passed away", "funeral", "i need help", "call me",
        "not okay", "not ok", "kuch ho gaya", "serious baat"
    )
    private val OTP_WORDS = listOf("otp", "one-time", "verification code", "your code is", "bank", "atm pin")
    private val ROMANTIC = Regex("(?i)\\b(love|miss you|miss u|cute|date|night ?out|ghumne|dinner|jaan|baby|crush)\\b")
    private val PLAN = Regex("(?i)\\b(plan|tonight|tomorrow|saturday|sunday|weekend|milte|chalte|night ?out|dinner|party)\\b")

    fun evaluate(
        pkg: String,
        incoming: String,
        draft: String,
        goal: String = "chat",
        hasDirectReply: Boolean = false
    ): Verdict {
        val inc = incoming.lowercase()
        // OTP / banking style messages are never read into replies or auto-handled.
        if (OTP_WORDS.any { inc.contains(it) }) return Verdict(GateAction.BLOCK, "OTP/banking safety")
        if (SENSITIVE.any { inc.contains(it) }) return Verdict(GateAction.HANDOFF, "Serious topic — owner only")
        if (AppInfo.isAssist(pkg) && !hasDirectReply) return Verdict(GateAction.APPROVAL, "${AppInfo.label(pkg)} assist mode")
        val whole = "$incoming $draft"
        val food = Regex("(?i)\\b(food|eat|khana|khaana|chai|coffee|cake|pizza|biryani|bhukh)\\b").containsMatchIn(whole)
        if (goal == "hangout" && (PLAN.containsMatchIn(whole) || food)) return Verdict(GateAction.APPROVAL, "Your hangout goal")
        if (PLAN.containsMatchIn(whole)) return Verdict(GateAction.APPROVAL, "Plan / commitment")
        if (ROMANTIC.containsMatchIn(whole)) return Verdict(GateAction.APPROVAL, "Romantic tone")
        return Verdict(GateAction.ALLOW)
    }
}
