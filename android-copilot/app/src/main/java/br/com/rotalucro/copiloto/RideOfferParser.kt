package br.com.rotalucro.copiloto

import java.io.Serializable
import java.util.Locale
import kotlin.math.abs
import kotlin.math.floor
import kotlin.math.round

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
    val signature: String,
    val legsDetected: Int = 1,
    val rateVerified: Boolean = false
) : Serializable {
    fun compactDuration(): String {
        val h = totalMinutes / 60
        val m = totalMinutes % 60
        return String.format(Locale.US, "%dh%02dm", h, m)
    }

    fun qualityScore(): Int {
        var score = 0
        if (rateVerified) score += 4
        if (legsDetected >= 2) score += 3
        if (passengerRating > 0.0) score += 2
        val speedKmh = (totalKm / totalMinutes.coerceAtLeast(1)) * 60.0
        if (speedKmh in 6.0..95.0) score += 1
        return score
    }

    fun isSameRideAs(other: EvaluatedOffer): Boolean {
        return platform == other.platform && abs(fare - other.fare) < 0.01
    }

    fun shouldUpgradeOver(previous: EvaluatedOffer): Boolean {
        if (signature == previous.signature) return false
        if (!isSameRideAs(previous)) return true
        val newScore = qualityScore()
        val oldScore = previous.qualityScore()
        if (newScore != oldScore) return newScore > oldScore
        if (legsDetected != previous.legsDetected) return legsDetected > previous.legsDetected
        val newSpeed = (totalKm / totalMinutes.coerceAtLeast(1)) * 60.0
        val realistic = newSpeed in 6.0..95.0
        return realistic && totalKm >= previous.totalKm + 0.05 && totalMinutes >= previous.totalMinutes
    }
}

object RideOfferParser {
    private val NON_BREAKING_SPACE = Regex("""[\u00A0\u202F]""")
    // Aceita valores com ou sem centavos ("R$ 10", "R$ 6,7", "R$ 23,40", "R$ 1.234,56")
    private val FARE_REGEX = Regex("""R\$\s*([0-9]{1,3}(?:\.[0-9]{3})*,[0-9]{2}|[0-9]{1,4}(?:[.,][0-9]{1,2})?)""")
    // Botão exato do inDrive: "Aceitar por R$ 10"
    private val INDRIVE_ACCEPT_REGEX = Regex("""aceitar\s+por\s+R\$\s*([0-9]{1,4}(?:[.,][0-9]{1,2})?)""", RegexOption.IGNORE_CASE)
    // Ex: "3 min (427 m)", "7 min (2,2 km)", "10 min | (3,4 km)", "14 min • 6.0 km", "5 min . 1.2 km", "5 min 1.2 km"
    private val MIN_DIST_REGEX = Regex(
        """(\d{1,3})\s*(?:m[il1]n(?:u[tl]os?|utos?|s)?)\s*(?:(?:\|\s*)?[\(\-–—·•●▪‣\*.,°+]\s*(?:\|\s*)?|\s+)(\d{1,4}(?:[.,]\d{1,2})?)\s*(?:\|\s*)?(km|m)\b""",
        RegexOption.IGNORE_CASE
    )
    // Ex: "1 h 05 min" ou "1h05m"
    private val HOUR_MIN_REGEX = Regex("""(\d{1,2})\s*h\s*(\d{1,2})\s*(?:min|m)\b""", RegexOption.IGNORE_CASE)
    private val KM_ONLY_REGEX = Regex("""(\d{1,3}(?:[.,]\d{1,2})?)\s*km\b""", RegexOption.IGNORE_CASE)
    // Metros entre parênteses, com ~, ou soltos em pin do mapa ("~940 m", "574 m", "(427 m)", "574 metros")
    private val METERS_ANY_REGEX = Regex("""(?<![a-zA-Z0-9])~?\s*(\d{2,4})\s*(?:m|metros?)(?![a-zA-Z])""", RegexOption.IGNORE_CASE)
    private val METERS_STRICT_REGEX = Regex("""\(\s*(\d{2,4})\s*m\s*\)|(\d{2,4})\s*metros?\b""", RegexOption.IGNORE_CASE)
    private val MIN_ONLY_REGEX = Regex("""(\d{1,3})\s*(?:m[il1]n(?:u[tl]os?|utos?|s)?)\b""", RegexOption.IGNORE_CASE)
    // Faixas de mapa de calor na Uber ("1-4 min", "1-2 min", "1-3 min") — não são tempo de viagem
    private val HEATMAP_RANGE_REGEX = Regex("""\b\d{1,2}\s*[-–]\s*\d{1,2}\s*min(?:utos?)?\b""", RegexOption.IGNORE_CASE)
    private val RATE_PER_UNIT_REGEX = Regex("""R\$\s*([0-9]{1,4}(?:[.,][0-9]{1,2})?)\s*(?:/\s*|por\s+)(km|h|hora|min)\b""", RegexOption.IGNORE_CASE)
    private val RATING_WITH_HINT_REGEX = Regex(
        """(?:★|⭐|nota)?\s*([345][.,]\d{2})\s*(?:[·•\-*]\s*\+?\d+\s*(?:corrida|viagem)|\(\s*\d+\s*\))""",
        RegexOption.IGNORE_CASE
    )
    private val RATING_REGEX = Regex("""(?<![\d.,])([345][.,]\d{2})(?![\d.,])""")
    // Normalizações conservadoras de OCR (ex: "RS 16,10" -> "R$ 16,10", "R$ 16 ,10" -> "R$ 16,10")
    private val OCR_RS_REGEX = Regex("""(?<![A-Za-z0-9])RS\s*(?=\d)""")
    private val OCR_FARE_SPACE_REGEX = Regex("""R\$\s*(\d{1,4})\s*([.,])\s*(\d{1,2})\b""")
    private val OCR_KM_SPACE_REGEX = Regex("""(\d{1,3})\s*([.,])\s*(\d{1,2})\s*km\b""", RegexOption.IGNORE_CASE)
    private val MISSION_LINE_REGEX = Regex("""(?:adicionais\s+ao\s+concluir|a\s+mais\s+por\s+\d+\s+viage|finaliza[çc]\w*\s+\d+\s+solicit|por\s+\d+\s+viage)""", RegexOption.IGNORE_CASE)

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

    private fun normalize(text: String): String {
        val noNbsp = NON_BREAKING_SPACE.replace(text, " ").trim()
        val fixedRs = OCR_RS_REGEX.replace(noNbsp) { "R$ " }
        val fixedFare = OCR_FARE_SPACE_REGEX.replace(fixedRs) { m ->
            "R$ ${m.groupValues[1]}${m.groupValues[2]}${m.groupValues[3]}"
        }
        return OCR_KM_SPACE_REGEX.replace(fixedFare) { m ->
            "${m.groupValues[1]}${m.groupValues[2]}${m.groupValues[3]} km"
        }
    }

    private fun repairDroppedDecimalKm(distKm: Double, minutes: Int, rawDistStr: String = ""): Double {
        if (rawDistStr.contains('.') || rawDistStr.contains(',')) return distKm
        if (distKm < 10.0 || distKm != floor(distKm) || minutes !in 1..45) return distKm
        val speedKmh = (distKm / minutes) * 60.0
        val fixedKm = distKm / 10.0
        val fixedSpeed = (fixedKm / minutes) * 60.0
        return if (speedKmh > 130.0 && fixedSpeed in 6.0..110.0) fixedKm else distKm
    }

    fun isOwnOverlayLine(text: String): Boolean {
        val tLow = text.lowercase(PT_BR)
        return tLow.contains("r$/km") ||
            tLow.contains("r$/hora") ||
            tLow.contains("r$/min") ||
            tLow.contains("líq.") ||
            tLow.contains("liq.") ||
            tLow.contains("rotalucro")
    }

    fun buildSmartSample(texts: List<String>, maxItems: Int = 14): String {
        if (texts.isEmpty()) return ""
        val relevant = mutableListOf<String>()
        val other = mutableListOf<String>()
        for (raw in texts) {
            val t = NON_BREAKING_SPACE.replace(raw, " ").trim()
            if (t.isEmpty() || isOwnOverlayLine(t)) continue
            val tl = t.lowercase(PT_BR)
            val isKey = tl.contains("r$") ||
                tl.contains("rs ") ||
                tl.contains("km") ||
                tl.contains("min") ||
                tl.contains("est.") ||
                tl.contains("aceitar") ||
                tl.contains("tenho interesse") ||
                tl.contains("corrida") ||
                tl.contains("viagem")
            if (isKey) {
                if (t !in relevant && relevant.size < 11) relevant.add(t)
            } else if (t !in other && other.size < 6) {
                other.add(t)
            }
        }
        val combined = (relevant + other).take(maxItems)
        return combined.joinToString(" | ")
    }

    private fun isBonusOnlyMonetaryLine(text: String): Boolean {
        val tLow = text.lowercase(PT_BR)
        return tLow.contains("espera") ||
            tLow.contains("tarifa base") ||
            tLow.contains("dinâmica incl") ||
            tLow.contains("dinamica incl") ||
            tLow.contains("recompensa combinada") ||
            tLow.contains("bônus incl") ||
            tLow.contains("bonus incl") ||
            tLow.contains("incl.") ||
            tLow.contains("off de desconto") ||
            tLow.contains("a mais por") ||
            tLow.contains("missão") ||
            tLow.contains("missao") ||
            MISSION_LINE_REGEX.containsMatchIn(text)
    }

    private fun extractFaresFromNode(text: String): List<Double> {
        val sanitizedText = RATE_PER_UNIT_REGEX.replace(text, " ")
        val rawMatches = FARE_REGEX.findAll(sanitizedText)
            .map { toDoubleBR(it.groupValues[1]) }
            .toList()
        if (rawMatches.isEmpty()) return emptyList()
        // Só ignora linha de bônus/tarifa base/espera quando ela contém apenas 1 valor monetário;
        // se Uber/99 agruparem o card inteiro em um único nó (ex: contentDescription), mantém todos
        // os valores para que maxOrNull() selecione a tarifa principal.
        if (rawMatches.size == 1 && isBonusOnlyMonetaryLine(text)) {
            return emptyList()
        }
        return rawMatches.filter { it in 4.0..2000.0 }
    }

    private fun deduplicateDistances(values: List<Double>): List<Double> {
        val unique = mutableListOf<Double>()
        for (v in values) {
            if (unique.none { abs(it - v) <= 0.03 }) {
                unique.add(v)
            }
        }
        return unique
    }

    fun platformLabel(packageName: String): String {
        val p = packageName.lowercase(PT_BR)
        return when (packageName) {
            "com.app99.driver",
            "com.taxis99.driver",
            "com.didi.brazil.driver",
            "com.didiglobal.driver",
            "com.didi.global.driver" -> "99"
            "sinet.startup.inDriver" -> "inDrive"
            "com.ubercab.driver" -> "Uber"
            else -> when {
                p.contains("99") || p.contains("didi") -> "99"
                p.contains("indriver") -> "inDrive"
                else -> "Uber"
            }
        }
    }

    fun evaluate(
        platform: String,
        fare: Double,
        totalKm: Double,
        totalMinutes: Int,
        passengerRating: Double,
        prefs: CopilotPrefs,
        legsDetected: Int = 1,
        rateVerified: Boolean = false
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
            signature = sig,
            legsDetected = legsDetected,
            rateVerified = rateVerified
        )
    }

    fun parse(
        nodeTexts: List<String>,
        packageName: String,
        prefs: CopilotPrefs,
        isOcr: Boolean = false
    ): EvaluatedOffer? {
        if (nodeTexts.isEmpty()) return null
        val cleanedNodes = nodeTexts
            .map { normalize(it) }
            .filter { it.isNotEmpty() && !isOwnOverlayLine(it) }
        if (cleanedNodes.isEmpty()) return null

        // Junta nós quebrados como ["R$", "10"], ["R$", "24", ",20"], ["R$", "24", ",", "20"] ou ["R$24", ",20"]
        val mergedNodes = mutableListOf<String>()
        var idx = 0
        while (idx < cleanedNodes.size) {
            val cur = cleanedNodes[idx]
            val next = cleanedNodes.getOrNull(idx + 1)
            val next2 = cleanedNodes.getOrNull(idx + 2)
            val next3 = cleanedNodes.getOrNull(idx + 3)
            if (cur == "R$" && next != null && next.all { it.isDigit() } && next2 != null && next2.matches(Regex("""[.,]\d{1,2}"""))) {
                mergedNodes.add("R$ $next$next2")
                idx += 3
            } else if (cur == "R$" && next != null && next.all { it.isDigit() } && (next2 == "," || next2 == ".") && next3 != null && next3.matches(Regex("""\d{1,2}"""))) {
                mergedNodes.add("R$ $next$next2$next3")
                idx += 4
            } else if (cur.matches(Regex("""R\$\s*\d{1,4}""")) && next != null && next.matches(Regex("""[.,]\d{1,2}"""))) {
                mergedNodes.add("$cur$next")
                idx += 2
            } else if (cur == "R$" && next != null) {
                mergedNodes.add("R$ $next")
                idx += 2
            } else if (cur.endsWith("R$") && next != null) {
                mergedNodes.add("$cur $next")
                idx += 2
            } else {
                mergedNodes.add(cur)
                idx++
            }
        }

        val platform = platformLabel(packageName)
        val joined = mergedNodes.joinToString(" | ")
        val lower = joined.lowercase(PT_BR)
        val isInDrive = platform == "inDrive" || lower.contains("aceitar por r$") || lower.contains("ofereça sua tarifa")

        // Remove faixas do mapa de calor ("1-4 min", "1-2 min") para não confundir mapa offline com oferta
        val lowerNoHeatmap = HEATMAP_RANGE_REGEX.replace(lower, " ")
        val isPromoOnlyScreen = (
            lowerNoHeatmap.contains("99pay") ||
                lowerNoHeatmap.contains("parcele seu boleto") ||
                lowerNoHeatmap.contains("off de desconto") ||
                lowerNoHeatmap.contains("99 abastece")
            ) && !(
            lowerNoHeatmap.contains("min (") ||
                lowerNoHeatmap.contains("min •") ||
                lowerNoHeatmap.contains("minutos") ||
                lowerNoHeatmap.contains("aceitar por r$") ||
                lowerNoHeatmap.contains("tenho interesse")
            )
        if (isPromoOnlyScreen) return null

        val hasOfferHint = lowerNoHeatmap.contains("r$") && (
            lowerNoHeatmap.contains("km") ||
                lowerNoHeatmap.contains("min") ||
                MIN_ONLY_REGEX.containsMatchIn(lowerNoHeatmap) ||
                METERS_ANY_REGEX.containsMatchIn(lowerNoHeatmap)
            )
        if (!hasOfferHint) return null

        // 1. Extrai valor principal da corrida
        val mainFare: Double = if (isInDrive) {
            val acceptMatch = INDRIVE_ACCEPT_REGEX.find(joined)
            val fromAccept = acceptMatch?.groupValues?.get(1)?.let { toDoubleBR(it) }
            if (fromAccept != null && fromAccept in 4.0..2000.0) {
                fromAccept
            } else {
                // Ignora botões de contraproposta após "Ofereça sua tarifa" (R$ 11, R$ 12, R$ 13...)
                val cutoff = mergedNodes.indexOfFirst {
                    it.lowercase(PT_BR).contains("ofereça sua tarifa") || it.lowercase(PT_BR).contains("ofereca sua tarifa")
                }
                val candidateNodes = if (cutoff > 0) mergedNodes.take(cutoff) else mergedNodes
                val fares = mutableListOf<Double>()
                for (text in candidateNodes) {
                    fares.addAll(extractFaresFromNode(text))
                }
                fares.firstOrNull() ?: return null
            }
        } else {
            val fares = mutableListOf<Double>()
            for (i in mergedNodes.indices) {
                val text = mergedNodes[i]
                // Ignora linha de valor isolada imediatamente após "Missão" ou antes de "a mais por / viagens"
                val prevLow = mergedNodes.getOrNull(i - 1)?.lowercase(PT_BR) ?: ""
                val nextLow = mergedNodes.getOrNull(i + 1)?.lowercase(PT_BR) ?: ""
                val adjacentMission = (prevLow == "missão" || prevLow == "missao") ||
                    nextLow.startsWith("a mais por") ||
                    nextLow.startsWith("adicionais ao concluir")
                if (adjacentMission && extractFaresFromNode(text).size == 1 && !text.contains("km", ignoreCase = true)) {
                    continue
                }
                fares.addAll(extractFaresFromNode(text))
            }
            fares.maxOrNull() ?: return null
        }

        // Captura eventual taxa exibida pelo próprio app ("Est. de R$1,19/km", "R$1,84/km", "R$ 6,7/km")
        val shownRatePerKm = RATE_PER_UNIT_REGEX.findAll(joined)
            .firstOrNull { it.groupValues[2].lowercase(PT_BR) == "km" }
            ?.groupValues?.get(1)
            ?.let { toDoubleBR(it) }
            ?.takeIf { it in 0.3..40.0 }

        val impliedKmFromRate = if (shownRatePerKm != null) {
            (mainFare / shownRatePerKm).takeIf { it in 0.2..300.0 }
        } else {
            null
        }

        // Remove valores R$/km e faixas de mapa de calor antes de procurar distâncias/tempos
        val sanitizedForDist = HEATMAP_RANGE_REGEX.replace(RATE_PER_UNIT_REGEX.replace(joined, " "), " ")

        // 2. Extrai distância e tempo
        val combinedMatches = MIN_DIST_REGEX.findAll(sanitizedForDist).toList()
        var totalMinutes = 0
        var totalKm = 0.0
        var legsDetected = 0
        val segKms = mutableListOf<Double>()

        if (combinedMatches.isNotEmpty()) {
            for (m in combinedMatches.take(2)) {
                val segMin = m.groupValues[1].toIntOrNull() ?: 0
                val rawDistStr = m.groupValues[2]
                val rawDist = toDoubleBR(rawDistStr)
                val unit = m.groupValues[3].lowercase(PT_BR)
                val precededByHour = sanitizedForDist
                    .substring(0, m.range.first)
                    .trimEnd()
                    .endsWith("h", ignoreCase = true)
                val segKmRaw = if (unit == "m") {
                    if (rawDist < 50.0) continue
                    rawDist / 1000.0
                } else if (precededByHour) {
                    rawDist
                } else {
                    repairDroppedDecimalKm(rawDist, segMin, rawDistStr)
                }
                totalMinutes += segMin
                segKms.add(segKmRaw)
                legsDetected++
            }
            // Se só 1 trecho casou em MIN_DIST_REGEX, procura um segundo trecho solto fora do trecho já casado
            if (legsDetected == 1 && combinedMatches.size == 1) {
                val remainder = sanitizedForDist.removeRange(combinedMatches[0].range)
                val extraKmMatch = KM_ONLY_REGEX.find(remainder)
                val extraKmStr = extraKmMatch?.groupValues?.get(1) ?: ""
                val extraKm = extraKmStr.takeIf { it.isNotEmpty() }?.let { toDoubleBR(it) }
                    ?.takeIf { it in 0.2..300.0 }
                val extraMin = MIN_ONLY_REGEX.find(remainder)
                    ?.groupValues?.get(1)?.toIntOrNull()
                    ?.takeIf { it in 1..240 }
                if (extraKm != null && extraMin != null) {
                    val fixedExtraKm = repairDroppedDecimalKm(extraKm, extraMin, extraKmStr)
                    segKms.add(fixedExtraKm)
                    totalMinutes += extraMin
                    legsDetected = 2
                }
            }
            totalKm = segKms.sum()

            val extraHours = HOUR_MIN_REGEX.findAll(sanitizedForDist)
                .sumOf { it.groupValues[1].toIntOrNull() ?: 0 }
            if (extraHours > 0) {
                totalMinutes += extraHours * 60
            }
        } else {
            val kms = KM_ONLY_REGEX.findAll(sanitizedForDist)
                .map { toDoubleBR(it.groupValues[1]) }
                .filter { it in 0.2..500.0 }
                .toList()

            val metersKm = if (isInDrive) {
                METERS_ANY_REGEX.findAll(sanitizedForDist)
                    .mapNotNull { it.groupValues[1].toDoubleOrNull()?.div(1000.0) }
                    .filter { it in 0.05..4.99 }
                    .toList()
            } else {
                METERS_STRICT_REGEX.findAll(sanitizedForDist)
                    .mapNotNull { m ->
                        val raw = m.groupValues[1].ifEmpty { m.groupValues[2] }
                        raw.toDoubleOrNull()?.div(1000.0)
                    }
                    .filter { it in 0.05..2.5 }
                    .toList()
            }

            // Deduplica distâncias repetidas (ex: pin "940 m" + cabeçalho "~940 m" no inDrive)
            val uniqueDists = deduplicateDistances(metersKm + kms)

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

            // Corrige ponto decimal perdido no OCR quando há distâncias inteiras + tempos correspondentes
            val repairedDists = uniqueDists.take(2).mapIndexed { i, d ->
                val pairedMin = mins.getOrNull(i) ?: mins.firstOrNull() ?: 0
                if (isOcr && pairedMin > 0) repairDroppedDecimalKm(d, pairedMin) else d
            }
            segKms.addAll(repairedDists)

            totalKm = when {
                repairedDists.size >= 2 -> repairedDists.sum()
                isInDrive && impliedKmFromRate != null -> {
                    val single = repairedDists.firstOrNull() ?: 0.0
                    maxOf(single, impliedKmFromRate)
                }
                repairedDists.isNotEmpty() -> repairedDists.first()
                impliedKmFromRate != null -> impliedKmFromRate
                else -> return null
            }

            if (mins.isEmpty()) {
                if (isInDrive && totalKm >= 0.2) {
                    totalMinutes = kotlin.math.ceil(totalKm * 2.5).toInt().coerceIn(2, 120)
                } else {
                    return null
                }
            } else {
                totalMinutes = if (mins.size >= 2) {
                    mins.take(2).sum()
                } else {
                    val singleMin = mins.first()
                    // No inDrive às vezes só aparece o tempo da viagem (ex: 2 min) e a busca está em ~940 m
                    if (isInDrive && repairedDists.size >= 2) {
                        val pickupKm = repairedDists.first()
                        val estPickupMin = kotlin.math.ceil(pickupKm * 2.2).toInt().coerceIn(1, 20)
                        singleMin + estPickupMin
                    } else {
                        singleMin
                    }
                }
            }
            legsDetected = minOf(repairedDists.size, maxOf(mins.size, if (isInDrive) repairedDists.size else 0))
                .coerceAtLeast(1)
        }

        // 2b. Validação cruzada com a taxa "Est. de R$ X,XX/km" exibida pela própria Uber/99
        if (impliedKmFromRate != null && !isInDrive) {
            val relDiff = abs(totalKm - impliedKmFromRate) / impliedKmFromRate
            if (relDiff > 0.12 && segKms.isNotEmpty()) {
                // Tenta reparar algum segmento inteiro que perdeu o ponto decimal no OCR (ex: "7.0" -> "70")
                for (i in segKms.indices) {
                    val d = segKms[i]
                    if (d >= 10.0 && d == floor(d)) {
                        val candidateSum = totalKm - d + (d / 10.0)
                        if (abs(candidateSum - impliedKmFromRate) / impliedKmFromRate <= 0.10) {
                            totalKm = candidateSum
                            break
                        }
                    }
                }
            }
            val postDiff = abs(totalKm - impliedKmFromRate) / impliedKmFromRate
            if (legsDetected == 1 && totalKm < impliedKmFromRate * 0.90 && postDiff <= 0.45) {
                // OCR perdeu a distância da 1ª perna (ex: leu só 7.2 km em vez de 8.4 km), usa a distância real implicada
                totalKm = round(impliedKmFromRate * 10.0) / 10.0
            }
        }

        if (totalKm < 0.2 || totalMinutes < 1) return null

        // 2c. Filtros anti-frame corrompido do OCR (animação de fechamento/fade-out na Uber/99)
        if (isOcr && !isInDrive) {
            val avgSpeedKmh = (totalKm / totalMinutes) * 60.0
            // Ex: 8.4 km em 5 min = 100.8 km/h (OCR leu 2 distâncias mas perdeu o tempo de viagem de 16 min)
            if (totalKm >= 3.0 && avgSpeedKmh > 95.0) {
                return null
            }
            // Ex: fade-out leu "R$ 19,00" com "Est. de R$1,68/km" e 8.4 km (divergência de 35% -> tarifa borrada)
            if (shownRatePerKm != null && legsDetected >= 2) {
                val actualRate = mainFare / totalKm
                val rateError = abs(actualRate - shownRatePerKm) / shownRatePerKm
                if (rateError > 0.30) {
                    return null
                }
            }
        }

        val rateVerified = shownRatePerKm != null &&
            abs((mainFare / totalKm) - shownRatePerKm) / shownRatePerKm <= 0.10

        // 3. Extrai nota do passageiro sem confundir com R$/km ou tarifa
        val hintedRating = RATING_WITH_HINT_REGEX.find(joined)?.groupValues?.get(1)?.let { toDoubleBR(it) }
        val passengerRating = if (hintedRating != null && hintedRating in 3.0..5.0) {
            hintedRating
        } else {
            val sanitizedForRating = mergedNodes
                .filterNot { isBonusOnlyMonetaryLine(it) || it.contains("R$") }
                .joinToString(" | ")
            RATING_REGEX.findAll(sanitizedForRating)
                .map { toDoubleBR(it.groupValues[1]) }
                .firstOrNull { it in 3.5..5.0 } ?: 0.0
        }

        return evaluate(
            platform = platform,
            fare = mainFare,
            totalKm = totalKm,
            totalMinutes = totalMinutes,
            passengerRating = passengerRating,
            prefs = prefs,
            legsDetected = legsDetected.coerceAtLeast(1),
            rateVerified = rateVerified
        )
    }
}
