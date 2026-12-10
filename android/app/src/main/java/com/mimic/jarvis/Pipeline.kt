package com.mimic.jarvis

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Bundle
import androidx.core.app.NotificationCompat
import androidx.core.app.RemoteInput
import java.util.UUID

data class PendingReply(
    val pkg: String,
    val contact: String,
    val remoteKey: String?,
    val replyIntent: PendingIntent?,
    val contentIntent: PendingIntent?
)

object Pipeline {
    const val ACTION_UPDATE = "com.mimic.jarvis.UPDATE_UI"
    const val ACTION_APPROVE = "com.mimic.jarvis.APPROVE"
    const val ACTION_EDIT = "com.mimic.jarvis.EDIT"
    const val ACTION_DISMISS = "com.mimic.jarvis.DISMISS"
    const val EXTRA_APPROVAL_ID = "approval_id"

    @Volatile var onUpdate: (() -> Unit)? = null

    private val replyStore = mutableMapOf<String, PendingReply>()
    private val sendTokens = mutableMapOf<String, String>()

    fun contactMode(memory: TwinMemory, contact: String): String {
        memory.contactModes[contact.lowercase()]?.let { return it }
        return if (memory.contactNotes.containsKey(contact.lowercase())) "auto" else "draft"
    }

    private fun key(pkg: String, contact: String) = pkg + "|" + contact.lowercase()

    fun storePending(p: PendingReply) {
        replyStore[key(p.pkg, p.contact)] = p
    }

    fun pendingFor(pkg: String, contact: String): PendingReply? = replyStore[key(pkg, contact)]

    private fun log(ctx: Context, line: String) {
        val stamp = java.text.SimpleDateFormat("HH:mm", java.util.Locale.US).format(java.util.Date())
        MemoryStore.appendLog(ctx, "$stamp · $line")
        notifyUi(ctx)
    }

    fun notifyUi(ctx: Context) {
        try {
            ctx.sendBroadcast(Intent(ACTION_UPDATE).setPackage(ctx.packageName))
        } catch (_: Exception) {
        }
        try {
            onUpdate?.invoke()
        } catch (_: Exception) {
        }
    }

    /** Screen-reader capture: store newly visible messages, learn profile. Never sends. */
    fun captureVisibleChat(ctx: Context, pkg: String, contact: String, messages: List<Pair<String, Boolean>>) {
        if (pkg !in AppInfo.SUPPORTED || contact.isBlank() || messages.isEmpty()) return
        val existing = MemoryStore.recentFor(ctx, contact, 150).map { it.text to it.outgoing }.toSet()
        var added = 0
        messages.forEach { (text, outgoing) ->
            val t = text.trim()
            if (t.isNotBlank() && (t to outgoing) !in existing) {
                MemoryStore.appendChat(ctx, ChatMessage(pkg, contact, t, outgoing = outgoing))
                added++
            }
        }
        if (added == 0) return
        val recent = MemoryStore.recentFor(ctx, contact, 80)
        val incomingTexts = recent.filter { !it.outgoing }.map { it.text }
        if (incomingTexts.size >= 3) {
            val profile = TopicAnalyzer.analyze(incomingTexts)
            val goal = MemoryStore.loadTwin(ctx).people[contact.lowercase()]?.goal ?: "chat"
            MemoryStore.savePersonProfile(ctx, contact, profile, goal)
        }
        log(ctx, "screen chat captured · ${AppInfo.label(pkg)} · $contact · +$added new")
        notifyUi(ctx)
    }

    fun handleIncoming(
        ctx: Context,
        pkg: String,
        contact: String,
        incoming: String,
        remoteKey: String? = null,
        replyIntent: PendingIntent? = null,
        contentIntent: PendingIntent? = null
    ) {
        if (pkg !in AppInfo.SUPPORTED) return
        val text = incoming.trim()
        if (text.isBlank() || contact.isBlank()) return
        if (replyIntent != null && remoteKey != null) {
            storePending(PendingReply(pkg, contact, remoteKey, replyIntent, contentIntent))
        } else if (contentIntent != null) {
            storePending(PendingReply(pkg, contact, null, null, contentIntent))
        }
        // OTP/banking first — never store those texts.
        if (SafetyGate.evaluate(pkg, text, "").action == GateAction.BLOCK) {
            log(ctx, "blocked a ${AppInfo.label(pkg)} code/banking notification")
            return
        }
        MemoryStore.appendChat(ctx, ChatMessage(pkg, contact, text, outgoing = false))
        Thread {
            try {
                if (!MemoryStore.engineEnabled(ctx)) {
                    log(ctx, "paused — captured ${AppInfo.label(pkg)} message from $contact, no reply")
                    notifyUi(ctx)
                    return@Thread
                }
                val memory = MemoryStore.loadTwin(ctx)
                val mode = contactMode(memory, contact)
                if (mode == "off") {
                    log(ctx, "ignored $contact (mode off)")
                    notifyUi(ctx)
                    return@Thread
                }
                val recent = MemoryStore.recentFor(ctx, contact, 16)
                val prompt = BehaviorCore.buildPrompt(memory, contact, pkg, recent)
                val settings = MemoryStore.loadEngine(ctx)
                val primary = EngineFactory.fromSettings(settings)
                var draft = primary.generate(prompt, text, recent)
                if (draft.isNullOrBlank()) {
                    if (primary is OpenAiCompatEngine) {
                        log(ctx, "engine ${settings.engine}/${settings.model} failed (${primary.lastError ?: "unknown"}) — mock fallback")
                    }
                    draft = MockReplyEngine().generate(prompt, text, recent)
                }
                if (draft.isNullOrBlank()) draft = "haan yaar, sunn raha haan"
                if (mode == "shadow") {
                    log(ctx, "shadow draft for $contact (not sent): ${draft ?: ""}")
                    notifyUi(ctx)
                    return@Thread
                }
                val goal = memory.people[contact.lowercase()]?.goal ?: "chat"
                val pendingNow = pendingFor(pkg, contact)
                var verdict = SafetyGate.evaluate(pkg, text, draft ?: "", goal, pendingNow?.remoteKey != null)
                if (mode == "draft" && verdict.action == GateAction.ALLOW) {
                    verdict = Verdict(GateAction.APPROVAL, "Draft mode")
                }
                when (verdict.action) {
                    GateAction.BLOCK -> log(ctx, "blocked unsafe ${AppInfo.label(pkg)} message from $contact")
                    GateAction.HANDOFF -> {
                        val a = storeApproval(ctx, pkg, contact, text, "", verdict.reason)
                        notifyApproval(ctx, a)
                        log(ctx, "stepped back from $contact · ${verdict.reason}")
                    }
                    GateAction.APPROVAL -> {
                        val a = storeApproval(ctx, pkg, contact, text, draft ?: "", verdict.reason)
                        notifyApproval(ctx, a)
                        log(ctx, "approval needed · $contact · ${verdict.reason}")
                    }
                    GateAction.ALLOW -> {
                        val token = UUID.randomUUID().toString()
                        synchronized(sendTokens) { sendTokens[key(pkg, contact)] = token }
                        Thread.sleep(3000)
                        val cancelled = synchronized(sendTokens) { sendTokens[key(pkg, contact)] != token }
                        if (cancelled) {
                            log(ctx, "auto reply cancelled for $contact (you took over)")
                        } else if (sendNow(ctx, pkg, contact, draft ?: "")) {
                            MemoryStore.appendChat(ctx, ChatMessage(pkg, contact, draft ?: "", outgoing = true))
                        }
                    }
                }
            } catch (e: Exception) {
                log(ctx, "pipeline error: ${e.message}")
            }
            notifyUi(ctx)
        }.start()
    }

    private fun storeApproval(
        ctx: Context, pkg: String, contact: String, incoming: String, draft: String, reason: String
    ): Approval {
        val a = Approval(UUID.randomUUID().toString(), pkg, contact, incoming, draft, reason)
        val list = MemoryStore.loadApprovals(ctx)
        list.removeAll { it.contact.equals(contact, true) && it.pkg == pkg }
        list += a
        MemoryStore.saveApprovals(ctx, list)
        return a
    }

    fun approveApproval(ctx: Context, id: String): Approval? {
        val list = MemoryStore.loadApprovals(ctx)
        val a = list.find { it.id == id } ?: return null
        list.remove(a)
        MemoryStore.saveApprovals(ctx, list)
        if (a.draft.isNotBlank()) {
            if (sendNow(ctx, a.pkg, a.contact, a.draft)) {
                MemoryStore.appendChat(ctx, ChatMessage(a.pkg, a.contact, a.draft, outgoing = true))
                MemoryStore.recordAcceptedDraft(ctx, a.draft)
            }
        }
        log(ctx, "approved draft for ${a.contact}")
        notifyUi(ctx)
        cancelApprovalNotification(ctx, a)
        return a
    }

    fun dismissApproval(ctx: Context, id: String) {
        val list = MemoryStore.loadApprovals(ctx)
        val a = list.find { it.id == id }
        if (a != null) {
            list.remove(a)
            MemoryStore.saveApprovals(ctx, list)
            cancelApprovalNotification(ctx, a)
            log(ctx, "dismissed draft for ${a.contact}")
        }
        notifyUi(ctx)
    }

    fun editIntent(ctx: Context, id: String): Intent? {
        val list = MemoryStore.loadApprovals(ctx)
        val a = list.find { it.id == id } ?: return null
        list.remove(a)
        MemoryStore.saveApprovals(ctx, list)
        cancelApprovalNotification(ctx, a)
        MemoryStore.setPendingEdit(ctx, a.contact, a.draft)
        notifyUi(ctx)
        log(ctx, "editing draft for ${a.contact}")
        return Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra("edit_contact", a.contact)
            putExtra("edit_pkg", a.pkg)
            putExtra("edit_draft", a.draft)
        }
    }

    fun sendManual(ctx: Context, contact: String, text: String) {
        val trimmed = text.trim()
        if (trimmed.isBlank() || contact.isBlank()) return
        val pending = replyStore.values.firstOrNull { it.contact.equals(contact, true) }
        val pkg = pending?.pkg ?: AppInfo.WHATSAPP
        synchronized(sendTokens) { sendTokens[key(pkg, contact)] = UUID.randomUUID().toString() }
        MemoryStore.learnFromUser(ctx, trimmed)
        val pendingEditPair = MemoryStore.pendingEdit(ctx)
        if (pendingEditPair != null && pendingEditPair.first.equals(contact, ignoreCase = true)) {
            MemoryStore.recordEditLesson(ctx, contact, pendingEditPair.second, trimmed)
            MemoryStore.clearPendingEdit(ctx)
        }
        if (pending != null) sendNow(ctx, pkg, contact, trimmed) else copyToClipboard(ctx, trimmed)
        MemoryStore.appendChat(ctx, ChatMessage(pkg, contact, trimmed, outgoing = true))
        log(ctx, "you sent a message to $contact")
        notifyUi(ctx)
    }

    /** Direct-reply when Android exposed it, otherwise clipboard + open the chat (assist mode). */
    fun sendNow(ctx: Context, pkg: String, contact: String, text: String): Boolean {
        val pending = pendingFor(pkg, contact)
        val remoteKey = pending?.remoteKey
        val replyIntent = pending?.replyIntent
        if (remoteKey != null && replyIntent != null) {
            return try {
                val intent = Intent()
                val bundle = Bundle()
                bundle.putCharSequence(remoteKey, text)
                val remoteInput = RemoteInput.Builder(remoteKey).build()
                RemoteInput.addResultsToIntent(arrayOf(remoteInput), intent, bundle)
                replyIntent.send(ctx, 0, intent)
                log(ctx, "replied on ${AppInfo.label(pkg)} to $contact")
                true
            } catch (e: Exception) {
                log(ctx, "direct reply failed for $contact (${AppInfo.label(pkg)}), copied draft instead")
                copyToClipboard(ctx, text)
                openPendingChat(ctx, pending)
                true
            }
        }
        copyToClipboard(ctx, text)
        openPendingChat(ctx, pending)
        log(ctx, "assist draft copied for $contact · ${AppInfo.label(pkg)}")
        return true
    }

    private fun openPendingChat(ctx: Context, pending: PendingReply?) {
        try {
            pending?.contentIntent?.send(ctx, 0, null)
        } catch (_: Exception) {
        }
    }

    private fun copyToClipboard(ctx: Context, text: String) {
        try {
            val clipboard = ctx.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
            clipboard.setPrimaryClip(ClipData.newPlainText("Mimic draft", text))
        } catch (_: Exception) {
        }
    }

    // ---------- approval notifications ----------
    private fun approvalNotifs(ctx: Context): NotificationManager =
        ctx.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager

    private fun ensureApprovalChannel(ctx: Context) {
        val ch = NotificationChannel("approvals", "Jarvis approvals", NotificationManager.IMPORTANCE_HIGH)
        ch.description = "Drafts waiting for the owner's approval"
        approvalNotifs(ctx).createNotificationChannel(ch)
    }

    private fun notifIdFor(a: Approval): Int = 10000 + (a.id.hashCode().mod(80000))

    private fun cancelApprovalNotification(ctx: Context, a: Approval) {
        try {
            approvalNotifs(ctx).cancel(notifIdFor(a))
        } catch (_: Exception) {
        }
    }

    fun notifyApproval(ctx: Context, a: Approval) {
        ensureApprovalChannel(ctx)
        val code = a.id.hashCode()
        val openIntent = Intent(ctx, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            putExtra(EXTRA_APPROVAL_ID, a.id)
        }
        val openPi = PendingIntent.getActivity(
            ctx, code, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        fun actionPi(action: String, offset: Int): PendingIntent {
            val intent = Intent(ctx, ApprovalReceiver::class.java).apply {
                this.action = action
                putExtra(EXTRA_APPROVAL_ID, a.id)
            }
            return PendingIntent.getBroadcast(
                ctx, code + offset, intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }
        val body = if (a.draft.isBlank()) "This one needs you personally." else a.draft
        val notif = NotificationCompat.Builder(ctx, "approvals")
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Jarvis needs approval · ${a.contact}")
            .setContentText("${a.reason} — $body")
            .setStyle(NotificationCompat.BigTextStyle().bigText("${a.reason}\nHer: ${a.incoming}\nDraft: $body"))
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .setContentIntent(openPi)
            .setAutoCancel(false)
            .addAction(android.R.drawable.ic_menu_send, "Send", actionPi(ACTION_APPROVE, 1))
            .addAction(android.R.drawable.ic_menu_edit, "Edit", actionPi(ACTION_EDIT, 2))
            .addAction(android.R.drawable.ic_menu_close_clear_cancel, "Dismiss", actionPi(ACTION_DISMISS, 3))
            .build()
        try {
            approvalNotifs(ctx).notify(notifIdFor(a), notif)
        } catch (_: Exception) {
        }
    }
}

class ApprovalReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        val id = intent?.getStringExtra(Pipeline.EXTRA_APPROVAL_ID) ?: return
        when (intent.action) {
            Pipeline.ACTION_APPROVE -> Pipeline.approveApproval(context, id)
            Pipeline.ACTION_DISMISS -> Pipeline.dismissApproval(context, id)
            Pipeline.ACTION_EDIT -> Pipeline.editIntent(context, id)?.let { context.startActivity(it) }
        }
    }
}
