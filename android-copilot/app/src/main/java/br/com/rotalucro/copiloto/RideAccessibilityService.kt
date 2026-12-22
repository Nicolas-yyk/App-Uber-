package br.com.rotalucro.copiloto

import android.accessibilityservice.AccessibilityService
import android.content.Intent
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import android.view.Display
import android.view.accessibility.AccessibilityEvent
import android.view.accessibility.AccessibilityNodeInfo
import android.view.accessibility.AccessibilityWindowInfo
import com.google.mlkit.vision.common.InputImage
import com.google.mlkit.vision.text.TextRecognition
import com.google.mlkit.vision.text.TextRecognizer
import com.google.mlkit.vision.text.latin.TextRecognizerOptions
import java.util.concurrent.Executors

class RideAccessibilityService : AccessibilityService() {

    private var lastSignature: String = ""
    private var lastOffer: EvaluatedOffer? = null
    private var lastOfferHistoryId: String = ""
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

    // OCR local offline (API 30+): roda apenas enquanto Uber ou 99 estiverem em primeiro plano
    private val ocrExecutor = Executors.newSingleThreadExecutor()
    private var textRecognizer: TextRecognizer? = null
    private var activeOcrPkg: String = ""
    private var ocrInFlight: Boolean = false
    private var ocrBackoffMs: Long = OCR_INTERVAL_MS
    private var lastOcrDiagAt: Long = 0L
    private var ocrOverlayActive: Boolean = false
    private var consecutiveEmptyOcrFrames: Int = 0
    private var ocrScheduled: Boolean = false
    private val ocrPollRunnable = Runnable {
        ocrScheduled = false
        runOcrTick()
    }

    override fun onServiceConnected() {
        super.onServiceConnected()
        isConnected = true
        ocrBackoffMs = OCR_INTERVAL_MS
        PrefsStore.saveDiag(this, "sistema", "Serviço de Acessibilidade conectado.")
        val fg = resolveActiveOcrPackage()
        if (fg != null && PrefsStore.load(this).let { it.copilotEnabled && it.ocrEnabled }) {
            startOcrLoop(fg)
        }
    }

    override fun onUnbind(intent: Intent?): Boolean {
        isConnected = false
        stopOcrLoop()
        return super.onUnbind(intent)
    }

    override fun onDestroy() {
        isConnected = false
        stopOcrLoop()
        try {
            textRecognizer?.close()
        } catch (_: Exception) {
        }
        textRecognizer = null
        try {
            ocrExecutor.shutdownNow()
        } catch (_: Exception) {
        }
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
            stopOcrLoop()
            clearPending()
            if (now - lastDiagAt > 5_000L) {
                lastDiagAt = now
                PrefsStore.saveDiag(this, eventPkg ?: "sistema", "Copiloto DESLIGADO (toque em Ligar para retomar).")
            }
            return
        }

        // Atualiza o ciclo do OCR conforme o app em primeiro plano
        if (eventPkg != null && isOcrTargetPackage(eventPkg) && basePrefs.ocrEnabled) {
            startOcrLoop(eventPkg)
        } else if (eventPkg == INDRIVE_PKG || !basePrefs.ocrEnabled) {
            stopOcrLoop()
        } else if (isWindowsChanged && basePrefs.ocrEnabled) {
            val fg = resolveActiveOcrPackage()
            if (fg != null) startOcrLoop(fg) else stopOcrLoop()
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

            val smartSample = RideOfferParser.buildSmartSample(effectiveTexts, maxItems = 14)
            val sampleLower = smartSample.lowercase(java.util.Locale("pt", "BR"))
            val isInterestingSample = sampleLower.contains("r$") ||
                sampleLower.contains("km") ||
                sampleLower.contains("min")

            if (lastSampleText.isEmpty() && smartSample.isNotEmpty()) {
                lastSampleText = lastCountsNote + smartSample
            }
            if (offer == null && isInterestingSample && smartSample.isNotEmpty()) {
                PrefsStore.saveAppSample(this, pkg, lastCountsNote + smartSample, sourceTag = "TXT")
            }

            if (offer != null) {
                handleDetectedOffer(pkg, offer, sourceTag = "TXT", now = now)
                return
            }

            if (handleStateTransition(pkg, effectiveTexts, basePrefs, now)) {
                return
            }
        }

        if (now - lastDiagAt > 2_500L && lastSampleText.isNotEmpty()) {
            lastDiagAt = now
            PrefsStore.saveDiag(this, activePkg, "Sem oferta reconhecida [TXT]: $lastSampleText")
        }
    }

    private fun handleDetectedOffer(pkg: String, offer: EvaluatedOffer, sourceTag: String, now: Long) {
        val prev = lastOffer
        val elapsed = now - lastShownAt
        if (offer.signature == lastSignature && elapsed < 15_000L) {
            return
        }

        // Mesma corrida (mesmo app + mesmo valor nos últimos 20s):
        // nunca rebaixa uma leitura melhor/completa para uma leitura parcial do OCR,
        // e quando melhorar (ex: capturou a 2ª perna), atualiza silenciosamente sem bipe nem duplicata.
        val isSameActiveRide = prev != null && offer.isSameRideAs(prev) && elapsed < 20_000L
        if (isSameActiveRide && prev != null) {
            if (!offer.shouldUpgradeOver(prev)) {
                return
            }
            lastOffer = offer
            lastSignature = offer.signature
            pendingOffer = offer
            if (lastOfferHistoryId.isNotEmpty()) {
                PrefsStore.replaceHistory(this, lastOfferHistoryId, offer)
            }
            val upgradeMsg = "OFERTA [$sourceTag]: R$ %.2f · %.1f km · %d min".format(
                java.util.Locale.US,
                offer.fare,
                offer.totalKm,
                offer.totalMinutes
            )
            PrefsStore.saveDiag(this, pkg, upgradeMsg)
            PrefsStore.saveAppSample(this, pkg, upgradeMsg, sourceTag = sourceTag)
            lastDiagAt = now
            if (Settings.canDrawOverlays(this)) {
                launchOverlay(pkg, offer, silentUpdate = true)
            }
            return
        }

        lastOffer = offer
        lastSignature = offer.signature
        lastShownAt = now
        val historyId = PrefsStore.appendHistory(this, offer)
        lastOfferHistoryId = historyId

        pendingOffer = offer
        pendingHistoryId = historyId
        pendingPkg = pkg
        pendingSeenAt = now

        val offerMsg = "OFERTA [$sourceTag]: R$ %.2f · %.1f km · %d min".format(
            java.util.Locale.US,
            offer.fare,
            offer.totalKm,
            offer.totalMinutes
        )
        PrefsStore.saveDiag(this, pkg, offerMsg)
        PrefsStore.saveAppSample(this, pkg, offerMsg, sourceTag = sourceTag)
        lastDiagAt = now

        if (!Settings.canDrawOverlays(this)) {
            PrefsStore.saveDiag(this, pkg, "Erro: permissão de janela flutuante desativada.")
            return
        }

        launchOverlay(pkg, offer, silentUpdate = false)
    }

    private fun handleStateTransition(
        pkg: String,
        texts: List<String>,
        basePrefs: CopilotPrefs,
        now: Long
    ): Boolean {
        if (!basePrefs.autoLogEnabled) return false
        val hasFreshPending = pendingOffer != null &&
            pendingPkg == pkg &&
            (now - pendingSeenAt) <= PENDING_TIMEOUT_MS
        val hasRecentAuto = lastAutoLoggedRideId.isNotEmpty() &&
            (now - lastAutoLoggedAt) <= CANCEL_WINDOW_MS

        if (!hasFreshPending && !hasRecentAuto) return false

        return when (RideStateDetector.detect(texts, hasFreshPending, hasRecentAuto, false)) {
            TripTransition.OFFER_EXPIRED -> {
                clearPending()
                PrefsStore.saveDiag(this, pkg, "Oferta expirou (não registrada).")
                lastDiagAt = now
                true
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
                true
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
                true
            }
            TripTransition.NONE -> false
        }
    }

    private fun getOrCreateRecognizer(): TextRecognizer {
        val existing = textRecognizer
        if (existing != null) return existing
        val created = TextRecognition.getClient(TextRecognizerOptions.DEFAULT_OPTIONS)
        textRecognizer = created
        return created
    }

    private fun startOcrLoop(pkg: String) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        activeOcrPkg = pkg
        if (!ocrScheduled) {
            scheduleNextOcr(350L)
        }
    }

    private fun stopOcrLoop() {
        activeOcrPkg = ""
        ocrScheduled = false
        mainHandler.removeCallbacks(ocrPollRunnable)
    }

    private fun scheduleNextOcr(delayMs: Long) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R || activeOcrPkg.isEmpty()) return
        mainHandler.removeCallbacks(ocrPollRunnable)
        ocrScheduled = true
        mainHandler.postDelayed(ocrPollRunnable, delayMs)
    }

    private fun resolveActiveOcrPackage(): String? {
        try {
            val activePkg = rootInActiveWindow?.packageName?.toString()
            if (activePkg != null && activePkg != packageName) {
                return if (isOcrTargetPackage(activePkg)) activePkg else null
            }
        } catch (_: Exception) {
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.LOLLIPOP) {
            try {
                val topWin = windows
                    ?.filter {
                        it.type != AccessibilityWindowInfo.TYPE_INPUT_METHOD &&
                            it.type != AccessibilityWindowInfo.TYPE_ACCESSIBILITY_OVERLAY
                    }
                    ?.sortedByDescending { it.layer }
                    .orEmpty()
                for (w in topWin) {
                    val pkg = try { w.root?.packageName?.toString() } catch (_: Exception) { null } ?: continue
                    if (pkg == packageName) continue
                    return if (isOcrTargetPackage(pkg)) pkg else null
                }
            } catch (_: Exception) {
            }
        }
        return null
    }

    private fun runOcrTick() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.R) return
        if (!isConnected) {
            stopOcrLoop()
            return
        }
        val basePrefs = PrefsStore.load(this)
        if (!basePrefs.copilotEnabled || !basePrefs.ocrEnabled) {
            stopOcrLoop()
            return
        }
        val power = getSystemService(POWER_SERVICE) as? PowerManager
        if (power != null && !power.isInteractive) {
            scheduleNextOcr(2_500L)
            return
        }
        val fgPkg = resolveActiveOcrPackage()
        if (fgPkg == null) {
            stopOcrLoop()
            return
        }
        activeOcrPkg = fgPkg
        if (ocrInFlight) {
            scheduleNextOcr(500L)
            return
        }
        ocrInFlight = true
        try {
            takeScreenshot(
                Display.DEFAULT_DISPLAY,
                ocrExecutor,
                object : TakeScreenshotCallback {
                    override fun onSuccess(screenshot: ScreenshotResult) {
                        var softwareBitmap: Bitmap? = null
                        try {
                            val hb = screenshot.hardwareBuffer
                            val cs = screenshot.colorSpace
                            val hwBitmap = try {
                                Bitmap.wrapHardwareBuffer(hb, cs)
                            } finally {
                                hb.close()
                            }
                            if (hwBitmap != null) {
                                softwareBitmap = try {
                                    hwBitmap.copy(Bitmap.Config.ARGB_8888, false)
                                } finally {
                                    hwBitmap.recycle()
                                }
                            }
                        } catch (_: Exception) {
                            softwareBitmap = null
                        }

                        val bmp = softwareBitmap
                        if (bmp == null) {
                            mainHandler.post {
                                ocrInFlight = false
                                scheduleNextOcr(ocrBackoffMs)
                            }
                            return
                        }

                        try {
                            val image = InputImage.fromBitmap(bmp, 0)
                            val recognizer = getOrCreateRecognizer()
                            recognizer.process(image)
                                .addOnSuccessListener { visionText ->
                                    val rawOverlayRect = FloatingOverlayService.overlayRectOnScreen
                                    val paddedOverlayRect = rawOverlayRect?.let {
                                        Rect(it.left - 16, it.top - 16, it.right + 16, it.bottom + 16)
                                    }
                                    val lines = mutableListOf<String>()
                                    for (block in visionText.textBlocks) {
                                        val box = block.boundingBox
                                        if (paddedOverlayRect != null && box != null && Rect.intersects(box, paddedOverlayRect)) {
                                            continue
                                        }
                                        for (line in block.lines) {
                                            val lineBox = line.boundingBox
                                            if (paddedOverlayRect != null && lineBox != null && Rect.intersects(lineBox, paddedOverlayRect)) {
                                                continue
                                            }
                                            val t = line.text.trim()
                                            if (t.isNotEmpty() && !RideOfferParser.isOwnOverlayLine(t)) {
                                                lines.add(t)
                                            }
                                        }
                                    }
                                    try { bmp.recycle() } catch (_: Exception) {}
                                    ocrInFlight = false
                                    ocrBackoffMs = OCR_INTERVAL_MS
                                    if (activeOcrPkg == fgPkg && resolveActiveOcrPackage() == fgPkg) {
                                        onOcrTextsReady(fgPkg, lines)
                                    }
                                    scheduleNextOcr(ocrBackoffMs)
                                }
                                .addOnFailureListener {
                                    try { bmp.recycle() } catch (_: Exception) {}
                                    ocrInFlight = false
                                    scheduleNextOcr(OCR_BACKOFF_INTERVAL_MS)
                                }
                        } catch (_: Exception) {
                            try { bmp.recycle() } catch (_: Exception) {}
                            mainHandler.post {
                                ocrInFlight = false
                                scheduleNextOcr(OCR_BACKOFF_INTERVAL_MS)
                            }
                        }
                    }

                    override fun onFailure(errorCode: Int) {
                        mainHandler.post {
                            ocrInFlight = false
                            val now = System.currentTimeMillis()
                            if (errorCode == ERROR_TAKE_SCREENSHOT_INTERVAL_TIME_SHORT) {
                                ocrBackoffMs = OCR_BACKOFF_INTERVAL_MS
                                scheduleNextOcr(ocrBackoffMs)
                            } else {
                                if (now - lastOcrDiagAt > 8_000L) {
                                    lastOcrDiagAt = now
                                    val msg = "OCR indisponível (desligue e ligue a Acessibilidade · cód $errorCode)"
                                    PrefsStore.saveDiag(this@RideAccessibilityService, fgPkg, msg)
                                    PrefsStore.saveAppSample(this@RideAccessibilityService, fgPkg, msg, sourceTag = "OCR")
                                }
                                scheduleNextOcr(
                                    if (errorCode == ERROR_TAKE_SCREENSHOT_NO_ACCESSIBILITY_ACCESS) 5_000L else OCR_BACKOFF_INTERVAL_MS
                                )
                            }
                        }
                    }
                }
            )
        } catch (e: Exception) {
            ocrInFlight = false
            val now = System.currentTimeMillis()
            if (now - lastOcrDiagAt > 8_000L) {
                lastOcrDiagAt = now
                PrefsStore.saveDiag(this, fgPkg, "Erro OCR: ${e.javaClass.simpleName}")
            }
            scheduleNextOcr(OCR_BACKOFF_INTERVAL_MS)
        }
    }

    private fun onOcrTextsReady(pkg: String, lines: List<String>) {
        if (lines.isEmpty()) return
        val basePrefs = PrefsStore.load(this)
        if (!basePrefs.copilotEnabled || !basePrefs.ocrEnabled) return
        val now = System.currentTimeMillis()
        val effCost = FinanceCalculator.effectiveCostPerKm(
            basePrefs,
            LocalDataStore.loadRides(this),
            LocalDataStore.loadExpenses(this),
            LocalDataStore.loadShifts(this)
        )
        val prefs = basePrefs.copy(costPerKm = effCost)

        val offer = RideOfferParser.parse(lines, pkg, prefs, isOcr = true)
        val smart = RideOfferParser.buildSmartSample(lines, maxItems = 14)
        val smartLow = smart.lowercase(java.util.Locale("pt", "BR"))
        val interesting = smartLow.contains("r$") || smartLow.contains("rs ") || smartLow.contains("km") || smartLow.contains("min")

        if (offer != null) {
            consecutiveEmptyOcrFrames = 0
            ocrOverlayActive = true
            handleDetectedOffer(pkg, offer, sourceTag = "OCR", now = now)
            return
        }

        if (ocrOverlayActive) {
            consecutiveEmptyOcrFrames++
            if (consecutiveEmptyOcrFrames >= 2) {
                ocrOverlayActive = false
                consecutiveEmptyOcrFrames = 0
                lastOffer = null
                lastSignature = ""
                hideOverlay()
            }
        }

        if (interesting && smart.isNotEmpty() && (now - lastOcrDiagAt) > 2_000L) {
            lastOcrDiagAt = now
            PrefsStore.saveAppSample(this, pkg, smart, sourceTag = "OCR")
        }
        handleStateTransition(pkg, lines, basePrefs, now)
    }

    private fun clearPending() {
        pendingOffer = null
        pendingHistoryId = ""
        pendingPkg = ""
        pendingSeenAt = 0L
    }

    private fun hideOverlay() {
        val intent = Intent(this, FloatingOverlayService::class.java).apply {
            action = FloatingOverlayService.ACTION_HIDE_OVERLAY
        }
        try {
            startService(intent)
        } catch (_: Exception) {
        }
    }

    private fun launchOverlay(pkg: String, offer: EvaluatedOffer, silentUpdate: Boolean = false) {
        val intent = Intent(this, FloatingOverlayService::class.java).apply {
            action = FloatingOverlayService.ACTION_SHOW_OFFER
            putExtra(FloatingOverlayService.EXTRA_OFFER, offer)
            putExtra(FloatingOverlayService.EXTRA_SILENT_UPDATE, silentUpdate)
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

        private const val OCR_INTERVAL_MS = 1_000L
        private const val OCR_BACKOFF_INTERVAL_MS = 1_500L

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

    private fun isOcrTargetPackage(pkg: String): Boolean {
        if (pkg == packageName || pkg == INDRIVE_PKG) return false
        val p = pkg.lowercase(java.util.Locale("pt", "BR"))
        if (p.contains("indriver")) return false
        return p.contains("ubercab") ||
            p.contains("app99.driver") ||
            p.contains("taxis99.driver") ||
            (p.contains("didi") && p.contains("driver"))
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
