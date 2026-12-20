package br.com.rotalucro.copiloto

import android.content.Intent
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.text.TextUtils
import android.widget.Button
import android.widget.CheckBox
import android.widget.EditText
import android.widget.TextView
import android.widget.Toast
import androidx.appcompat.app.AppCompatActivity
import java.util.Locale

class MainActivity : AppCompatActivity() {

    private lateinit var tvOverlayStatus: TextView
    private lateinit var tvAccessibilityStatus: TextView
    private lateinit var tvDiag: TextView
    private lateinit var tvHistory: TextView
    private lateinit var etGreenKm: EditText
    private lateinit var etYellowKm: EditText
    private lateinit var etGreenHour: EditText
    private lateinit var etYellowHour: EditText
    private lateinit var etCostKm: EditText
    private lateinit var etMinRating: EditText
    private lateinit var cbVoice: CheckBox

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        tvOverlayStatus = findViewById(R.id.tv_overlay_status)
        tvAccessibilityStatus = findViewById(R.id.tv_accessibility_status)
        tvDiag = findViewById(R.id.tv_diag)
        tvHistory = findViewById(R.id.tv_history)
        etGreenKm = findViewById(R.id.et_green_km)
        etYellowKm = findViewById(R.id.et_yellow_km)
        etGreenHour = findViewById(R.id.et_green_hour)
        etYellowHour = findViewById(R.id.et_yellow_hour)
        etCostKm = findViewById(R.id.et_cost_km)
        etMinRating = findViewById(R.id.et_min_rating)
        cbVoice = findViewById(R.id.cb_voice)

        loadPrefsIntoForm()

        findViewById<Button>(R.id.btn_grant_overlay).setOnClickListener {
            val intent = Intent(
                Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                Uri.parse("package:$packageName")
            )
            startActivity(intent)
        }

        findViewById<Button>(R.id.btn_grant_accessibility).setOnClickListener {
            startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS))
        }

        findViewById<Button>(R.id.btn_save_prefs).setOnClickListener {
            val prefs = readFormPrefs()
            PrefsStore.save(this, prefs)
            Toast.makeText(this, "Metas salvas com sucesso!", Toast.LENGTH_SHORT).show()
        }

        findViewById<Button>(R.id.btn_test_overlay).setOnClickListener {
            if (!Settings.canDrawOverlays(this)) {
                Toast.makeText(this, "Ative primeiro a permissão de janela flutuante.", Toast.LENGTH_LONG).show()
                return@setOnClickListener
            }
            val prefs = readFormPrefs()
            PrefsStore.save(this, prefs)
            val sample = RideOfferParser.evaluate(
                platform = "99",
                fare = 23.40,
                totalKm = 14.2,
                totalMinutes = 32,
                passengerRating = 5.00,
                prefs = prefs
            )
            val intent = Intent(this, FloatingOverlayService::class.java).apply {
                action = FloatingOverlayService.ACTION_SHOW_OFFER
                putExtra(FloatingOverlayService.EXTRA_OFFER, sample)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                startForegroundService(intent)
            } else {
                startService(intent)
            }
        }

        findViewById<Button>(R.id.btn_hide_overlay).setOnClickListener {
            val intent = Intent(this, FloatingOverlayService::class.java).apply {
                action = FloatingOverlayService.ACTION_HIDE_OVERLAY
            }
            startService(intent)
        }
    }

    override fun onResume() {
        super.onResume()
        refreshPermissionStatus()
        tvDiag.text = PrefsStore.formatDiag(this, RideAccessibilityService.isConnected)
        tvHistory.text = PrefsStore.formatHistorySummary(this)
    }

    private fun loadPrefsIntoForm() {
        val p = PrefsStore.load(this)
        val locale = Locale.US
        etGreenKm.setText(String.format(locale, "%.2f", p.greenMinPerKm))
        etYellowKm.setText(String.format(locale, "%.2f", p.yellowMinPerKm))
        etGreenHour.setText(String.format(locale, "%.2f", p.greenMinPerHour))
        etYellowHour.setText(String.format(locale, "%.2f", p.yellowMinPerHour))
        etCostKm.setText(String.format(locale, "%.2f", p.costPerKm))
        etMinRating.setText(String.format(locale, "%.2f", p.minRating))
        cbVoice.isChecked = p.voiceEnabled
    }

    private fun readFormPrefs(): CopilotPrefs {
        val current = PrefsStore.load(this)
        return current.copy(
            greenMinPerKm = etGreenKm.text.toString().replace(",", ".").toDoubleOrNull() ?: 2.0,
            yellowMinPerKm = etYellowKm.text.toString().replace(",", ".").toDoubleOrNull() ?: 1.5,
            greenMinPerHour = etGreenHour.text.toString().replace(",", ".").toDoubleOrNull() ?: 45.0,
            yellowMinPerHour = etYellowHour.text.toString().replace(",", ".").toDoubleOrNull() ?: 32.0,
            costPerKm = etCostKm.text.toString().replace(",", ".").toDoubleOrNull() ?: 0.78,
            minRating = etMinRating.text.toString().replace(",", ".").toDoubleOrNull() ?: 4.65,
            voiceEnabled = cbVoice.isChecked
        )
    }

    private fun refreshPermissionStatus() {
        val overlayOk = Settings.canDrawOverlays(this)
        tvOverlayStatus.text = if (overlayOk) "Janela flutuante: ATIVADA" else "Janela flutuante: PENDENTE"
        tvOverlayStatus.setTextColor(Color.parseColor(if (overlayOk) "#10B981" else "#FBBF24"))

        val accessOk = isAccessibilityEnabled()
        tvAccessibilityStatus.text = if (accessOk) {
            "Leitura automática (Acessibilidade): ATIVADA"
        } else {
            "Leitura automática (Acessibilidade): PENDENTE"
        }
        tvAccessibilityStatus.setTextColor(Color.parseColor(if (accessOk) "#10B981" else "#FBBF24"))
    }

    private fun isAccessibilityEnabled(): Boolean {
        val expected = "$packageName/${RideAccessibilityService::class.java.canonicalName}"
        val enabled = Settings.Secure.getString(
            contentResolver,
            Settings.Secure.ENABLED_ACCESSIBILITY_SERVICES
        ) ?: return false
        val splitter = TextUtils.SimpleStringSplitter(':')
        splitter.setString(enabled)
        while (splitter.hasNext()) {
            if (splitter.next().equals(expected, ignoreCase = true)) {
                return true
            }
        }
        return false
    }
}
