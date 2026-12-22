package br.com.rotalucro.copiloto

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Rect
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.provider.Settings
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationCompat
import java.util.Locale
import kotlin.math.abs

class FloatingOverlayService : Service() {

    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private var badgeView: View? = null
    private var badgeParams: WindowManager.LayoutParams? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val autoHideRunnable = Runnable { hideOfferBar() }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        ensureChannel()
        startForeground(NOTIFICATION_ID, buildNotification())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_STOP_SERVICE -> {
                hideOfferBar()
                hideBadge()
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                    stopForeground(STOP_FOREGROUND_REMOVE)
                } else {
                    @Suppress("DEPRECATION")
                    stopForeground(true)
                }
                stopSelf()
                return START_NOT_STICKY
            }
            ACTION_START_STANDBY -> {
                val prefs = PrefsStore.load(this)
                if (!prefs.copilotEnabled) {
                    hideOfferBar()
                    hideBadge()
                    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                        stopForeground(STOP_FOREGROUND_REMOVE)
                    } else {
                        @Suppress("DEPRECATION")
                        stopForeground(true)
                    }
                    stopSelf()
                    return START_NOT_STICKY
                }
                if (Settings.canDrawOverlays(this)) {
                    ensureBadge(prefs)
                }
            }
            ACTION_HIDE_OVERLAY -> hideOfferBar()
            ACTION_SHOW_OFFER -> {
                val prefs = PrefsStore.load(this)
                if (!prefs.copilotEnabled) {
                    hideOfferBar()
                    return START_NOT_STICKY
                }
                val offer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getSerializableExtra(EXTRA_OFFER, EvaluatedOffer::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getSerializableExtra(EXTRA_OFFER) as? EvaluatedOffer
                }
                val silentUpdate = intent.getBooleanExtra(EXTRA_SILENT_UPDATE, false)
                if (offer != null && Settings.canDrawOverlays(this)) {
                    ensureBadge(prefs)
                    showOrUpdateOffer(offer, prefs, silentUpdate = silentUpdate)
                }
            }
        }
        return START_STICKY
    }

    private fun overlayWindowType(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

    private fun ensureBadge(prefs: CopilotPrefs) {
        if (badgeView != null) return
        try {
            val view = LayoutInflater.from(this).inflate(R.layout.overlay_active_badge, null)
            val d = resources.displayMetrics.density

            view.findViewById<TextView>(R.id.tv_badge_letter).background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#E60F151C"))
                setStroke((2f * d).toInt(), Color.parseColor("#10B981"))
            }
            view.findViewById<View>(R.id.dot_badge_active).background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#A3E635"))
                setStroke((1.5f * d).toInt(), Color.parseColor("#0B0F14"))
            }

            val sizePx = (46 * d).toInt()
            val params = WindowManager.LayoutParams(
                sizePx,
                sizePx,
                overlayWindowType(),
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
                PixelFormat.TRANSLUCENT
            ).apply {
                gravity = Gravity.TOP or Gravity.END
                x = prefs.badgeX
                y = prefs.badgeY
            }

            var initialX = 0
            var initialY = 0
            var touchStartX = 0f
            var touchStartY = 0f
            var moved = false

            view.setOnTouchListener { _, event ->
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initialX = params.x
                        initialY = params.y
                        touchStartX = event.rawX
                        touchStartY = event.rawY
                        moved = false
                        true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - touchStartX
                        val dy = event.rawY - touchStartY
                        if (abs(dx) > 10f || abs(dy) > 10f) moved = true
                        params.x = (initialX - dx).toInt().coerceAtLeast(4)
                        params.y = (initialY + dy).toInt().coerceAtLeast(60)
                        try {
                            windowManager?.updateViewLayout(view, params)
                        } catch (_: Exception) {
                        }
                        true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (moved) {
                            PrefsStore.saveBadgePosition(this, params.x, params.y)
                        } else {
                            val openIntent = Intent(this, MainActivity::class.java).apply {
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                            }
                            startActivity(openIntent)
                        }
                        true
                    }
                    else -> false
                }
            }

            badgeParams = params
            badgeView = view
            windowManager?.addView(view, params)
        } catch (_: Exception) {
            badgeView = null
            badgeParams = null
        }
    }

    private fun hideBadge() {
        badgeView?.let { v ->
            try {
                windowManager?.removeView(v)
            } catch (_: Exception) {
            }
        }
        badgeView = null
        badgeParams = null
    }

    private fun showOrUpdateOffer(offer: EvaluatedOffer, prefs: CopilotPrefs, silentUpdate: Boolean = false) {
        val view = overlayView ?: inflateOverlay(prefs)
        bindOffer(view, offer)

        mainHandler.removeCallbacks(autoHideRunnable)
        mainHandler.postDelayed(autoHideRunnable, 18_000L)

        if (prefs.chimeEnabled && !silentUpdate) {
            playChime(offer.overallRating)
        }
    }

    private fun inflateOverlay(prefs: CopilotPrefs): View {
        val view = LayoutInflater.from(this).inflate(R.layout.overlay_gigu_bar, null)
        val widthPx = (resources.displayMetrics.widthPixels * 0.94f).toInt()
        val params = WindowManager.LayoutParams(
            widthPx,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayWindowType(),
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            x = prefs.overlayX
            y = prefs.overlayY
        }

        var initialY = 0
        var initialTouchY = 0f
        view.setOnTouchListener { _, event ->
            when (event.action) {
                MotionEvent.ACTION_DOWN -> {
                    initialY = params.y
                    initialTouchY = event.rawY
                    true
                }
                MotionEvent.ACTION_MOVE -> {
                    params.y = (initialY + (event.rawY - initialTouchY)).toInt().coerceAtLeast(50)
                    try {
                        windowManager?.updateViewLayout(view, params)
                        updateOverlayRect(view)
                    } catch (_: Exception) {
                    }
                    true
                }
                MotionEvent.ACTION_UP -> {
                    PrefsStore.savePosition(this, params.x, params.y)
                    updateOverlayRect(view)
                    true
                }
                else -> false
            }
        }

        view.findViewById<View>(R.id.btn_close_overlay).setOnClickListener {
            hideOfferBar()
        }

        layoutParams = params
        overlayView = view
        windowManager?.addView(view, params)
        view.post { updateOverlayRect(view) }
        return view
    }

    private fun updateOverlayRect(view: View) {
        try {
            val loc = IntArray(2)
            view.getLocationOnScreen(loc)
            if (view.width > 0 && view.height > 0) {
                overlayRectOnScreen = Rect(loc[0], loc[1], loc[0] + view.width, loc[1] + view.height)
            }
        } catch (_: Exception) {
        }
    }

    private fun bindOffer(view: View, offer: EvaluatedOffer) {
        val locale = Locale("pt", "BR")
        val d = resources.displayMetrics.density

        view.findViewById<TextView>(R.id.tv_km).text = String.format(locale, "%.2f", offer.pricePerKm)
        view.findViewById<TextView>(R.id.tv_hour).text = String.format(locale, "%.2f", offer.pricePerHour)
        view.findViewById<TextView>(R.id.tv_rating).text =
            if (offer.passengerRating > 0.0) String.format(locale, "%.2f", offer.passengerRating) else "—"
        view.findViewById<TextView>(R.id.tv_min).text = String.format(locale, "%.2f", offer.pricePerMin)

        view.findViewById<View>(R.id.bar_km).background = roundedBar(colorFor(offer.kmColor), d)
        view.findViewById<View>(R.id.bar_hour).background = roundedBar(colorFor(offer.hourColor), d)
        view.findViewById<View>(R.id.bar_rating).background = roundedBar(colorFor(offer.ratingColor), d)
        view.findViewById<View>(R.id.bar_min).background = roundedBar(colorFor(offer.minColor), d)

        val tvPlat = view.findViewById<TextView>(R.id.tv_platform)
        tvPlat.text = offer.platform
        val platColor = when (offer.platform) {
            "99" -> Color.parseColor("#FBBF24")
            "inDrive" -> Color.parseColor("#A3E635")
            else -> Color.parseColor("#FFFFFF")
        }
        tvPlat.background = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 5f * d
            setColor(platColor)
        }

        view.findViewById<TextView>(R.id.tv_summary).text =
            String.format(locale, "R$ %.2f · %.1fkm · %dm", offer.fare, offer.totalKm, offer.totalMinutes)
        val tvNet = view.findViewById<TextView>(R.id.tv_net_profit)
        tvNet.text = String.format(locale, "Líq. %.2f", offer.netProfit)
        tvNet.setTextColor(
            Color.parseColor(if (offer.netProfit >= 0) "#A3E635" else "#FCA5A5")
        )

        val bg = GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 16f * d
            setColor(Color.parseColor("#F00F151C"))
            setStroke((2f * d).toInt(), colorFor(offer.overallRating))
        }
        view.findViewById<View>(R.id.overlay_root).background = bg
        view.post { updateOverlayRect(view) }
    }

    private fun roundedBar(color: Int, d: Float): GradientDrawable = GradientDrawable().apply {
        shape = GradientDrawable.RECTANGLE
        cornerRadius = 3f * d
        setColor(color)
    }

    private fun colorFor(c: RatingColor): Int = when (c) {
        RatingColor.GREEN -> Color.parseColor("#10B981")
        RatingColor.YELLOW -> Color.parseColor("#FBBF24")
        RatingColor.RED -> Color.parseColor("#EF4444")
        RatingColor.NEUTRAL -> Color.parseColor("#64748B")
    }

    private fun playChime(rating: RatingColor) {
        try {
            val tone = when (rating) {
                RatingColor.GREEN -> ToneGenerator.TONE_PROP_ACK
                RatingColor.YELLOW -> ToneGenerator.TONE_PROP_BEEP2
                else -> ToneGenerator.TONE_PROP_NACK
            }
            val tg = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 60)
            tg.startTone(tone, 150)
            mainHandler.postDelayed({ tg.release() }, 260L)
        } catch (_: Exception) {
        }
    }

    private fun hideOfferBar() {
        mainHandler.removeCallbacks(autoHideRunnable)
        overlayView?.let { v ->
            try {
                windowManager?.removeView(v)
            } catch (_: Exception) {
            }
        }
        overlayView = null
        layoutParams = null
        overlayRectOnScreen = null
    }

    private fun ensureChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val mgr = getSystemService(NOTIFICATION_SERVICE) as NotificationManager
            val ch = NotificationChannel(
                CHANNEL_ID,
                "Copiloto em tempo real",
                NotificationManager.IMPORTANCE_LOW
            )
            mgr.createNotificationChannel(ch)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        }
        val piFlags = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M) {
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        } else {
            PendingIntent.FLAG_UPDATE_CURRENT
        }
        val pending = PendingIntent.getActivity(this, 0, openIntent, piFlags)

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_nav_copilot)
            .setContentTitle("RotaLucro LIGADO")
            .setContentText("Monitorando Uber, 99 e inDrive. Toque para abrir ou desligar.")
            .setContentIntent(pending)
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        hideOfferBar()
        hideBadge()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_START_STANDBY = "br.com.rotalucro.copiloto.START_STANDBY"
        const val ACTION_SHOW_OFFER = "br.com.rotalucro.copiloto.SHOW_OFFER"
        const val ACTION_HIDE_OVERLAY = "br.com.rotalucro.copiloto.HIDE_OVERLAY"
        const val ACTION_STOP_SERVICE = "br.com.rotalucro.copiloto.STOP_SERVICE"
        const val EXTRA_OFFER = "extra_offer"
        const val EXTRA_SILENT_UPDATE = "extra_silent_update"
        private const val CHANNEL_ID = "rotalucro_overlay_channel"
        private const val NOTIFICATION_ID = 4201

        @Volatile
        var overlayRectOnScreen: Rect? = null
    }
}
