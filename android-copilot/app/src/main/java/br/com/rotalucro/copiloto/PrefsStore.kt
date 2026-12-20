package br.com.rotalucro.copiloto

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class CopilotPrefs(
    val greenMinPerKm: Double = 2.0,
    val yellowMinPerKm: Double = 1.5,
    val greenMinPerHour: Double = 45.0,
    val yellowMinPerHour: Double = 32.0,
    val costPerKm: Double = 0.78,
    val minRating: Double = 4.65,
    val voiceEnabled: Boolean = true,
    val overlayX: Int = 24,
    val overlayY: Int = 220
)

object PrefsStore {
    private const val FILE = "rotalucro_prefs"
    private const val HISTORY_KEY = "history_json"

    fun load(context: Context): CopilotPrefs {
        val sp = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        return CopilotPrefs(
            greenMinPerKm = sp.getFloat("green_km", 2.0f).toDouble(),
            yellowMinPerKm = sp.getFloat("yellow_km", 1.5f).toDouble(),
            greenMinPerHour = sp.getFloat("green_hour", 45.0f).toDouble(),
            yellowMinPerHour = sp.getFloat("yellow_hour", 32.0f).toDouble(),
            costPerKm = sp.getFloat("cost_km", 0.78f).toDouble(),
            minRating = sp.getFloat("min_rating", 4.65f).toDouble(),
            voiceEnabled = sp.getBoolean("voice_enabled", true),
            overlayX = sp.getInt("overlay_x", 24),
            overlayY = sp.getInt("overlay_y", 220)
        )
    }

    fun save(context: Context, prefs: CopilotPrefs) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putFloat("green_km", prefs.greenMinPerKm.toFloat())
            .putFloat("yellow_km", prefs.yellowMinPerKm.toFloat())
            .putFloat("green_hour", prefs.greenMinPerHour.toFloat())
            .putFloat("yellow_hour", prefs.yellowMinPerHour.toFloat())
            .putFloat("cost_km", prefs.costPerKm.toFloat())
            .putFloat("min_rating", prefs.minRating.toFloat())
            .putBoolean("voice_enabled", prefs.voiceEnabled)
            .putInt("overlay_x", prefs.overlayX)
            .putInt("overlay_y", prefs.overlayY)
            .apply()
    }

    fun savePosition(context: Context, x: Int, y: Int) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putInt("overlay_x", x)
            .putInt("overlay_y", y)
            .apply()
    }

    fun appendHistory(context: Context, offer: EvaluatedOffer) {
        val sp = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val arr = try {
            JSONArray(sp.getString(HISTORY_KEY, "[]"))
        } catch (_: Exception) {
            JSONArray()
        }

        val nowStr = SimpleDateFormat("dd/MM HH:mm", Locale("pt", "BR")).format(Date())
        val obj = JSONObject()
            .put("time", nowStr)
            .put("platform", offer.platform)
            .put("fare", offer.fare)
            .put("km", offer.totalKm)
            .put("min", offer.totalMinutes)
            .put("perKm", offer.pricePerKm)
            .put("perHour", offer.pricePerHour)
            .put("net", offer.netProfit)
            .put("verdict", offer.overallRating.name)

        val updated = JSONArray()
        updated.put(obj)
        val maxKeep = 29
        for (i in 0 until minOf(arr.length(), maxKeep)) {
            updated.put(arr.getJSONObject(i))
        }
        sp.edit().putString(HISTORY_KEY, updated.toString()).apply()
    }

    fun formatHistorySummary(context: Context): String {
        val sp = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val arr = try {
            JSONArray(sp.getString(HISTORY_KEY, "[]"))
        } catch (_: Exception) {
            JSONArray()
        }
        if (arr.length() == 0) {
            return "Nenhuma oferta detectada ainda.\nAtive as permissões e abra Uber, 99 ou inDrive."
        }
        val sb = StringBuilder("Últimas ofertas detectadas:\n\n")
        for (i in 0 until minOf(arr.length(), 10)) {
            val o = arr.getJSONObject(i)
            val color = when (o.optString("verdict")) {
                "GREEN" -> "VERDE"
                "YELLOW" -> "AMARELO"
                else -> "VERMELHO"
            }
            sb.append(
                String.format(
                    Locale("pt", "BR"),
                    "%s · %s · R$ %.2f · %.1f km · R$ %.2f/km [%s]\n",
                    o.optString("time"),
                    o.optString("platform"),
                    o.optDouble("fare"),
                    o.optDouble("km"),
                    o.optDouble("perKm"),
                    color
                )
            )
        }
        return sb.toString().trim()
    }

    fun saveDiag(context: Context, pkg: String, note: String) {
        val now = SimpleDateFormat("HH:mm:ss", Locale("pt", "BR")).format(Date())
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString("diag_time", now)
            .putString("diag_pkg", pkg)
            .putString("diag_note", note.take(180))
            .apply()
    }

    fun formatDiag(context: Context, connected: Boolean): String {
        val sp = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val time = sp.getString("diag_time", "") ?: ""
        val pkg = sp.getString("diag_pkg", "") ?: ""
        val note = sp.getString("diag_note", "") ?: ""
        val connText = if (connected) "CONECTADO" else "DESCONECTADO (reativar acessibilidade)"
        if (time.isEmpty()) {
            return "Diagnóstico: $connText\nAguardando primeiro evento de Uber, 99 ou inDrive."
        }
        return "Diagnóstico: $connText\nÚltimo evento: $time · $pkg\nDetalhe: $note"
    }
}
