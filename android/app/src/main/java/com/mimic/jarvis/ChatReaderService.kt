package com.mimic.jarvis

import android.accessibilityservice.AccessibilityService
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

/**
 * Read-only screen reader: detects the currently open supported chat
 * (contact + visible messages) so Mimic can build context.
 * It never types, taps or sends anything.
 */
class ChatReaderService : AccessibilityService() {

    private val handler = Handler(Looper.getMainLooper())
    private var pending: Runnable? = null
    private var lastHash: String = ""

    private data class NodeText(val text: String, val left: Int, val top: Int, val right: Int, val bottom: Int) {
        val centerX: Int get() = (left + right) / 2
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        if (pkg !in AppInfo.SUPPORTED) return
        pending?.let { handler.removeCallbacks(it) }
        val task = Runnable { extractAndCapture() }
        pending = task
        handler.postDelayed(task, 500)
    }

    override fun onInterrupt() {}

    private fun extractAndCapture() {
        val root = rootInActiveWindow ?: return
        val pkg = root.packageName?.toString() ?: return
        if (pkg !in AppInfo.SUPPORTED) return
        val width = resources.displayMetrics.widthPixels
        val height = resources.displayMetrics.heightPixels
        val nodes = mutableListOf<NodeText>()
        collect(root, nodes)
        if (nodes.isEmpty()) return

        val ignore = setOf(
            "online", "last seen", "typing", "back", "search", "more options", "message",
            "type a message", "send", "voice call", "video call", "call", "menu", "stickers", "emoji"
        )
        fun isTimeOnly(t: String) = t.matches(Regex("""^\d{1,2}:\d{2}([APap][Mm])?$"""))
        fun ignored(t: String): Boolean {
            val low = t.lowercase()
            return low in ignore || low.startsWith("last seen") || low.startsWith("online") ||
                low.startsWith("typing") || isTimeOnly(t) || t.length > 400
        }

        val headerLimit = (height * 0.16).toInt()
        val contact = nodes
            .filter { it.top < headerLimit && it.text.length in 1..45 && !ignored(it.text) && it.text != AppInfo.label(pkg) }
            .minWithOrNull(compareBy<NodeText> { it.top }.thenBy { it.left })
            ?.text
            ?.substringBefore("\n")
            ?.trim()
            ?.takeIf { it.isNotBlank() }
            ?: return

        val bottomLimit = (height * 0.84).toInt()
        val seenKeys = mutableSetOf<String>()
        val messages = nodes
            .filter {
                it.top >= headerLimit && it.bottom < bottomLimit &&
                    it.text != contact && !ignored(it.text) && seenKeys.add(it.text + "|" + it.top + "|" + it.left)
            }
            .takeLast(25)
            .map { it.text to (it.centerX > width * 0.56) }
        if (messages.isEmpty()) return

        val hash = (pkg + "|" + contact + "|" + messages.joinToString("~") { it.first + if (it.second) ">" else "<" }).hashCode().toString()
        if (hash == lastHash) return
        lastHash = hash
        Pipeline.captureVisibleChat(this, pkg, contact, messages)
    }

    private fun collect(node: AccessibilityNodeInfo?, out: MutableList<NodeText>) {
        if (node == null) return
        try {
            if (node.isVisibleToUser) {
                val raw = (node.text ?: node.contentDescription)?.toString()?.trim()
                if (!raw.isNullOrBlank()) {
                    val bounds = Rect()
                    node.getBoundsInScreen(bounds)
                    out += NodeText(raw, bounds.left, bounds.top, bounds.right, bounds.bottom)
                }
            }
            for (i in 0 until node.childCount) {
                collect(node.getChild(i), out)
            }
        } catch (_: Exception) {
            // Tree can change mid-traversal; best effort only.
        }
    }
}
