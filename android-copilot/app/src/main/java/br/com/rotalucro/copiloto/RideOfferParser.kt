package br.com.rotalucro.copiloto

import java.io.Serializable
import java.util.Locale
import kotlin.math.abs

enum class RatingColor : Serializable {
    GREEN, YELLOW, RED, NEUTRAL
}

data class EvaluatedOffer(
    val platform: String,
    val fare: Double,
    val totalKm: Double,
    val totalMinutes: Int,
    val passengerRating: Double,
    val pricePerKm: Double,
    val pricePerHour: Double,
    val pricePerMin: Double,
    val netProfit: Double,
    val kmColor: RatingColor,
    val hourColor: RatingColor,
    val ratingColor: RatingColor,
    val minColor: RatingColor,
    val overallRating: RatingColor,
    val signature: String
) : Serializable {
    fun compactDuration(): String {
        val h = totalMinutes / 60
        val m = totalMinutes % 60
        return String.format(Locale.US, "%dh%02dm", h, m)
    }

    fun spokenVerdict(): String {
        val head = when (overallRating) {
            RatingColor.GREEN -> "Corrida verde! Aceitar."
            RatingColor.YELLOW -> "Corrida amarela! Avalie."
            else -> "Corrida vermelha! Recusar."
        }
        val kmStr = formatSpokenBRL(pricePerKm)
        val hourInt = pricePerHour.toInt()
        val netStr = formatSpokenBRL(netProfit)
        return "$head $kmStr por quilômetro, $hourInt reais por hora, lucro líquido de $netStr."
    }

    private fun formatSpokenBRL(v: Double): String {
        val absVal = abs(v)
        val reais = absVal.toInt()
        val centavos = ((absVal - reais) * 100).toInt()
        val sign = if (v < 0) "prejuízo de " else ""
        return if (centavos == 0) "$sign$reais reais" else "$sign$reais e %02d".format(centavos)
    }
}

object RideOfferParser {
    private val FARE_REGEX = Regex("""R\$\s*([0-9]{1,4}(?:[.,][0-9]{2}))""")
    // Ex: "7 min (2,2 km)" ou "25 min (12 km)"
    private val MIN_KM_REGEX = Regex("""(\d{1,3})\s*min\s*\(\s*(\d{1,3}(?:[.,]\d{1,2})?)\s*km\s*\)""", RegexOption.IGNORE_CASE)
    private val KM_ONLY_REGEX = Regex("""(\d{1,3}(?:[.,]\d{1,2})?)\s*km\b""", RegexOption.IGNORE_CASE)
    private val MIN_ONLY_REGEX = Regex("""(\d{1,3})\s*min\b""", RegexOption.IGNORE_CASE)
    private val RATING_REGEX = Regex("""\b([45][.,]\d{2})\b""")

    private fun toDoubleBR(raw: String): Double {
        return raw.replace(",", ".").toDoubleOrNull() ?: 0.0
    }

    fun platformLabel(packageName: String): String = when (packageName) {
        "com.taxis99.driver" -> "99"
        "sinet.startup.inDriver" -> "inDrive"
        else -> "Uber"
    }

    fun evaluate(
        platform: String,
        fare: Double,
        totalKm: Double,
        totalMinutes: Int,
        passengerRating: Double,
        prefs: CopilotPrefs
    ): EvaluatedOffer {
        val safeKm = totalKm.coerceAtLeast(0.1)
        val safeMin = totalMinutes.coerceAtLeast(1)

        val pricePerKm = fare / safeKm
        val pricePerHour = (fare / safeMin) * 60.0
        val pricePerMin = fare / safeMin
        val netProfit = fare - (safeKm * prefs.costPerKm)

        val kmColor = when {
            pricePerKm >= prefs.greenMinPerKm -> RatingColor.GREEN
            pricePerKm >= prefs.yellowMinPerKm -> RatingColor.YELLOW
            else -> RatingColor.RED
        }
        val hourColor = when {
            pricePerHour >= prefs.greenMinPerHour -> RatingColor.GREEN
            pricePerHour >= prefs.yellowMinPerHour -> RatingColor.YELLOW
            else -> RatingColor.RED
        }
        val minColor = when {
            pricePerMin >= prefs.greenMinPerHour / 60.0 -> RatingColor.GREEN
            pricePerMin >= prefs.yellowMinPerHour / 60.0 -> RatingColor.YELLOW
            else -> RatingColor.RED
        }
        val ratingColor = when {
            passengerRating <= 0.0 -> RatingColor.NEUTRAL
            passengerRating >= maxOf(4.8, prefs.minRating) -> RatingColor.GREEN
            passengerRating >= prefs.minRating -> RatingColor.YELLOW
            else -> RatingColor.RED
        }

        val overall = when {
            netProfit <= 0.0 -> RatingColor.RED
            kmColor == RatingColor.GREEN && hourColor == RatingColor.GREEN && ratingColor != RatingColor.RED -> RatingColor.GREEN
            kmColor != RatingColor.RED && hourColor != RatingColor.RED -> RatingColor.YELLOW
            else -> RatingColor.RED
        }

        val sig = String.format(Locale.US, "%s|%.2f|%.1f|%d", platform, fare, safeKm, safeMin)

        return EvaluatedOffer(
            platform = platform,
            fare = fare,
            totalKm = safeKm,
            totalMinutes = safeMin,
            passengerRating = passengerRating,
            pricePerKm = pricePerKm,
            pricePerHour = pricePerHour,
            pricePerMin = pricePerMin,
            netProfit = netProfit,
            kmColor = kmColor,
            hourColor = hourColor,
            ratingColor = ratingColor,
            minColor = minColor,
            overallRating = overall,
            signature = sig
        )
    }

    fun parse(nodeTexts: List<String>, packageName: String, prefs: CopilotPrefs): EvaluatedOffer? {
        if (nodeTexts.isEmpty()) return null
        val joined = nodeTexts.joinToString(" | ")

        // Ignora telas que não têm indicador de oferta de corrida
        val lower = joined.lowercase(Locale("pt", "BR"))
        val hasOfferHint = lower.contains("r$") && (lower.contains("km") || lower.contains("min"))
        if (!hasOfferHint) return null

        // Extrai valores monetários — evita confundir bônus de espera longa ou R$/km com o valor principal
        val fares = mutableListOf<Double>()
        for (text in nodeTexts) {
            val tLow = text.lowercase(Locale("pt", "BR"))
            if (tLow.contains("/km") || tLow.contains("/h") || tLow.contains("espera")) continue
            FARE_REGEX.findAll(text).forEach { m ->
                val v = toDoubleBR(m.groupValues[1])
                if (v in 4.0..2000.0) fares.add(v)
            }
        }
        val mainFare = fares.maxOrNull() ?: return null

        // Extrai pares combinados "7 min (2,2 km)" + "25 min (12 km)" (padrão 99 e Uber)
        val combinedMatches = MIN_KM_REGEX.findAll(joined).toList()
        var totalMinutes = 0
        var totalKm = 0.0

        if (combinedMatches.isNotEmpty()) {
            for (m in combinedMatches.take(2)) {
                totalMinutes += m.groupValues[1].toIntOrNull() ?: 0
                totalKm += toDoubleBR(m.groupValues[2])
            }
        } else {
            val kms = KM_ONLY_REGEX.findAll(joined)
                .map { toDoubleBR(it.groupValues[1]) }
                .filter { it in 0.2..500.0 }
                .toList()
            val mins = MIN_ONLY_REGEX.findAll(joined)
                .mapNotNull { it.groupValues[1].toIntOrNull() }
                .filter { it in 1..480 }
                .toList()

            if (kms.isEmpty() || mins.isEmpty()) return null
            totalKm = if (kms.size >= 2) kms.take(2).sum() else kms.first()
            totalMinutes = if (mins.size >= 2) mins.take(2).sum() else mins.first()
        }

        if (totalKm < 0.3 || totalMinutes < 1) return null

        val passengerRating = RATING_REGEX.findAll(joined)
            .map { toDoubleBR(it.groupValues[1]) }
            .firstOrNull { it in 4.0..5.0 } ?: 0.0

        return evaluate(
            platform = platformLabel(packageName),
            fare = mainFare,
            totalKm = totalKm,
            totalMinutes = totalMinutes,
            passengerRating = passengerRating,
            prefs = prefs
        )
    }
}
