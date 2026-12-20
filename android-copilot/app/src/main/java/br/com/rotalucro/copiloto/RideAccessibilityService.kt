package br.com.rotalucro.copiloto

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo

class RideAccessibilityService : AccessibilityService() {

    private var lastSignature: String = ""
    private var lastShownAt: Long = 0L
    private var lastDiagAt: Long = 0L

    // Controle de oferta pendente -> aceita -> cancelada
    private var pendingOffer: EvaluatedOffer? = null
    private var pendingHistoryId: String = ""
    private var pendingPkg: String = ""
    private var pendingSeenAt: Long = 0L

    private var lastAutoLoggedRideId: String = ""
    private var lastAutoLoggedHistoryId: String = ""
    private var lastAutoLoggedSignature: String = ""
    private var lastAutoLoggedAt: Long = 0L
    private val mainHandler = android.os.Handler(android.os.Looper.getMainLooper())

    override fun onServiceConnected() {
        super.onServiceConnected()
        isConnected = true
        PrefsStore.saveDiag(this, "sistema", "Serviço de Acessibilidade conectado.")
    }

    override fun onUnbind(intent: Intent?): Boolean {
        isConnected = false
        return super.onUnbind(intent)
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        isConnected = true
        val eventPkg = event?.packageName?.toString()
        val isWindowsChanged = event?.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED
        if (!isWindowsChanged && eventPkg != null && eventPkg !in TARGET_PACKAGES) {
            return
        }

        val now = System.currentTimeMillis()
        val roots = collectTargetRoots(eventPkg)
        if (roots.isEmpty()) return

        val basePrefs = PrefsStore.load(this)
        val effCost = FinanceCalculator.effectiveCostPerKm(
            basePrefs,
            LocalDataStore.loadRides(this),
            LocalDataStore.loadExpenses(this),
            LocalDataStore.loadShifts(this)
        )
        val prefs = basePrefs.copy(costPerKm = effCost)
        var lastSampleText = ""
        var activePkg = eventPkg ?: ""

        for ((pkg, root) in roots) {
            activePkg = pkg
            val texts = mutableListOf<String>()
            collectTexts(root, texts, 0)
            if (texts.isEmpty()) continue

            if (lastSampleText.isEmpty()) {
                lastSampleText = texts.take(10).joinToString(" | ")
            }

            val offer = RideOfferParser.parse(texts, pkg, prefs)
            if (offer != null) {
                if (offer.signature == lastSignature && (now - lastShownAt) < 12_000L) {
                    return
                }

                lastSignature = offer.signature
                lastShownAt = now
                val historyId = PrefsStore.appendHistory(this, offer)

                // Guarda como oferta pendente para detectar aceite automático em até 90s
                pendingOffer = offer
                pendingHistoryId = historyId
                pendingPkg = pkg
                pendingSeenAt = now

                PrefsStore.saveDiag(
                    this,
                    pkg,
                    "OFERTA: R$ %.2f · %.1f km · %d min".format(
                        java.util.Locale.US,
                        offer.fare,
                        offer.totalKm,
                        offer.totalMinutes
                    )
                )
                lastDiagAt = now

                if (!Settings.canDrawOverlays(this)) {
                    PrefsStore.saveDiag(this, pkg, "Erro: permissão de janela flutuante desativada.")
                    return
                }

                launchOverlay(pkg, offer)
                return
            }

            // Verifica transição de estado (expirou / aceita / cancelada)
            if (basePrefs.autoLogEnabled) {
                val hasFreshPending = pendingOffer != null &&
                    pendingPkg == pkg &&
                    (now - pendingSeenAt) <= PENDING_TIMEOUT_MS
                val hasRecentAuto = lastAutoLoggedRideId.isNotEmpty() &&
                    (now - lastAutoLoggedAt) <= CANCEL_WINDOW_MS

                if (hasFreshPending || hasRecentAuto) {
                    when (RideStateDetector.detect(texts, hasFreshPending, hasRecentAuto, false)) {
                        TripTransition.OFFER_EXPIRED -> {
                            clearPending()
                            PrefsStore.saveDiag(this, pkg, "Oferta expirou (não registrada).")
                            lastDiagAt = now
                            return
                        }
                        TripTransition.RIDE_ACCEPTED -> {
                            val accepted = pendingOffer
                            if (accepted != null &&
                                !(accepted.signature == lastAutoLoggedSignature && (now - lastAutoLoggedAt) < DUPLICATE_AUTO_LOG_MS)
                            ) {
                                val rideId = "auto_$now"
                                LocalDataStore.addRide(
                                    this,
                                    RideEntry(
                                        id = rideId,
                                        date = FinanceCalculator.todayIso(now),
                                        platform = accepted.platform,
                                        fare = accepted.fare,
                                        distanceKm = accepted.totalKm,
                                        durationMin = accepted.totalMinutes,
                                        status = "completed",
                                        note = "Auto (aceita)"
                                    )
                                )
                                if (pendingHistoryId.isNotEmpty()) {
                                    PrefsStore.markHistoryStatus(this, pendingHistoryId, "completed")
                                }
                                lastAutoLoggedRideId = rideId
                                lastAutoLoggedHistoryId = pendingHistoryId
                                lastAutoLoggedSignature = accepted.signature
                                lastAutoLoggedAt = now
                                PrefsStore.saveDiag(
                                    this,
                                    pkg,
                                    "ACEITA -> salva no Financeiro: R$ %.2f (%.1f km)".format(
                                        java.util.Locale.US,
                                        accepted.fare,
                                        accepted.totalKm
                                    )
                                )
                                lastDiagAt = now
                                val msg = String.format(
                                    java.util.Locale("pt", "BR"),
                                    "RotaLucro: %s R$ %.2f salva no Financeiro!",
                                    accepted.platform,
                                    accepted.fare
                                )
                                mainHandler.post {
                                    android.widget.Toast.makeText(applicationContext, msg, android.widget.Toast.LENGTH_SHORT).show()
                                }
                            }
                            clearPending()
                            return
                        }
                        TripTransition.RIDE_CANCELED -> {
                            if (lastAutoLoggedRideId.isNotEmpty()) {
                                LocalDataStore.deleteRide(this, lastAutoLoggedRideId)
                                if (lastAutoLoggedHistoryId.isNotEmpty()) {
                                    PrefsStore.markHistoryStatus(this, lastAutoLoggedHistoryId, "rejected")
                                }
                                PrefsStore.saveDiag(this, pkg, "Corrida cancelada -> removida do Financeiro.")
                                lastDiagAt = now
                                lastAutoLoggedRideId = ""
                                lastAutoLoggedHistoryId = ""
                                mainHandler.post {
                                    android.widget.Toast.makeText(
                                        applicationContext,
                                        "RotaLucro: corrida cancelada removida do Financeiro.",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                }
                            }
                            clearPending()
                            return
                        }
                        TripTransition.NONE -> {}
                    }
                }
            }
        }

        if (now - lastDiagAt > 2_500L && lastSampleText.isNotEmpty()) {
            lastDiagAt = now
            PrefsStore.saveDiag(this, activePkg, "Sem oferta reconhecida: $lastSampleText")
        }
    }

    private fun clearPending() {
        pendingOffer = null
        pendingHistoryId = ""
        pendingPkg = ""
        pendingSeenAt = 0L
    }

    private fun launchOverlay(pkg: String, offer: EvaluatedOffer) {
        val intent = Intent(this, FloatingOverlayService::class.java).apply {
            action = FloatingOverlayService.ACTION_SHOW_OFFER
            putExtra(FloatingOverlayService.EXTRA_OFFER, offer)
        }
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        } catch (e: Exception) {
            try {
                startService(intent)
            } catch (e2: Exception) {
                PrefsStore.saveDiag(this, pkg, "Falha ao abrir barra: ${e2.javaClass.simpleName}")
            }
        }
    }

    private fun collectTargetRoots(eventPkg: String?): List<Pair<String, AccessibilityNodeInfo>> {
        val result = mutableListOf<Pair<String, AccessibilityNodeInfo>>()
        val seen = HashSet<Int>()

        // 1. Janela ativa principal
        rootInActiveWindow?.let { root ->
            val pkg = root.packageName?.toString() ?: eventPkg
            if (pkg != null && pkg in TARGET_PACKAGES) {
                val hash = System.identityHashCode(root)
                if (seen.add(hash)) result.add(pkg to root)
            }
        }

        // 2. Todas as janelas interativas de apps (captura popups/overlays de oferta da 99/Uber/inDrive)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            try {
                windows?.forEach { win ->
                    if (win.type != android.view.accessibility.AccessibilityWindowInfo.TYPE_APPLICATION) {
                        return@forEach
                    }
                    val root = win.root ?: return@forEach
                    val pkg = root.packageName?.toString() ?: return@forEach
                    if (pkg in TARGET_PACKAGES) {
                        val hash = System.identityHashCode(root)
                        if (seen.add(hash)) result.add(pkg to root)
                    }
                }
            } catch (_: Exception) {
                // Alguns aparelhos restringem windows em transições rápidas
            }
        }

        return result
    }

    override fun onInterrupt() {
        // Sem estado persistente para liberar
    }

    private fun collectTexts(node: AccessibilityNodeInfo?, out: MutableList<String>, depth: Int) {
        if (node == null || depth > 35 || out.size > 400) return
        // Ignora nós ocultos/fora da tela (ex: cards antigos atrás do popup do inDrive)
        if (!node.isVisibleToUser) return
        val text = node.text?.toString()?.trim()
        if (!text.isNullOrEmpty() && text.length <= 240) {
            out.add(text)
        }
        val desc = node.contentDescription?.toString()?.trim()
        if (!desc.isNullOrEmpty() && desc != text && desc.length <= 240) {
            out.add(desc)
        }
        val count = node.childCount
        for (i in 0 until count) {
            val child = node.getChild(i) ?: continue
            collectTexts(child, out, depth + 1)
        }
    }

    companion object {
        @Volatile
        var isConnected: Boolean = false

        private const val PENDING_TIMEOUT_MS = 90_000L
        private const val CANCEL_WINDOW_MS = 15 * 60_000L
        private const val DUPLICATE_AUTO_LOG_MS = 5 * 60_000L

        private val TARGET_PACKAGES = setOf(
            "com.ubercab.driver",
            "com.app99.driver",
            "com.taxis99.driver",
            "com.didi.brazil.driver",
            "com.didiglobal.driver",
            "sinet.startup.inDriver"
        )
    }
}
