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
    val costMode: String = "manual", // "auto" ou "manual"
    val minRating: Double = 4.65,
    val dailyGoal: Double = 300.0,
    val vehicleLabel: String = "",
    val preferredMapApp: String = "google_maps",
    val chimeEnabled: Boolean = true,
    val autoLogEnabled: Boolean = true,
    val ocrEnabled: Boolean = true,
    val copilotEnabled: Boolean = true,
    val overlayX: Int = 24,
    val overlayY: Int = 180,
    val badgeX: Int = 16,
    val badgeY: Int = 460
)

data class DetectedOfferEntry(
    val id: String,
    val timestampMs: Long,
    val timeLabel: String,
    val platform: String,
    val fare: Double,
    val totalKm: Double,
    val totalMinutes: Int,
    val passengerRating: Double,
    val pricePerKm: Double,
    val pricePerHour: Double,
    val netProfit: Double,
    val verdict: String,
    val loggedStatus: String // "" | "completed" | "rejected"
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
            costMode = sp.getString("cost_mode", "manual") ?: "manual",
            minRating = sp.getFloat("min_rating", 4.65f).toDouble(),
            dailyGoal = sp.getFloat("daily_goal", 300.0f).toDouble(),
            vehicleLabel = sp.getString("vehicle_label", "") ?: "",
            preferredMapApp = sp.getString("map_app", "google_maps") ?: "google_maps",
            chimeEnabled = sp.getBoolean("chime_enabled", true),
            autoLogEnabled = sp.getBoolean("auto_log_enabled", true),
            ocrEnabled = sp.getBoolean("ocr_enabled", true),
            copilotEnabled = sp.getBoolean("copilot_enabled", true),
            overlayX = sp.getInt("overlay_x", 24),
            overlayY = sp.getInt("overlay_y", 180),
            badgeX = sp.getInt("badge_x", 16),
            badgeY = sp.getInt("badge_y", 460)
        )
    }

    fun save(context: Context, prefs: CopilotPrefs) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putFloat("green_km", prefs.greenMinPerKm.toFloat())
            .putFloat("yellow_km", prefs.yellowMinPerKm.toFloat())
            .putFloat("green_hour", prefs.greenMinPerHour.toFloat())
            .putFloat("yellow_hour", prefs.yellowMinPerHour.toFloat())
            .putFloat("cost_km", prefs.costPerKm.toFloat())
            .putString("cost_mode", prefs.costMode)
            .putFloat("min_rating", prefs.minRating.toFloat())
            .putFloat("daily_goal", prefs.dailyGoal.toFloat())
            .putString("vehicle_label", prefs.vehicleLabel.trim().take(60))
            .putString("map_app", prefs.preferredMapApp)
            .putBoolean("chime_enabled", prefs.chimeEnabled)
            .putBoolean("auto_log_enabled", prefs.autoLogEnabled)
            .putBoolean("ocr_enabled", prefs.ocrEnabled)
            .putBoolean("copilot_enabled", prefs.copilotEnabled)
            .putInt("overlay_x", prefs.overlayX)
            .putInt("overlay_y", prefs.overlayY)
            .putInt("badge_x", prefs.badgeX)
            .putInt("badge_y", prefs.badgeY)
            .apply()
    }

    fun setCopilotEnabled(context: Context, enabled: Boolean) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putBoolean("copilot_enabled", enabled)
            .apply()
    }

    fun saveBadgePosition(context: Context, x: Int, y: Int) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putInt("badge_x", x)
            .putInt("badge_y", y)
            .apply()
    }

    fun savePosition(context: Context, x: Int, y: Int) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putInt("overlay_x", x)
            .putInt("overlay_y", y)
            .apply()
    }

    fun appendHistory(context: Context, offer: EvaluatedOffer): String {
        val sp = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val arr = try {
            JSONArray(sp.getString(HISTORY_KEY, "[]"))
        } catch (_: Exception) {
            JSONArray()
        }

        val nowMs = System.currentTimeMillis()
        val entryId = "det_$nowMs"
        val nowStr = SimpleDateFormat("dd/MM HH:mm", Locale("pt", "BR")).format(Date(nowMs))
        val obj = JSONObject()
            .put("id", entryId)
            .put("ts", nowMs)
            .put("time", nowStr)
            .put("platform", offer.platform)
            .put("fare", offer.fare)
            .put("km", offer.totalKm)
            .put("min", offer.totalMinutes)
            .put("rating", offer.passengerRating)
            .put("perKm", offer.pricePerKm)
            .put("perHour", offer.pricePerHour)
            .put("net", offer.netProfit)
            .put("verdict", offer.overallRating.name)
            .put("loggedStatus", "")

        val updated = JSONArray()
        updated.put(obj)
        for (i in 0 until minOf(arr.length(), 29)) {
            updated.put(arr.getJSONObject(i))
        }
        sp.edit().putString(HISTORY_KEY, updated.toString()).apply()
        return entryId
    }

    fun replaceHistory(context: Context, id: String, offer: EvaluatedOffer) {
        if (id.isEmpty()) return
        val sp = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val arr = try {
            JSONArray(sp.getString(HISTORY_KEY, "[]"))
        } catch (_: Exception) {
            JSONArray()
        }
        var changed = false
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optString("id") == id) {
                o.put("fare", offer.fare)
                o.put("km", offer.totalKm)
                o.put("min", offer.totalMinutes)
                o.put("rating", offer.passengerRating)
                o.put("perKm", offer.pricePerKm)
                o.put("perHour", offer.pricePerHour)
                o.put("net", offer.netProfit)
                o.put("verdict", offer.overallRating.name)
                changed = true
                break
            }
        }
        if (changed) {
            sp.edit().putString(HISTORY_KEY, arr.toString()).apply()
        }
    }

    fun loadHistory(context: Context): List<DetectedOfferEntry> {
        val sp = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val arr = try {
            JSONArray(sp.getString(HISTORY_KEY, "[]"))
        } catch (_: Exception) {
            JSONArray()
        }
        val list = mutableListOf<DetectedOfferEntry>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            list.add(
                DetectedOfferEntry(
                    id = o.optString("id", "det_$i"),
                    timestampMs = o.optLong("ts", 0L),
                    timeLabel = o.optString("time", ""),
                    platform = o.optString("platform", "Uber"),
                    fare = o.optDouble("fare", 0.0),
                    totalKm = o.optDouble("km", 0.0),
                    totalMinutes = o.optInt("min", 0),
                    passengerRating = o.optDouble("rating", 0.0),
                    pricePerKm = o.optDouble("perKm", 0.0),
                    pricePerHour = o.optDouble("perHour", 0.0),
                    netProfit = o.optDouble("net", 0.0),
                    verdict = o.optString("verdict", "YELLOW"),
                    loggedStatus = o.optString("loggedStatus", "")
                )
            )
        }
        return list
    }

    fun markHistoryStatus(context: Context, id: String, status: String) {
        val sp = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val arr = try {
            JSONArray(sp.getString(HISTORY_KEY, "[]"))
        } catch (_: Exception) {
            JSONArray()
        }
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.optString("id") == id) {
                o.put("loggedStatus", status)
                break
            }
        }
        sp.edit().putString(HISTORY_KEY, arr.toString()).apply()
    }

    fun saveDiag(context: Context, pkg: String, note: String) {
        val now = SimpleDateFormat("HH:mm:ss", Locale("pt", "BR")).format(Date())
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString("diag_time", now)
            .putString("diag_pkg", pkg)
            .putString("diag_note", note.take(220))
            .apply()
    }

    private fun sampleKeyForPkg(pkg: String): Pair<String, String>? {
        val p = pkg.lowercase(Locale("pt", "BR"))
        return when {
            p.contains("ubercab") -> "uber" to "Uber"
            p.contains("app99") || p.contains("taxis99") || (p.contains("didi") && p.contains("driver")) -> "99" to "99"
            p.contains("indriver") -> "indrive" to "inDrive"
            else -> null
        }
    }

    fun saveAppSample(context: Context, pkg: String, note: String, sourceTag: String = "TXT") {
        val (key, _) = sampleKeyForPkg(pkg) ?: return
        val now = SimpleDateFormat("HH:mm:ss", Locale("pt", "BR")).format(Date())
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString("sample_${key}_time", now)
            .putString("sample_${key}_pkg", pkg)
            .putString("sample_${key}_src", sourceTag.take(6))
            .putString("sample_${key}_note", note.take(360))
            .apply()
    }

    fun formatDiag(context: Context, connected: Boolean, accessSettingEnabled: Boolean = false): String {
        val sp = context.getSharedPreferences(FILE, Context.MODE_PRIVATE)
        val time = sp.getString("diag_time", "") ?: ""
        val pkg = sp.getString("diag_pkg", "") ?: ""
        val note = sp.getString("diag_note", "") ?: ""
        val connText = when {
            connected -> "CONECTADO E ATIVO"
            accessSettingEnabled -> "PERMISSÃO ATIVA · aguardando evento (se não ler, desligue e ligue a Acessibilidade)"
            else -> "DESCONECTADO (ativar Acessibilidade)"
        }
        val sb = StringBuilder()
        if (time.isEmpty()) {
            sb.append("Status: ").append(connText)
                .append("\nAguardando primeiro evento de Uber, 99 ou inDrive.")
        } else {
            sb.append("Status: ").append(connText)
                .append("\nÚltimo app: ").append(time).append(" · ").append(pkg)
                .append("\n").append(note)
        }
        val samples = listOf("uber" to "Uber", "99" to "99", "indrive" to "inDrive")
            .mapNotNull { (key, label) ->
                val sTime = sp.getString("sample_${key}_time", "") ?: ""
                val sSrc = sp.getString("sample_${key}_src", "TXT") ?: "TXT"
                val sNote = sp.getString("sample_${key}_note", "") ?: ""
                if (sTime.isNotEmpty() && sNote.isNotEmpty()) {
                    "[$label $sTime · $sSrc] $sNote"
                } else {
                    null
                }
            }
        if (samples.isNotEmpty()) {
            sb.append("\n\n— Últimas leituras por app —\n")
            sb.append(samples.joinToString("\n"))
        }
        return sb.toString()
    }
}
