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
    private val NON_BREAKING_SPACE = Regex("""[\u00A0\u202F]""")
    private val FARE_REGEX = Regex("""R\$\s*([0-9]{1,3}(?:\.[0-9]{3})*,[0-9]{2}|[0-9]{1,4}(?:[.,][0-9]{2}))""")
    // Ex: "3 min (427 m)", "7 min (2,2 km)", "25 min (12 km)" ou "7 min · 2,2 km"
    private val MIN_DIST_REGEX = Regex(
        """(\d{1,3})\s*(?:min|minutos?)\s*[\(\-·•]\s*(\d{1,4}(?:[.,]\d{1,2})?)\s*(km|m)\b""",
        RegexOption.IGNORE_CASE
    )
    // Ex: "1 h 05 min" ou "1h05m"
    private val HOUR_MIN_REGEX = Regex("""(\d{1,2})\s*h\s*(\d{1,2})\s*(?:min|m)\b""", RegexOption.IGNORE_CASE)
    private val KM_ONLY_REGEX = Regex("""(\d{1,3}(?:[.,]\d{1,2})?)\s*km\b""", RegexOption.IGNORE_CASE)
    // Metros apenas entre parênteses ou seguidos de "metros" para evitar confundir com número de rua
    private val METERS_ONLY_REGEX = Regex("""\(\s*(\d{2,4})\s*m\s*\)|(\d{2,4})\s*metros?\b""", RegexOption.IGNORE_CASE)
    private val MIN_ONLY_REGEX = Regex("""(\d{1,3})\s*(?:min|minutos?)\b""", RegexOption.IGNORE_CASE)
    private val RATE_PER_UNIT_REGEX = Regex("""R\$\s*[0-9.,]+\s*/\s*(?:km|h|hora|min)""", RegexOption.IGNORE_CASE)
    private val RATING_WITH_HINT_REGEX = Regex("""(?:★|⭐|nota)?\s*([345][.,]\d{2})\s*[·•\-]\s*\+?\d+\s*(?:corrida|viagem)""", RegexOption.IGNORE_CASE)
    private val RATING_REGEX = Regex("""(?<![\d.,])([345][.,]\d{2})(?![\d.,])""")

    private val PT_BR = Locale("pt", "BR")

    private fun toDoubleBR(raw: String): Double {
        val cleaned = raw.trim()
        val normalized = if (cleaned.contains(",") && cleaned.contains(".")) {
            cleaned.replace(".", "").replace(",", ".")
        } else {
            cleaned.replace(",", ".")
        }
        return normalized.toDoubleOrNull() ?: 0.0
    }

    private fun normalize(text: String): String =
        NON_BREAKING_SPACE.replace(text, " ").trim()

    private fun isExcludedMonetaryLine(text: String): Boolean {
        val tLow = text.lowercase(PT_BR)
        return tLow.contains("/km") ||
            tLow.contains("/h") ||
            tLow.contains("/min") ||
            tLow.contains("por km") ||
            tLow.contains("por hora") ||
            tLow.contains("espera") ||
            tLow.contains("tarifa base") ||
            tLow.contains("dinâmica incl") ||
            tLow.contains("dinamica incl") ||
            tLow.contains("bônus incl") ||
            tLow.contains("bonus incl") ||
            tLow.contains("incl.")
    }

    fun platformLabel(packageName: String): String = when (packageName) {
        "com.app99.driver",
        "com.taxis99.driver",
        "com.didi.brazil.driver",
        "com.didiglobal.driver" -> "99"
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
        val cleanedNodes = nodeTexts.map { normalize(it) }.filter { it.isNotEmpty() }
        if (cleanedNodes.isEmpty()) return null

        // Junta nós quebrados como ["R$", "8,30"] em "R$ 8,30"
        val mergedNodes = mutableListOf<String>()
        var idx = 0
        while (idx < cleanedNodes.size) {
            val cur = cleanedNodes[idx]
            if (cur == "R$" && idx + 1 < cleanedNodes.size) {
                mergedNodes.add("R$ ${cleanedNodes[idx + 1]}")
                idx += 2
            } else if (cur.endsWith("R$") && idx + 1 < cleanedNodes.size) {
                mergedNodes.add("$cur ${cleanedNodes[idx + 1]}")
                idx += 2
            } else {
                mergedNodes.add(cur)
                idx++
            }
        }

        val joined = mergedNodes.joinToString(" | ")
        val lower = joined.lowercase(PT_BR)
        val hasOfferHint = lower.contains("r$") && (lower.contains("km") || lower.contains("min") || lower.contains(" m)"))
        if (!hasOfferHint) return null

        // Extrai valores monetários — evita confundir R$/km, espera longa ou tarifa base dinâmica
        val fares = mutableListOf<Double>()
        for (text in mergedNodes) {
            if (text.length <= 70 && isExcludedMonetaryLine(text)) continue
            val sanitizedText = RATE_PER_UNIT_REGEX.replace(text, " ")
            FARE_REGEX.findAll(sanitizedText).forEach { m ->
                val v = toDoubleBR(m.groupValues[1])
                if (v in 4.0..2000.0) fares.add(v)
            }
        }
        val mainFare = fares.maxOrNull() ?: return null

        // Remove valores R$/km antes de procurar distâncias (evita confundir R$4,94/km com distância)
        val sanitizedForDist = RATE_PER_UNIT_REGEX.replace(joined, " ")

        // Extrai pares combinados "3 min (427 m)" + "3 min (1,2 km)" ou "7 min (2,2 km)" + "25 min (12 km)"
        val combinedMatches = MIN_DIST_REGEX.findAll(sanitizedForDist).toList()
        var totalMinutes = 0
        var totalKm = 0.0

        if (combinedMatches.isNotEmpty()) {
            for (m in combinedMatches.take(2)) {
                totalMinutes += m.groupValues[1].toIntOrNull() ?: 0
                val rawDist = toDoubleBR(m.groupValues[2])
                val unit = m.groupValues[3].lowercase(PT_BR)
                totalKm += if (unit == "m") rawDist / 1000.0 else rawDist
            }
        } else {
            val kms = KM_ONLY_REGEX.findAll(sanitizedForDist)
                .map { toDoubleBR(it.groupValues[1]) }
                .filter { it in 0.2..500.0 }
                .toList()
            val metersKm = METERS_ONLY_REGEX.findAll(sanitizedForDist)
                .mapNotNull { m ->
                    val raw = m.groupValues[1].ifEmpty { m.groupValues[2] }
                    raw.toDoubleOrNull()?.div(1000.0)
                }
                .filter { it in 0.05..2.5 }
                .toList()

            val hourMins = HOUR_MIN_REGEX.findAll(sanitizedForDist)
                .map { m -> (m.groupValues[1].toIntOrNull() ?: 0) * 60 + (m.groupValues[2].toIntOrNull() ?: 0) }
                .toList()
            val mins = if (hourMins.isNotEmpty()) {
                hourMins
            } else {
                MIN_ONLY_REGEX.findAll(sanitizedForDist)
                    .mapNotNull { it.groupValues[1].toIntOrNull() }
                    .filter { it in 1..480 }
                    .toList()
            }

            val allDists = metersKm + kms
            if (allDists.isEmpty() || mins.isEmpty()) return null
            totalKm = if (allDists.size >= 2) allDists.take(2).sum() else allDists.first()
            totalMinutes = if (mins.size >= 2) mins.take(2).sum() else mins.first()
        }

        if (totalKm < 0.2 || totalMinutes < 1) return null

        // Extrai nota do passageiro sem confundir com R$4,94/km ou R$3,05
        val hintedRating = RATING_WITH_HINT_REGEX.find(joined)?.groupValues?.get(1)?.let { toDoubleBR(it) }
        val passengerRating = if (hintedRating != null && hintedRating in 3.0..5.0) {
            hintedRating
        } else {
            val sanitizedForRating = mergedNodes
                .filterNot { isExcludedMonetaryLine(it) || it.contains("R$") }
                .joinToString(" | ")
            RATING_REGEX.findAll(sanitizedForRating)
                .map { toDoubleBR(it.groupValues[1]) }
                .firstOrNull { it in 3.5..5.0 } ?: 0.0
        }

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
