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
import android.graphics.PixelFormat
import android.os.Build
import android.os.IBinder
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

class BubbleService : Service() {
    private var windowManager: WindowManager? = null
    private var bubbleView: View? = null
    private var badgeView: TextView? = null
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
                    val quick = System.currentTimeMillis() - downTime < 350
                    if (!moved && quick) {
                        val intent = Intent(this, MainActivity::class.java).apply {
                            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
                        }
                        startActivity(intent)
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
