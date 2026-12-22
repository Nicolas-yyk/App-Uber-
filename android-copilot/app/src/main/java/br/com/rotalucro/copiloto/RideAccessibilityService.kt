package br.com.rotalucro.copiloto

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.os.Build
import android.provider.Settings
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo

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

    override fun onDestroy() {
        isConnected = false
        super.onDestroy()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        isConnected = true
        val eventPkg = event?.packageName?.toString()
        val isWindowsChanged = event?.eventType == AccessibilityEvent.TYPE_WINDOWS_CHANGED
        if (!isWindowsChanged && eventPkg != null && !isTargetPackage(eventPkg)) {
            return
        }

        val now = System.currentTimeMillis()
        val basePrefs = PrefsStore.load(this)
        if (!basePrefs.copilotEnabled) {
            clearPending()
            if (now - lastDiagAt > 5_000L) {
                lastDiagAt = now
                PrefsStore.saveDiag(this, eventPkg ?: "sistema", "Copiloto DESLIGADO (toque em Ligar para retomar).")
            }
            return
        }

        val roots = collectTargetRoots(event)
        if (roots.isEmpty()) return

        val effCost = FinanceCalculator.effectiveCostPerKm(
            basePrefs,
            LocalDataStore.loadRides(this),
            LocalDataStore.loadExpenses(this),
            LocalDataStore.loadShifts(this)
        )
        val prefs = basePrefs.copy(costPerKm = effCost)
        var lastSampleText = ""
        var activePkg = eventPkg ?: ""
        var lastCountsNote = ""

        val eventTexts = mutableListOf<String>()
        if (event != null) {
            try {
                event.text?.forEach { cs ->
                    val s = cs?.toString()?.trim()
                    if (!s.isNullOrEmpty() && s.length <= 600) eventTexts.add(s)
                }
                val evDesc = event.contentDescription?.toString()?.trim()
                if (!evDesc.isNullOrEmpty() && evDesc.length <= 600 && evDesc !in eventTexts) {
                    eventTexts.add(evDesc)
                }
            } catch (_: Exception) {
            }
        }

        for ((pkg, root) in roots) {
            activePkg = pkg
            val texts = mutableListOf<String>()
            collectTexts(root, texts, 0, visibleOnly = true)
            if (eventTexts.isNotEmpty() && pkg == eventPkg) {
                for (et in eventTexts) {
                    if (et !in texts) texts.add(et)
                }
            }

            var offer = if (texts.isNotEmpty()) RideOfferParser.parse(texts, pkg, prefs) else null
            var effectiveTexts = texts

            // Pass 2 (apenas fora do inDrive): na 99/Uber contêineres customizados/animações podem
            // reportar isVisibleToUser=false mesmo com o card de oferta visível na tela.
            if (offer == null && pkg != INDRIVE_PKG) {
                val visibleLower = texts.joinToString(" | ").lowercase(java.util.Locale("pt", "BR"))
                val clearlyExpired = visibleLower.contains("a solicitação de corrida expirou") ||
                    visibleLower.contains("a solicitacao de corrida expirou") ||
                    visibleLower.contains("solicitação expirou") ||
                    visibleLower.contains("solicitacao expirou")
                if (!clearlyExpired) {
                    val allTexts = mutableListOf<String>()
                    collectTexts(root, allTexts, 0, visibleOnly = false)
                    if (eventTexts.isNotEmpty() && pkg == eventPkg) {
                        for (et in eventTexts) {
                            if (et !in allTexts) allTexts.add(et)
                        }
                    }
                    if (allTexts.isNotEmpty()) {
                        val fallbackOffer = RideOfferParser.parse(allTexts, pkg, prefs)
                        if (fallbackOffer != null) {
                            offer = fallbackOffer
                            effectiveTexts = allTexts
                        } else if (texts.isEmpty()) {
                            effectiveTexts = allTexts
                        }
                        lastCountsNote = "[v=${texts.size}/t=${allTexts.size}] "
                    }
                }
            }

            if (effectiveTexts.isEmpty()) continue

            val sampleJoined = effectiveTexts.joinToString(" | ")
            val sampleLower = sampleJoined.lowercase(java.util.Locale("pt", "BR"))
            val isInterestingSample = sampleLower.contains("r$") ||
                sampleLower.contains("km") ||
                sampleLower.contains("min")

            if (lastSampleText.isEmpty()) {
                lastSampleText = lastCountsNote + effectiveTexts.take(12).joinToString(" | ")
            }
            if (offer == null && isInterestingSample) {
                PrefsStore.saveAppSample(this, pkg, lastCountsNote + effectiveTexts.take(14).joinToString(" | "))
            }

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

                val offerMsg = "OFERTA: R$ %.2f · %.1f km · %d min".format(
                    java.util.Locale.US,
                    offer.fare,
                    offer.totalKm,
                    offer.totalMinutes
                )
                PrefsStore.saveDiag(this, pkg, offerMsg)
                PrefsStore.saveAppSample(this, pkg, offerMsg)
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
                    when (RideStateDetector.detect(effectiveTexts, hasFreshPending, hasRecentAuto, false)) {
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

    private fun collectTargetRoots(event: AccessibilityEvent?): List<Pair<String, AccessibilityNodeInfo>> {
        val eventPkg = event?.packageName?.toString()
        val result = mutableListOf<Pair<String, AccessibilityNodeInfo>>()
        val seen = HashSet<Int>()

        fun addCandidate(pkg: String?, root: AccessibilityNodeInfo?) {
            if (pkg == null || root == null || !isTargetPackage(pkg)) return
            val hash = System.identityHashCode(root)
            if (seen.add(hash)) result.add(pkg to root)
        }

        // 1. Todas as janelas interativas ordenadas da camada mais alta para a mais baixa
        // (captura bottom sheets/overlays flutuantes da 99 ANTES da janela do mapa ao fundo)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            try {
                val sortedWindows = windows
                    ?.filter {
                        it.type != AccessibilityWindowInfo.TYPE_INPUT_METHOD &&
                            it.type != AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY
                    }
                    ?.sortedByDescending { it.layer }
                    .orEmpty()
                for (win in sortedWindows) {
                    val root = try { win.root } catch (_: Exception) { null } ?: continue
                    val pkg = root.packageName?.toString() ?: continue
                    addCandidate(pkg, root)
                }
            } catch (_: Exception) {
                // Alguns aparelhos restringem windows em transições rápidas
            }
        }

        // 2. Nó de origem do evento (sobe até a raiz do popup quando rootInActiveWindow falha)
        try {
            var src = event?.source
            var hops = 0
            while (src?.parent != null && hops < 30) {
                src = src.parent
                hops++
            }
            if (src != null) {
                val pkg = src.packageName?.toString() ?: eventPkg
                addCandidate(pkg, src)
            }
        } catch (_: Exception) {
        }

        // 3. Janela ativa principal como fallback
        try {
            val activeRoot = rootInActiveWindow
            if (activeRoot != null) {
                val pkg = activeRoot.packageName?.toString() ?: eventPkg
                addCandidate(pkg, activeRoot)
            }
        } catch (_: Exception) {
        }

        return result
    }

    override fun onInterrupt() {
        // Sem estado persistente para liberar
    }

    private fun collectTexts(
        node: AccessibilityNodeInfo?,
        out: MutableList<String>,
        depth: Int,
        visibleOnly: Boolean
    ) {
        if (node == null || depth > MAX_DEPTH || out.size > MAX_NODES) return
        if (visibleOnly && !node.isVisibleToUser) return

        try {
            val text = node.text?.toString()?.trim()
            if (!text.isNullOrEmpty() && text.length <= 500) {
                out.add(text)
            }
            val desc = node.contentDescription?.toString()?.trim()
            if (!desc.isNullOrEmpty() && desc != text && desc.length <= 600) {
                out.add(desc)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
                val pane = node.paneTitle?.toString()?.trim()
                if (!pane.isNullOrEmpty() && pane != text && pane != desc && pane.length <= 120) {
                    out.add(pane)
                }
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                val state = node.stateDescription?.toString()?.trim()
                if (!state.isNullOrEmpty() && state != text && state != desc && state.length <= 120) {
                    out.add(state)
                }
            }
            val count = node.childCount
            for (i in 0 until count) {
                if (out.size > MAX_NODES) break
                val child = try { node.getChild(i) } catch (_: Exception) { null } ?: continue
                collectTexts(child, out, depth + 1, visibleOnly)
            }
        } catch (_: Exception) {
            // Nó descartado durante animação rápida da oferta
        }
    }

    companion object {
        @Volatile
        var isConnected: Boolean = false

        private const val INDRIVE_PKG = "sinet.startup.inDriver"
        private const val MAX_DEPTH = 60
        private const val MAX_NODES = 1200

        private const val PENDING_TIMEOUT_MS = 90_000L
        private const val CANCEL_WINDOW_MS = 15 * 60_000L
        private const val DUPLICATE_AUTO_LOG_MS = 5 * 60_000L

        private val TARGET_PACKAGES = setOf(
            "com.ubercab.driver",
            "com.app99.driver",
            "com.taxis99.driver",
            "com.didi.brazil.driver",
            "com.didiglobal.driver",
            "com.didi.global.driver",
            INDRIVE_PKG
        )
    }

    private fun isTargetPackage(pkg: String): Boolean {
        if (pkg == packageName) return false
        if (pkg in TARGET_PACKAGES) return true
        val p = pkg.lowercase(java.util.Locale("pt", "BR"))
        return p.contains("ubercab") ||
            p.contains("app99.driver") ||
            p.contains("taxis99.driver") ||
            (p.contains("didi") && p.contains("driver")) ||
            p.contains("indriver")
    }
}
