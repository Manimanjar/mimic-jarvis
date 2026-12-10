package com.mimic.jarvis

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.ServiceInfo
import android.animation.AnimatorSet
import android.animation.ObjectAnimator
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.provider.Settings
import android.widget.Button
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

class BubbleService : Service() {
    private var windowManager: WindowManager? = null
    private var bubbleView: View? = null
    private var badgeView: TextView? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var panelView: View? = null
    private var pulseAnimator: AnimatorSet? = null
    private var updateReceiver: android.content.BroadcastReceiver? = null

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        isRunning = true
        startAsForeground()
        attachBubble()
        registerUpdates()
        refreshBadge()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        refreshBadge()
        return START_STICKY
    }

    override fun onDestroy() {
        try {
            updateReceiver?.let { unregisterReceiver(it) }
        } catch (_: Exception) {
        }
        try {
            pulseAnimator?.cancel()
        } catch (_: Exception) {
        }
        try {
            panelView?.let { windowManager?.removeView(it) }
        } catch (_: Exception) {
        }
        try {
            bubbleView?.let { windowManager?.removeView(it) }
        } catch (_: Exception) {
        }
        isRunning = false
        super.onDestroy()
    }

    private fun startAsForeground() {
        val channelId = "mimic_service"
        val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        manager.createNotificationChannel(
            NotificationChannel(channelId, "Mimic Jarvis service", NotificationManager.IMPORTANCE_LOW)
        )
        val openIntent = Intent(this, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = PendingIntent.getActivity(
            this, 0, openIntent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val notif: Notification = NotificationCompat.Builder(this, channelId)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Mimic Jarvis is running")
            .setContentText("Floating bubble active · tap to open")
            .setContentIntent(contentIntent)
            .setOngoing(true)
            .build()
        if (Build.VERSION.SDK_INT >= 29) {
            startForeground(NOTIF_ID, notif, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE)
        } else {
            startForeground(NOTIF_ID, notif)
        }
    }

    private fun attachBubble() {
        if (bubbleView != null) return
        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager
        val view = LayoutInflater.from(this).inflate(R.layout.bubble, null)
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 24
            y = 320
        }
        bubbleParams = params
        val bubbleGraphic = view.findViewById<TextView>(R.id.bubble_view)
        pulseAnimator = AnimatorSet().apply {
            val sx = ObjectAnimator.ofFloat(bubbleGraphic, "scaleX", 1f, 1.07f).apply {
                duration = 950; repeatCount = ObjectAnimator.INFINITE; repeatMode = ObjectAnimator.REVERSE
            }
            val sy = ObjectAnimator.ofFloat(bubbleGraphic, "scaleY", 1f, 1.07f).apply {
                duration = 950; repeatCount = ObjectAnimator.INFINITE; repeatMode = ObjectAnimator.REVERSE
            }
            playTogether(sx, sy)
            start()
        }
        badgeView = view.findViewById(R.id.bubble_badge)
        var downX = 0f
        var downY = 0f
        var startX = 0
        var startY = 0
        var downTime = 0L
        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    downX = event.rawX; downY = event.rawY
                    startX = params.x; startY = params.y
                    downTime = System.currentTimeMillis()
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    val dx = (event.rawX - downX).toInt()
                    val dy = (event.rawY - downY).toInt()
                    if (kotlin.math.abs(dx) > 6 || kotlin.math.abs(dy) > 6) {
                        params.x = startX + dx
                        params.y = startY + dy
                        try {
                            windowManager?.updateViewLayout(view, params)
                        } catch (_: Exception) {
                        }
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    val moved = kotlin.math.abs(event.rawX - downX) > 10 || kotlin.math.abs(event.rawY - downY) > 10
                    val heldMs = System.currentTimeMillis() - downTime
                    if (!moved && heldMs >= 600) {
                        val intent = Intent(this, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                        }
                        startActivity(intent)
                    } else if (!moved && heldMs < 350) {
                        togglePanel()
                    }
                    true
                }
                else -> false
            }
        }
        try {
            windowManager?.addView(view, params)
            bubbleView = view
        } catch (_: Exception) {
            bubbleView = null
        }
    }

    private fun registerUpdates() {
        val receiver = object : android.content.BroadcastReceiver() {
            override fun onReceive(context: Context?, intent: Intent?) {
                refreshBadge()
                refreshPanel()
            }
        }
        updateReceiver = receiver
        try {
            ContextCompat.registerReceiver(
                this, receiver,
                IntentFilter(Pipeline.ACTION_UPDATE),
                ContextCompat.RECEIVER_NOT_EXPORTED
            )
        } catch (_: Exception) {
            try {
                registerReceiver(receiver, IntentFilter(Pipeline.ACTION_UPDATE))
            } catch (_: Exception) {
            }
        }
        // UI refresh is driven by ACTION_UPDATE broadcasts; MainActivity owns onUpdate while visible.
    }

    private fun refreshBadge() {
        val count = try {
            MemoryStore.loadApprovals(this).size
        } catch (_: Exception) {
            0
        }
        badgeView?.apply {
            text = count.toString()
            visibility = if (count > 0) View.VISIBLE else View.GONE
        }
    }


    private fun togglePanel() {
        if (panelView != null) closePanel() else openPanel()
    }

    private fun openPanel() {
        if (panelView != null) return
        val wm = windowManager ?: return
        val view = LayoutInflater.from(this).inflate(R.layout.bubble_panel, null)
        val density = resources.displayMetrics.density
        val widthPx = (288 * density).toInt()
        val bp = bubbleParams
        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = ((bp?.x ?: 24)).coerceIn(8, (resources.displayMetrics.widthPixels - widthPx - 8).coerceAtLeast(8))
            y = ((bp?.y ?: 320) + (76 * density).toInt()).coerceAtLeast(8)
        }
        view.findViewById<Button>(R.id.panelToggle).setOnClickListener {
            val next = !MemoryStore.engineEnabled(this)
            MemoryStore.setEngineEnabled(this, next)
            if (next) {
                MemoryStore.latestTarget(this)?.let { (_, contact) ->
                    MemoryStore.trustContact(this, contact)
                    MemoryStore.appendLog(this, "replies started for current target $contact")
                }
            } else {
                MemoryStore.appendLog(this, "replies paused from bubble panel")
            }
            Pipeline.notifyUi(this)
            refreshPanel()
        }
        view.findViewById<Button>(R.id.panelLearn).setOnClickListener {
            val target = MemoryStore.latestTarget(this)
            if (target == null) {
                android.widget.Toast.makeText(this, "No active chat captured yet", android.widget.Toast.LENGTH_SHORT).show()
            } else {
                val (pkg, contact) = target
                val incoming = MemoryStore.recentFor(this, contact, 50).filter { !it.outgoing }.map { it.text }
                val profile = TopicAnalyzer.analyze(incoming)
                val goal = MemoryStore.loadTwin(this).people[contact.lowercase()]?.goal ?: "chat"
                MemoryStore.savePersonProfile(this, contact, profile, goal)
                MemoryStore.appendLog(this, "learned profile for $contact from captured chats")
                val intent = Intent(this, MainActivity::class.java).apply {
                    flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                    putExtra("edit_contact", contact)
                    putExtra("open_page", "twin")
                }
                closePanel()
                startActivity(intent)
            }
        }
        view.findViewById<Button>(R.id.panelOpen).setOnClickListener {
            closePanel()
            val intent = Intent(this, MainActivity::class.java).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            startActivity(intent)
        }
        view.findViewById<TextView>(R.id.panelCloseX).setOnClickListener { closePanel() }
        try {
            wm.addView(view, params)
            panelView = view
            view.alpha = 0f
            view.translationY = 14f
            view.animate().alpha(1f).translationY(0f).setDuration(180).start()
            refreshPanel()
        } catch (_: Exception) {
            panelView = null
        }
    }

    private fun closePanel() {
        try {
            pulseAnimator?.cancel()
        } catch (_: Exception) {
        }
        try {
            panelView?.let { windowManager?.removeView(it) }
        } catch (_: Exception) {
        }
        panelView = null
    }

    private fun refreshPanel() {
        val panel = panelView ?: return
        val enabled = MemoryStore.engineEnabled(this)
        val approvals = try { MemoryStore.loadApprovals(this).size } catch (_: Exception) { 0 }
        val listenerOn = try {
            Settings.Secure.getString(contentResolver, "enabled_notification_listeners")?.contains(packageName) == true
        } catch (_: Exception) {
            false
        }
        val readerOn = try {
            val enabledServices = Settings.Secure.getString(contentResolver, "enabled_accessibility_services") ?: ""
            enabledServices.contains("$packageName/${ChatReaderService::class.java.name}")
        } catch (_: Exception) {
            false
        }
        panel.findViewById<TextView>(R.id.panelStatus).text =
            "Replies: ${if (enabled) "ON" else "PAUSED"} · approvals: $approvals\nChat access: ${if (listenerOn) "on" else "off"} · Screen reader: ${if (readerOn) "on" else "off"}"
        val target = MemoryStore.latestTarget(this)
        panel.findViewById<TextView>(R.id.panelTarget).text = if (target != null) {
            "Target: ${AppInfo.label(target.first)} · ${target.second}"
        } else {
            "No active chat yet — message yourself on WhatsApp/Instagram/Snapchat and Mimic will detect it here."
        }
        panel.findViewById<Button>(R.id.panelToggle).text =
            if (enabled) "Pause replies" else "Start replies"
    }

    companion object {
        private const val NOTIF_ID = 4201
        @Volatile var isRunning: Boolean = false

        fun start(ctx: Context) {
            try {
                ContextCompat.startForegroundService(ctx, Intent(ctx, BubbleService::class.java))
            } catch (_: Exception) {
                try {
                    ctx.startService(Intent(ctx, BubbleService::class.java))
                } catch (_: Exception) {
                }
            }
        }

        fun stop(ctx: Context) {
            try {
                ctx.stopService(Intent(ctx, BubbleService::class.java))
            } catch (_: Exception) {
            }
        }
    }
}

class BootReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent?) {
        if (intent?.action == Intent.ACTION_BOOT_COMPLETED) {
            try {
                BubbleService.start(context)
            } catch (_: Exception) {
            }
        }
    }
}
