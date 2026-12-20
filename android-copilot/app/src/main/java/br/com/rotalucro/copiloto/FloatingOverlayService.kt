package br.com.rotalucro.copiloto

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Intent
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.drawable.GradientDrawable
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.os.Handler
import android.os.IBinder
import android.os.Looper
import android.view.Gravity
import android.view.LayoutInflater
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.widget.TextView
import androidx.core.app.NotificationCompat
import java.util.Locale

class FloatingOverlayService : Service() {

    private var windowManager: WindowManager? = null
    private var overlayView: View? = null
    private var layoutParams: WindowManager.LayoutParams? = null
    private val mainHandler = Handler(Looper.getMainLooper())
    private val autoHideRunnable = Runnable { hideOverlay() }

    override fun onCreate() {
        super.onCreate()
        windowManager = getSystemService(WINDOW_SERVICE) as WindowManager
        ensureChannel()
        startForeground(NOTIFICATION_ID, buildNotification())
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        when (intent?.action) {
            ACTION_HIDE_OVERLAY -> hideOverlay()
            ACTION_SHOW_OFFER -> {
                val offer = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                    intent.getSerializableExtra(EXTRA_OFFER, EvaluatedOffer::class.java)
                } else {
                    @Suppress("DEPRECATION")
                    intent.getSerializableExtra(EXTRA_OFFER) as? EvaluatedOffer
                }
                if (offer != null) {
                    showOrUpdateOffer(offer)
                }
            }
        }
        return START_STICKY
    }

    private fun showOrUpdateOffer(offer: EvaluatedOffer) {
        val prefs = PrefsStore.load(this)
        val view = overlayView ?: inflateOverlay(prefs)
        bindOffer(view, offer)

        mainHandler.removeCallbacks(autoHideRunnable)
        mainHandler.postDelayed(autoHideRunnable, 18_000L)

        if (prefs.chimeEnabled) {
            playChime(offer.overallRating)
        }
    }

    private fun inflateOverlay(prefs: CopilotPrefs): View {
        val view = LayoutInflater.from(this).inflate(R.layout.overlay_gigu_bar, null)
        val overlayType = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
        } else {
            @Suppress("DEPRECATION")
            WindowManager.LayoutParams.TYPE_PHONE
        }

        val widthPx = (resources.displayMetrics.widthPixels * 0.94f).toInt()
        val params = WindowManager.LayoutParams(
            widthPx,
            WindowManager.LayoutParams.WRAP_CONTENT,
            overlayType,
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
                    windowManager?.updateViewLayout(view, params)
                    true
                }
                MotionEvent.ACTION_UP -> {
                    PrefsStore.savePosition(this, params.x, params.y)
                    true
                }
                else -> false
            }
        }

        view.findViewById<View>(R.id.btn_close_overlay).setOnClickListener {
            hideOverlay()
        }

        layoutParams = params
        overlayView = view
        windowManager?.addView(view, params)
        return view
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

    private fun hideOverlay() {
        mainHandler.removeCallbacks(autoHideRunnable)
        overlayView?.let { v ->
            try {
                windowManager?.removeView(v)
            } catch (_: Exception) {
            }
        }
        overlayView = null
        layoutParams = null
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
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_nav_copilot)
            .setContentTitle("RotaLucro ativo")
            .setContentText("Aguardando ofertas em Uber, 99 e inDrive.")
            .setOngoing(true)
            .build()
    }

    override fun onDestroy() {
        hideOverlay()
        super.onDestroy()
    }

    override fun onBind(intent: Intent?): IBinder? = null

    companion object {
        const val ACTION_SHOW_OFFER = "br.com.rotalucro.copiloto.SHOW_OFFER"
        const val ACTION_HIDE_OVERLAY = "br.com.rotalucro.copiloto.HIDE_OVERLAY"
        const val EXTRA_OFFER = "extra_offer"
        private const val CHANNEL_ID = "rotalucro_overlay_channel"
        private const val NOTIFICATION_ID = 4201
    }
}
