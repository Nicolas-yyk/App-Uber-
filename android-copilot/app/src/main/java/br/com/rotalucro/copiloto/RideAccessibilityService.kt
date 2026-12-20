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

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {
        val pkg = event?.packageName?.toString() ?: return
        if (pkg !in TARGET_PACKAGES) return
        if (!Settings.canDrawOverlays(this)) return

        val root = rootInActiveWindow ?: return
        val texts = mutableListOf<String>()
        collectTexts(root, texts, 0)

        val prefs = PrefsStore.load(this)
        val offer = RideOfferParser.parse(texts, pkg, prefs) ?: return

        val now = System.currentTimeMillis()
        // Evita disparar voz repetida enquanto a mesma oferta continua na tela
        if (offer.signature == lastSignature && (now - lastShownAt) < 12_000L) {
            return
        }

        lastSignature = offer.signature
        lastShownAt = now
        PrefsStore.appendHistory(this, offer)

        val intent = Intent(this, FloatingOverlayService::class.java).apply {
            action = FloatingOverlayService.ACTION_SHOW_OFFER
            putExtra(FloatingOverlayService.EXTRA_OFFER, offer)
        }
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            startForegroundService(intent)
        } else {
            startService(intent)
        }
    }

    override fun onInterrupt() {
        // Sem estado persistente para liberar
    }

    private fun collectTexts(node: AccessibilityNodeInfo?, out: MutableList<String>, depth: Int) {
        if (node == null || depth > 18 || out.size > 160) return
        val text = node.text?.toString()?.trim()
        if (!text.isNullOrEmpty() && text.length <= 120) {
            out.add(text)
        }
        val desc = node.contentDescription?.toString()?.trim()
        if (!desc.isNullOrEmpty() && desc != text && desc.length <= 120) {
            out.add(desc)
        }
        for (i in 0 until node.childCount) {
            collectTexts(node.getChild(i), out, depth + 1)
        }
    }

    companion object {
        private val TARGET_PACKAGES = setOf(
            "com.ubercab.driver",
            "com.taxis99.driver",
            "sinet.startup.inDriver"
        )
    }
}
