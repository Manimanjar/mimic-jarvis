package com.mimic.jarvis

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

data class PersonProfileMemory(
    var goal: String = "chat",
    var topics: MutableList<String> = mutableListOf(),
    var likes: MutableList<String> = mutableListOf(),
    var dislikes: MutableList<String> = mutableListOf(),
    var summary: String = ""
)

data class TwinStats(
    var samples: Int = 0,
    var words: Int = 0,
    var emoji: Int = 0,
    var slang: Int = 0,
    var lower: Int = 0
) {
    /** Gently move dials toward the owner's observed fingerprint. */
    fun adjustedDials(cur: StyleDials): StyleDials {
        if (samples < 3) return cur
        fun move(from: Int, target: Int): Int =
            (from + ((target - from) * 0.15f).toInt()).coerceIn(0, 100)
        val avgWords = words / samples
        val brevityTarget = when {
            avgWords <= 7 -> 75
            avgWords >= 18 -> 25
            else -> 45
        }
        return StyleDials(
            humor = cur.humor,
            warmth = cur.warmth,
            chaos = cur.chaos,
            emoji = move(cur.emoji, emoji * 100 / samples),
            slang = move(cur.slang, (slang + lower) * 50 / samples),
            brevity = move(cur.brevity, brevityTarget),
            punjabi = cur.punjabi,
            hindi = cur.hindi
        )
    }
}

data class StyleDials(
    var humor: Int = 70,
    var warmth: Int = 75,
    var chaos: Int = 40,
    var emoji: Int = 40,
    var slang: Int = 65,
    var brevity: Int = 45,
    var punjabi: Int = 60,
    var hindi: Int = 12
)

data class TwinMemory(
    var identity: String = "friendly and natural. Mirror the other person's language, tone, humour and message length. Reply in romanized Hinglish/Punglish when they use it, plain English when they use English. Short, human texts.",
    var interests: String = "",
    var examples: MutableList<String> = mutableListOf(),
    var contactNotes: MutableMap<String, String> = mutableMapOf(),
    var contactModes: MutableMap<String, String> = mutableMapOf(),
    var people: MutableMap<String, PersonProfileMemory> = mutableMapOf(),
    var stats: TwinStats = TwinStats(),
    var dials: StyleDials = StyleDials(),
    var lessons: MutableList<String> = mutableListOf(),
    var rules: MutableList<String> = mutableListOf(
        "Match the contact's language and script. If they write romanized Hinglish/Punglish, reply romanized only (no Gurmukhi/Devanagari unless they use it). Hindi rare unless they use Hindi.",
        "Short casual messages, often split into 2 bubbles. Lowercase is fine when the owner or contact uses it.",
        "Never auto-reply to OTP, banking, or emergency topics — hand the chat back to the owner.",
        "Spicy means flirty / roast / meme tone only when the conversation is already there. No explicit content, no pressure."
    )
)

data class EngineSettings(
    var engine: String = "mock",
    var provider: String = "openrouter",
    var baseUrl: String = "https://openrouter.ai/api/v1",
    var model: String = "",
    var apiKey: String = ""
)

data class ChatMessage(
    val pkg: String,
    val contact: String,
    val text: String,
    val outgoing: Boolean,
    val ts: Long = System.currentTimeMillis()
)

data class Approval(
    val id: String,
    val pkg: String,
    val contact: String,
    val incoming: String,
    val draft: String,
    val reason: String,
    val ts: Long = System.currentTimeMillis()
)

object MemoryStore {
    private const val TWIN_PREFS = "twin_memory"
    private const val DATA_PREFS = "mimic_data"
    private const val TWIN_KEY = "pack_v2"
    private const val CHAT_KEY = "chats_v2"
    private const val APPROVALS_KEY = "approvals_v2"
    private const val LOGS_KEY = "logs_v2"

    // ---------- twin memory ----------
    @Synchronized
    fun loadTwin(ctx: Context): TwinMemory {
        val raw = ctx.getSharedPreferences(TWIN_PREFS, Context.MODE_PRIVATE).getString(TWIN_KEY, null)
            ?: return TwinMemory()
        return try {
            twinFromJson(JSONObject(raw))
        } catch (_: Exception) {
            TwinMemory()
        }
    }

    @Synchronized
    fun saveTwin(ctx: Context, mem: TwinMemory) {
        ctx.getSharedPreferences(TWIN_PREFS, Context.MODE_PRIVATE).edit()
            .putString(TWIN_KEY, twinToJson(mem).toString()).apply()
    }

    fun twinToJson(mem: TwinMemory): JSONObject {
        val o = JSONObject()
        o.put("identity", mem.identity)
        o.put("interests", mem.interests)
        o.put("examples", JSONArray(mem.examples))
        val notes = JSONObject()
        mem.contactNotes.forEach { (k, v) -> notes.put(k.lowercase(), v) }
        o.put("contacts", notes)
        val modes = JSONObject()
        mem.contactModes.forEach { (k, v) -> modes.put(k.lowercase(), v) }
        o.put("contactModes", modes)
        val st = JSONObject()
        st.put("samples", mem.stats.samples); st.put("words", mem.stats.words)
        st.put("emoji", mem.stats.emoji); st.put("slang", mem.stats.slang); st.put("lower", mem.stats.lower)
        o.put("stats", st)
        val people = JSONObject()
        mem.people.forEach { (k, prof) ->
            val po = JSONObject()
            po.put("goal", prof.goal)
            po.put("topics", JSONArray(prof.topics))
            po.put("likes", JSONArray(prof.likes))
            po.put("dislikes", JSONArray(prof.dislikes))
            po.put("summary", prof.summary)
            people.put(k.lowercase(), po)
        }
        o.put("people", people)
        val d = JSONObject()
        d.put("humor", mem.dials.humor); d.put("warmth", mem.dials.warmth); d.put("chaos", mem.dials.chaos)
        d.put("emoji", mem.dials.emoji); d.put("slang", mem.dials.slang); d.put("brevity", mem.dials.brevity)
        d.put("punjabi", mem.dials.punjabi); d.put("hindi", mem.dials.hindi)
        o.put("dials", d)
        o.put("lessons", JSONArray(mem.lessons))
        o.put("rules", JSONArray(mem.rules))
        return o
    }

    fun twinFromJson(o: JSONObject): TwinMemory {
        val mem = TwinMemory()
        if (o.has("identity")) mem.identity = o.optString("identity", mem.identity)
        if (o.has("interests")) mem.interests = o.optString("interests", mem.interests)
        val ex = o.optJSONArray("examples")
        if (ex != null) {
            val list = mutableListOf<String>()
            for (i in 0 until ex.length()) list += ex.optString(i)
            mem.examples = list
        }
        val notes = o.optJSONObject("contacts")
        if (notes != null) {
            val map = mutableMapOf<String, String>()
            notes.keys().forEachRemaining { k -> map[k.lowercase()] = notes.optString(k) }
            mem.contactNotes = map
        }
        val modesObj = o.optJSONObject("contactModes")
        if (modesObj != null) {
            val map = mutableMapOf<String, String>()
            modesObj.keys().forEachRemaining { k -> map[k.lowercase()] = modesObj.optString(k, "auto") }
            mem.contactModes = map
        }
        val stObj = o.optJSONObject("stats")
        if (stObj != null) {
            mem.stats = TwinStats(
                samples = stObj.optInt("samples", 0),
                words = stObj.optInt("words", 0),
                emoji = stObj.optInt("emoji", 0),
                slang = stObj.optInt("slang", 0),
                lower = stObj.optInt("lower", 0)
            )
        }
        val peopleObj = o.optJSONObject("people")
        if (peopleObj != null) {
            val map = mutableMapOf<String, PersonProfileMemory>()
            peopleObj.keys().forEachRemaining { k ->
                val po = peopleObj.optJSONObject(k)
                if (po != null) {
                    fun strList(key: String): MutableList<String> {
                        val arr = po.optJSONArray(key)
                        val out = mutableListOf<String>()
                        if (arr != null) for (i in 0 until arr.length()) out += arr.optString(i)
                        return out
                    }
                    map[k.lowercase()] = PersonProfileMemory(
                        goal = po.optString("goal", "chat"),
                        topics = strList("topics"),
                        likes = strList("likes"),
                        dislikes = strList("dislikes"),
                        summary = po.optString("summary", "")
                    )
                }
            }
            mem.people = map
        }
        val dialsObj = o.optJSONObject("dials")
        if (dialsObj != null) {
            mem.dials = StyleDials(
                humor = dialsObj.optInt("humor", mem.dials.humor),
                warmth = dialsObj.optInt("warmth", mem.dials.warmth),
                chaos = dialsObj.optInt("chaos", mem.dials.chaos),
                emoji = dialsObj.optInt("emoji", mem.dials.emoji),
                slang = dialsObj.optInt("slang", mem.dials.slang),
                brevity = dialsObj.optInt("brevity", mem.dials.brevity),
                punjabi = dialsObj.optInt("punjabi", mem.dials.punjabi),
                hindi = dialsObj.optInt("hindi", mem.dials.hindi)
            )
        }
        val lessonsArr = o.optJSONArray("lessons")
        if (lessonsArr != null) {
            val list = mutableListOf<String>()
            for (i in 0 until lessonsArr.length()) list += lessonsArr.optString(i)
            mem.lessons = list
        }
        val rules = o.optJSONArray("rules")
        if (rules != null) {
            val list = mutableListOf<String>()
            for (i in 0 until rules.length()) list += rules.optString(i)
            if (list.isNotEmpty()) mem.rules = list
        }
        return mem
    }

    fun exportJson(ctx: Context): String {
        val o = JSONObject()
        o.put("app", "Mimic Twin Memory")
        o.put("version", 1)
        o.put("memory", twinToJson(loadTwin(ctx)))
        return o.toString(2)
    }

    fun importJson(ctx: Context, text: String): Boolean {
        return try {
            val parsed = JSONObject(text)
            val memObj = if (parsed.has("memory")) parsed.getJSONObject("memory") else parsed
            saveTwin(ctx, twinFromJson(memObj))
            true
        } catch (_: Exception) {
            false
        }
    }

    @Synchronized
    fun learnFromUser(ctx: Context, text: String) {
        val mem = loadTwin(ctx)
        val st = mem.stats
        st.samples++
        st.words += text.trim().split(Regex("\\s+")).filter { it.isNotBlank() }.size
        if (text.any { it.code in 0x1F300..0x1FAFF || it.code in 0x2600..0x27BF }) st.emoji++
        if (Regex("(?i)\\b(oye|yaar|fer|haan|hor|bas|kya|chal|bilkul|veere|kida)\\b").containsMatchIn(text)) st.slang++
        if (text.trim().firstOrNull()?.isLowerCase() == true) st.lower++
        mem.dials = st.adjustedDials(mem.dials)
        saveTwin(ctx, mem)
    }

    /** Owner talking to Mimic directly: style lines become examples; instructions become rules/facts. */
    @Synchronized
    fun learnFromTeach(ctx: Context, text: String) {
        val t = text.trim()
        if (t.isBlank()) return
        val mem = loadTwin(ctx)
        val low = t.lowercase()
        when {
            low.contains("never") || low.contains("don't say") || low.contains("dont say") || low.contains("stop saying") -> {
                if (!mem.rules.contains(t) && mem.rules.size < 40) mem.rules.add(0, t)
            }
            low.startsWith("i like") || low.startsWith("i love") || low.startsWith("i hate") ||
                low.startsWith("my favourite") || low.startsWith("my favorite") || low.startsWith("i am") || low.startsWith("i'm") -> {
                if (!mem.interests.contains(t)) {
                    mem.interests = (mem.interests + " · " + t).trim(' ', '·').take(600)
                }
                if (!mem.lessons.contains("Owner fact: $t")) mem.lessons.add("Owner fact: $t")
            }
            else -> {
                val st = mem.stats
                st.samples++
                st.words += t.split(Regex("\\s+")).filter { it.isNotBlank() }.size
                if (t.any { it.code in 0x1F300..0x1FAFF || it.code in 0x2600..0x27BF }) st.emoji++
                if (Regex("(?i)\\b(oye|yaar|fer|haan|hor|bas|kya|chal|bilkul|veere|kida)\\b").containsMatchIn(t)) st.slang++
                if (t.firstOrNull()?.isLowerCase() == true) st.lower++
                mem.dials = st.adjustedDials(mem.dials)
                if (t.length in 2..140 && !mem.examples.contains(t)) {
                    mem.examples.add(t)
                    if (mem.examples.size > 40) mem.examples = mem.examples.takeLast(40).toMutableList()
                }
            }
        }
        saveTwin(ctx, mem)
    }

    /** An unchanged approved draft is an endorsed style sample. */
    @Synchronized
    fun recordAcceptedDraft(ctx: Context, draft: String) {
        val t = draft.trim()
        if (t.isBlank()) return
        val mem = loadTwin(ctx)
        val st = mem.stats
        st.samples++
        st.words += t.split(Regex("\\s+")).filter { it.isNotBlank() }.size
        mem.dials = st.adjustedDials(mem.dials)
        if (t.length in 2..140 && !mem.examples.contains(t)) {
            mem.examples.add(t)
            if (mem.examples.size > 40) mem.examples = mem.examples.takeLast(40).toMutableList()
        }
        saveTwin(ctx, mem)
    }

    fun setPendingEdit(ctx: Context, contact: String, draft: String) {
        ctx.getSharedPreferences(DATA_PREFS, Context.MODE_PRIVATE).edit()
            .putString("pending_edit_contact", contact)
            .putString("pending_edit_draft", draft)
            .apply()
    }

    fun pendingEdit(ctx: Context): Pair<String, String>? {
        val p = ctx.getSharedPreferences(DATA_PREFS, Context.MODE_PRIVATE)
        val c = p.getString("pending_edit_contact", null) ?: return null
        val d = p.getString("pending_edit_draft", "") ?: ""
        return c to d
    }

    fun clearPendingEdit(ctx: Context) {
        ctx.getSharedPreferences(DATA_PREFS, Context.MODE_PRIVATE).edit()
            .remove("pending_edit_contact").remove("pending_edit_draft").apply()
    }

    /** Turn an owner edit into a stored lesson + style example. */
    @Synchronized
    fun recordEditLesson(ctx: Context, contact: String, original: String, edited: String) {
        val lesson = BehaviorCore.editLesson(original, edited) ?: return
        val mem = loadTwin(ctx)
        if (!mem.lessons.contains(lesson)) mem.lessons.add(lesson)
        if (mem.lessons.size > 30) mem.lessons = mem.lessons.takeLast(30).toMutableList()
        val t = edited.trim()
        if (t.length in 2..140 && !mem.examples.contains(t)) {
            mem.examples.add(t)
            if (mem.examples.size > 40) mem.examples = mem.examples.takeLast(40).toMutableList()
        }
        saveTwin(ctx, mem)
    }

    fun savePersonProfile(ctx: Context, contact: String, profile: TopicAnalyzer.Profile, goal: String) {
        val mem = loadTwin(ctx)
        val existing = mem.people[contact.lowercase()]
        mem.people[contact.lowercase()] = PersonProfileMemory(
            goal = goal.ifBlank { existing?.goal ?: "chat" },
            topics = profile.topics.toMutableList(),
            likes = profile.likes.toMutableList(),
            dislikes = profile.dislikes.toMutableList(),
            summary = profile.summary
        )
        saveTwin(ctx, mem)
    }

    fun trustContact(ctx: Context, contact: String) {
        if (contact.isBlank()) return
        val mem = loadTwin(ctx)
        mem.contactModes[contact.lowercase()] = "auto"
        saveTwin(ctx, mem)
    }

    fun engineEnabled(ctx: Context): Boolean =
        ctx.getSharedPreferences(DATA_PREFS, Context.MODE_PRIVATE).getBoolean("engine_enabled", true)

    fun setEngineEnabled(ctx: Context, on: Boolean) {
        ctx.getSharedPreferences(DATA_PREFS, Context.MODE_PRIVATE).edit()
            .putBoolean("engine_enabled", on).apply()
    }

    fun latestTarget(ctx: Context): Pair<String, String>? {
        val last = loadChats(ctx).lastOrNull { !it.outgoing } ?: return null
        return last.pkg to last.contact
    }

    // ---------- engine settings (device-local, never exported) ----------
    fun loadEngine(ctx: Context): EngineSettings {
        val p = ctx.getSharedPreferences(DATA_PREFS, Context.MODE_PRIVATE)
        return EngineSettings(
            engine = p.getString("engine", "mock") ?: "mock",
            provider = p.getString("provider", "openrouter") ?: "openrouter",
            baseUrl = p.getString("baseUrl", "https://openrouter.ai/api/v1") ?: "https://openrouter.ai/api/v1",
            model = p.getString("model", "") ?: "",
            apiKey = p.getString("apiKey", "") ?: ""
        )
    }

    fun saveEngine(ctx: Context, s: EngineSettings) {
        ctx.getSharedPreferences(DATA_PREFS, Context.MODE_PRIVATE).edit()
            .putString("engine", s.engine)
            .putString("provider", s.provider)
            .putString("baseUrl", s.baseUrl)
            .putString("model", s.model)
            .putString("apiKey", s.apiKey)
            .apply()
    }

    // ---------- conversations ----------
    @Synchronized
    fun appendChat(ctx: Context, msg: ChatMessage) {
        val all = loadChats(ctx).toMutableList()
        all += msg
        saveChats(ctx, all.takeLast(300))
    }

    @Synchronized
    fun loadChats(ctx: Context): List<ChatMessage> {
        val raw = ctx.getSharedPreferences(DATA_PREFS, Context.MODE_PRIVATE).getString(CHAT_KEY, null)
            ?: return emptyList()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                ChatMessage(
                    pkg = o.optString("pkg"),
                    contact = o.optString("contact"),
                    text = o.optString("text"),
                    outgoing = o.optBoolean("outgoing"),
                    ts = o.optLong("ts", System.currentTimeMillis())
                )
            }
        } catch (_: Exception) {
            emptyList()
        }
    }

    private fun saveChats(ctx: Context, chats: List<ChatMessage>) {
        val arr = JSONArray()
        chats.forEach { m ->
            val o = JSONObject()
            o.put("pkg", m.pkg); o.put("contact", m.contact); o.put("text", m.text)
            o.put("outgoing", m.outgoing); o.put("ts", m.ts)
            arr.put(o)
        }
        ctx.getSharedPreferences(DATA_PREFS, Context.MODE_PRIVATE).edit().putString(CHAT_KEY, arr.toString()).apply()
    }

    fun recentFor(ctx: Context, contact: String, limit: Int = 20): List<ChatMessage> =
        loadChats(ctx).filter { it.contact.equals(contact, ignoreCase = true) }.takeLast(limit)

    // ---------- approvals ----------
    @Synchronized
    fun loadApprovals(ctx: Context): MutableList<Approval> {
        val raw = ctx.getSharedPreferences(DATA_PREFS, Context.MODE_PRIVATE).getString(APPROVALS_KEY, null)
            ?: return mutableListOf()
        return try {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                val o = arr.getJSONObject(i)
                Approval(
                    id = o.optString("id"),
                    pkg = o.optString("pkg"),
                    contact = o.optString("contact"),
                    incoming = o.optString("incoming"),
                    draft = o.optString("draft"),
                    reason = o.optString("reason"),
                    ts = o.optLong("ts", System.currentTimeMillis())
                )
            }.toMutableList()
        } catch (_: Exception) {
            mutableListOf()
        }
    }

    @Synchronized
    fun saveApprovals(ctx: Context, approvals: List<Approval>) {
        val arr = JSONArray()
        approvals.forEach { a ->
            val o = JSONObject()
            o.put("id", a.id); o.put("pkg", a.pkg); o.put("contact", a.contact)
            o.put("incoming", a.incoming); o.put("draft", a.draft); o.put("reason", a.reason); o.put("ts", a.ts)
            arr.put(o)
        }
        ctx.getSharedPreferences(DATA_PREFS, Context.MODE_PRIVATE).edit().putString(APPROVALS_KEY, arr.toString()).apply()
    }

    // ---------- activity log ----------
    @Synchronized
    fun appendLog(ctx: Context, line: String) {
        val p = ctx.getSharedPreferences(DATA_PREFS, Context.MODE_PRIVATE)
        val cur = (p.getString(LOGS_KEY, "") ?: "").lineSequence().toList()
        val next = (listOf(line) + cur).take(100).joinToString("\n")
        p.edit().putString(LOGS_KEY, next).apply()
    }

    fun loadLogs(ctx: Context): String =
        ctx.getSharedPreferences(DATA_PREFS, Context.MODE_PRIVATE).getString(LOGS_KEY, "") ?: ""
}
