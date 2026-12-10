package com.mimic.jarvis

import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

interface ReplyEngine {
    fun generate(systemPrompt: String, incoming: String, recent: List<ChatMessage>): String?
}

object ScriptGuard {
    fun clean(text: String?): String? {
        val t = text?.trim()?.take(800) ?: return null
        if (t.isEmpty()) return null
        if (BehaviorCore.containsBannedScript(t)) return null
        return t
    }
}

/** Offline template engine — the prototype voice, also the fallback when a cloud engine fails. */
class MockReplyEngine : ReplyEngine {
    private val topicCallbacks = mapOf(
        "Cricket" to "waise cricket ka scene kya hai aajkal — tu kis team pe hai?",
        "Music" to "acha music — aajkal loop pe kaunsa gaana chal raha hai tera?",
        "Food" to "khaane pe yaad aaya — tera comfort food kya hai?",
        "Travel" to "travel wali baat — next trip ka koi plan hai dimag me?",
        "Movies" to "movies/series pe — aajkal kya dekh rahi hai, kuch worth it mila?",
        "Shopping" to "shopping ka scene — kuch naya lene ka plan hai?",
        "Fitness" to "fitness ka update — workout routine chal raha hai ya chhutti mode?",
        "Work/Study" to "work/study ka stress kaisa chal raha hai aajkal?",
        "Family" to "ghar pe sab kaisa hai — koi naya drama?",
        "Memes/Gossip" to "waise feed pe kya chal raha hai — koi mazedaar reel mili?"
    )

    private fun topicCallback(systemPrompt: String, incoming: String, recent: List<ChatMessage>): String? {
        val line = systemPrompt.lineSequence().firstOrNull { it.startsWith("Her topics:") } ?: return null
        val topics = line.removePrefix("Her topics:").substringBefore(".")
            .split(",").map { it.trim() }.filter { topicCallbacks.containsKey(it) }
        if (topics.isEmpty()) return null
        val used = recent.filter { it.outgoing }.map { it.text.lowercase() }.joinToString(" ")
        val fresh = topics.filter { !used.contains(it.lowercase()) }
        val pool = if (fresh.isNotEmpty()) fresh else topics
        val seed = kotlin.math.abs(incoming.hashCode()) % 3
        if (seed != 0) return null
        val topic = pool[kotlin.math.abs(incoming.hashCode() / 7) % pool.size]
        return topicCallbacks[topic]
    }

    override fun generate(systemPrompt: String, incoming: String, recent: List<ChatMessage>): String? {
        val t = incoming.lowercase()
        fun pickFrom(bank: List<String>): String {
            val seed = kotlin.math.abs((incoming.hashCode() + recent.size * 31)) % bank.size
            return bank[seed]
        }
        val reply = when {
            Regex("(?i)^(hi|hey|hello|yo|oye|oi|sat sri akal|ssa)\\b").containsMatchIn(t) ->
                pickFrom(listOf("oye hoye, aa gaya tu", "hor kida yaar?", "haan bol, sunn raha haan"))
            Regex("(?i)(kida|kaise|haal|how are|wyd|scene kya)").containsMatchIn(t) ->
                pickFrom(listOf("bas yaar, koi nawa scene ni. tu das", "ekdum first class. tussi daso", "zindagi mast, bas jeb thodi khaali hai"))
            Regex("(?i)\\b(plan|tonight|tomorrow|saturday|friday|milte|chalte|aa ja|aaja|ghumne)\\b").containsMatchIn(t) ->
                pickFrom(listOf("main taan ready haan, tu time das", "plan pakka? fer taan tayyar ho ja", "haan yaar, par pehla bata khaana hai ya sirf scene hai"))
            Regex("(?i)\\b(hungry|khana|khaana|roti|chai|coffee|cake|pizza|biryani|bhukh|food)\\b").containsMatchIn(t) ->
                pickFrom(listOf("khaana? main taan hamesha ready haan", "chai te pakode? bas ehhi chahiye", "agar paranthe ni hunde taan cancel"))
            Regex("(?i)\\b(tired|sad|bore|bored|tension|pareshan|stressed|crisis|neend|dukhi)\\b").containsMatchIn(t) ->
                pickFrom(listOf("oye kya hoya? bol", "main sunn raha haan, poora dhyaan naal", "tension na le yaar, sab thik ho jayega"))
            Regex("(?i)\\b(work|office|meeting|boss|deck|deadline|exam|study|client)\\b").containsMatchIn(t) ->
                pickFrom(listOf("oye office di baat na chhed, dimaag dukhta hai", "boss ne fer naya 'urgent' bhej diya", "deadline hai, chai hai, bas jindagi set hai"))
            Regex("(?i)\\b(thanks|thank you|shukriya)\\b").containsMatchIn(t) ->
                pickFrom(listOf("bas yaar, eh taan apna hi kaam hai", "theek hai theek hai, bas yaad rakhna"))
            Regex("(?i)\\b(money|pay|owe|paise|paisa|bill|split|treat)\\b").containsMatchIn(t) ->
                pickFrom(listOf("kitne paise? 'rehnde yaar' na keh, main yaad rakhna", "is vaar split pakka, fer hisaab saaf"))
            t.contains("?") -> pickFrom(listOf("pata ni yaar, par main tere naal haan", "soch ke dasna, dimaag thoda load hai", "tu bata, main kya kar sakna"))
            else -> pickFrom(listOf("hmm, aage bol, sunn raha haan", "acha? fer?", "oye ye taan interesting scene hai", "bas kar, tu taan full drama kar raha hai"))
        }
        val cb = topicCallback(systemPrompt, incoming, recent)
        val full = if (cb != null && !reply.contains(cb)) "$reply\n$cb" else reply
        return ScriptGuard.clean(full)
    }
}

/** Generic OpenAI-compatible engine: OpenRouter, Groq and Gemini (OpenAI-compat endpoint) all fit. */
class OpenAiCompatEngine(
    private val baseUrl: String,
    private val apiKey: String,
    private val model: String
) : ReplyEngine {

    @Volatile var lastError: String? = null
        private set

    companion object {
        fun endpointFor(rawBaseUrl: String): String {
            var u = rawBaseUrl.trim().trimEnd('/')
            if (u.endsWith("/chat/completions")) u = u.removeSuffix("/chat/completions")
            return "$u/chat/completions"
        }
    }

    override fun generate(systemPrompt: String, incoming: String, recent: List<ChatMessage>): String? {
        lastError = null
        if (baseUrl.isBlank() || model.isBlank()) {
            lastError = "base URL or model is blank"
            return null
        }
        if (apiKey.isBlank()) {
            lastError = "API key is blank — paste it in Reply Engine"
            return null
        }
        return try {
            val url = URL(endpointFor(baseUrl))
            val conn = (url.openConnection() as HttpURLConnection).apply {
                requestMethod = "POST"
                connectTimeout = 15_000
                readTimeout = 20_000
                doOutput = true
                setRequestProperty("Content-Type", "application/json")
                setRequestProperty("Accept", "application/json")
                setRequestProperty("X-Title", "Mimic Jarvis")
                setRequestProperty("HTTP-Referer", "https://github.com/Manimanjar/mimic-jarvis")
                if (apiKey.isNotBlank()) setRequestProperty("Authorization", "Bearer $apiKey")
            }
            val history = recent.takeLast(10).joinToString("\n") { m ->
                (if (m.outgoing) "Owner" else "Friend") + ": " + m.text
            }
            val body = buildJsonBody(systemPrompt, incoming, history)
            conn.outputStream.use { it.write(body.toByteArray(Charsets.UTF_8)) }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                val safeBody = if (apiKey.isNotBlank()) text.replace(apiKey, "[redacted]") else text
                lastError = "HTTP $code: " + safeBody.take(180).replace("\n", " ")
                return null
            }
            val root = JSONObject(text)
            val content = root.getJSONArray("choices").getJSONObject(0)
                .getJSONObject("message").optString("content", "")
            val cleaned = ScriptGuard.clean(content)
            if (cleaned == null) lastError = "empty or non-roman script response"
            cleaned
        } catch (e: Exception) {
            lastError = (e.javaClass.simpleName + ": " + (e.message ?: "")).take(180)
            null
        }
    }

    private fun esc(s: String): String =
        s.replace("\\", "\\\\").replace("\"", "\\\"")
            .replace("\n", "\\n").replace("\r", "\\r").replace("\t", "\\t")

    private fun buildJsonBody(systemPrompt: String, incoming: String, history: String): String {
        val user = (if (history.isNotBlank()) history + "\n" else "") + "Friend: $incoming\nOwner:"
        return "{\"model\":\"${esc(model)}\",\"temperature\":0.85,\"max_tokens\":220," +
            "\"messages\":[{\"role\":\"system\",\"content\":\"${esc(systemPrompt)}\"}," +
            "{\"role\":\"user\",\"content\":\"${esc(user)}\"}]}"
    }
}


data class ProviderPreset(val key: String, val label: String, val baseUrl: String)

object ModelFetcher {
    val PROVIDERS = listOf(
        ProviderPreset("mock", "Offline mock (no key)", ""),
        ProviderPreset("openrouter", "OpenRouter — many free models", "https://openrouter.ai/api/v1"),
        ProviderPreset("groq", "Groq — free tier, very fast", "https://api.groq.com/openai/v1"),
        ProviderPreset("gemini", "Gemini — free tier", "https://generativelanguage.googleapis.com/v1beta/openai"),
        ProviderPreset("openai", "OpenAI", "https://api.openai.com/v1"),
        ProviderPreset("local", "Local on-phone model (coming soon)", ""),
        ProviderPreset("custom", "Custom endpoint (advanced)", "")
    )

    fun presetFor(key: String): ProviderPreset =
        PROVIDERS.firstOrNull { it.key == key } ?: PROVIDERS[1]

    fun modelsEndpointFor(rawBaseUrl: String): String {
        var u = rawBaseUrl.trim().trimEnd('/')
        if (u.endsWith("/chat/completions")) u = u.removeSuffix("/chat/completions")
        if (u.endsWith("/models")) u = u.removeSuffix("/models")
        return "$u/models"
    }

    fun parseModelIds(json: String): List<String> {
        val ids = Regex("\"id\"\\s*:\\s*\"([^\"]+)\"").findAll(json).map { it.groupValues[1] }.toList()
        val source = if (ids.isNotEmpty()) ids else
            Regex("\"name\"\\s*:\\s*\"models/([^\"]+)\"").findAll(json).map { it.groupValues[1] }.toList()
        return source.distinct()
    }

    /** Returns (models, error). Exactly one of the two is meaningful. */
    fun fetchModels(baseUrl: String, apiKey: String): Pair<List<String>, String?> {
        if (apiKey.isBlank()) return emptyList<String>() to "Paste your API key first — models are fetched live with it, never preset"
        if (baseUrl.isBlank()) return emptyList<String>() to "base URL is blank"
        return try {
            val conn = (URL(modelsEndpointFor(baseUrl)).openConnection() as HttpURLConnection).apply {
                requestMethod = "GET"
                connectTimeout = 15_000
                readTimeout = 20_000
                setRequestProperty("Accept", "application/json")
                setRequestProperty("X-Title", "Mimic Jarvis")
                setRequestProperty("HTTP-Referer", "https://github.com/Manimanjar/mimic-jarvis")
                if (apiKey.isNotBlank()) setRequestProperty("Authorization", "Bearer $apiKey")
            }
            val code = conn.responseCode
            val stream = if (code in 200..299) conn.inputStream else conn.errorStream
            val text = stream?.bufferedReader(Charsets.UTF_8)?.use { it.readText() } ?: ""
            if (code !in 200..299) {
                val safe = if (apiKey.isNotBlank()) text.replace(apiKey, "[redacted]") else text
                return emptyList<String>() to "HTTP $code: " + safe.take(180).replace("\n", " ")
            }
            val models = parseModelIds(text)
            if (models.isEmpty()) emptyList<String>() to "no models found in response"
            else models to null
        } catch (e: Exception) {
            emptyList<String>() to (e.javaClass.simpleName + ": " + (e.message ?: "")).take(180)
        }
    }
}

object EngineFactory {
    fun fromSettings(s: EngineSettings): ReplyEngine = when (s.engine) {
        "openai" -> OpenAiCompatEngine(s.baseUrl, s.apiKey, s.model)
        else -> MockReplyEngine()
    }
}
