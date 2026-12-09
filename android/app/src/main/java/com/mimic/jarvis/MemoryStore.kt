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
)

data class TwinMemory(
    var identity: String = "casual desi friend — short replies, funny, full effort for close friends, respectful with elders",
    var interests: String = "cricket, music, food, travel, memes",
    var examples: MutableList<String> = mutableListOf("oye fer?", "haan yaar, done.", "screenshot bhej", "tu tension na le"),
    var contactNotes: MutableMap<String, String> = mutableMapOf(
        "simran" to "best friend · roast + meme tone ok · never formal English",
        "garry" to "work friend · short + practical · deadline mode",
        "mehak" to "sweet friend · warm + teasing · decisive on small choices",
        "kiara" to "Snapchat friend · playful, short texts · assist mode",
        "mummy" to "respectful · no slang, no roast · caring close"
    ),
    var contactModes: MutableMap<String, String> = mutableMapOf(),
    var people: MutableMap<String, PersonProfileMemory> = mutableMapOf(),
    var stats: TwinStats = TwinStats(),
    var rules: MutableList<String> = mutableListOf(
        "Reply romanized only. Punjabi/Hinglish first, Hindi rare. Never Gurmukhi or Devanagari script.",
        "Short casual messages, often split into 2 bubbles. Lowercase is fine.",
        "Never auto-reply to OTP, banking, or emergency topics — hand the chat back to the owner.",
        "Spicy means flirty / roast / meme tone with close friends only. No explicit content."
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
    private const val TWIN_KEY = "pack_v1"
    private const val CHAT_KEY = "chats_v1"
    private const val APPROVALS_KEY = "approvals_v1"
    private const val LOGS_KEY = "logs_v1"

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
        saveTwin(ctx, mem)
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
