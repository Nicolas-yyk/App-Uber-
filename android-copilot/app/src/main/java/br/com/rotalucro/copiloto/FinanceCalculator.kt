package br.com.rotalucro.copiloto

import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

data class RideEntry(
    val id: String,
    val date: String, // yyyy-MM-dd
    val platform: String, // Uber, 99, inDrive, Particular
    val fare: Double,
    val distanceKm: Double,
    val durationMin: Int,
    val status: String, // completed | rejected
    val note: String = ""
)

data class ExpenseEntry(
    val id: String,
    val date: String, // yyyy-MM-dd
    val category: String, // Combustível, Manutenção, Lavagem, Alimentação, Aluguel, Seguro, Pedágio, Outro
    val amount: Double,
    val description: String = ""
)

data class ShiftEntry(
    val id: String,
    val date: String, // yyyy-MM-dd
    val platform: String,
    val totalKm: Double,
    val durationMin: Int,
    val notes: String = ""
)

enum class PeriodFilter {
    TODAY, WEEK, MONTH
}

data class DailyPoint(
    val label: String,
    val date: String,
    val netProfit: Double
)

data class FinanceSummary(
    val revenue: Double,
    val expenses: Double,
    val netProfit: Double,
    val totalKm: Double,
    val totalMinutes: Int,
    val completedRides: Int,
    val rejectedRides: Int,
    val avgPerKm: Double,
    val avgPerHour: Double,
    val goalProgressPercent: Int,
    val effectiveCostPerKm: Double,
    val dailySeries: List<DailyPoint>
)

object FinanceCalculator {
    private val DAY_LABEL_FMT = SimpleDateFormat("EEE", Locale("pt", "BR"))
    private val ISO_FMT = SimpleDateFormat("yyyy-MM-dd", Locale.US)

    fun todayIso(nowMs: Long = System.currentTimeMillis()): String = ISO_FMT.format(Date(nowMs))

    fun effectiveCostPerKm(
        prefs: CopilotPrefs,
        rides: List<RideEntry>,
        expenses: List<ExpenseEntry>,
        shifts: List<ShiftEntry>
    ): Double {
        if (prefs.costMode != "auto") return prefs.costPerKm.coerceAtLeast(0.0)
        val totalExp = expenses.sumOf { it.amount }
        val shiftKm = shifts.sumOf { it.totalKm }
        val rideKm = rides.filter { it.status == "completed" }.sumOf { it.distanceKm }
        val totalKm = if (shiftKm >= rideKm) shiftKm else rideKm
        return if (totalKm >= 1.0 && totalExp > 0.0) {
            (totalExp / totalKm).coerceIn(0.05, 15.0)
        } else {
            prefs.costPerKm.coerceAtLeast(0.0)
        }
    }

    private fun startDateIso(period: PeriodFilter, nowMs: Long): String {
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMs
            set(Calendar.HOUR_OF_DAY, 0)
            set(Calendar.MINUTE, 0)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
        }
        when (period) {
            PeriodFilter.TODAY -> {}
            PeriodFilter.WEEK -> cal.add(Calendar.DAY_OF_YEAR, -6)
            PeriodFilter.MONTH -> cal.set(Calendar.DAY_OF_MONTH, 1)
        }
        return ISO_FMT.format(cal.time)
    }

    fun summarize(
        period: PeriodFilter,
        prefs: CopilotPrefs,
        rides: List<RideEntry>,
        expenses: List<ExpenseEntry>,
        shifts: List<ShiftEntry>,
        nowMs: Long = System.currentTimeMillis()
    ): FinanceSummary {
        val startIso = startDateIso(period, nowMs)
        val pRides = rides.filter { it.date >= startIso }
        val pExpenses = expenses.filter { it.date >= startIso }
        val pShifts = shifts.filter { it.date >= startIso }

        val completed = pRides.filter { it.status == "completed" }
        val rejected = pRides.count { it.status == "rejected" }

        val revenue = completed.sumOf { it.fare }
        val expTotal = pExpenses.sumOf { it.amount }
        val netProfit = revenue - expTotal

        val rideKm = completed.sumOf { it.distanceKm }
        val shiftKm = pShifts.sumOf { it.totalKm }
        val totalKm = maxOf(rideKm, shiftKm)

        val rideMin = completed.sumOf { it.durationMin }
        val shiftMin = pShifts.sumOf { it.durationMin }
        val totalMin = maxOf(rideMin, shiftMin)

        val avgPerKm = if (totalKm > 0.0) revenue / totalKm else 0.0
        val avgPerHour = if (totalMin > 0) (revenue / totalMin) * 60.0 else 0.0

        val goalTarget = when (period) {
            PeriodFilter.TODAY -> prefs.dailyGoal.coerceAtLeast(1.0)
            PeriodFilter.WEEK -> (prefs.dailyGoal * 6.0).coerceAtLeast(1.0)
            PeriodFilter.MONTH -> (prefs.dailyGoal * 22.0).coerceAtLeast(1.0)
        }
        val goalPct = ((netProfit / goalTarget) * 100.0).toInt().coerceIn(0, 100)

        // Série dos últimos 7 dias para gráfico de barras
        val series = mutableListOf<DailyPoint>()
        val cal = Calendar.getInstance().apply {
            timeInMillis = nowMs
            add(Calendar.DAY_OF_YEAR, -6)
        }
        for (i in 0..6) {
            val dIso = ISO_FMT.format(cal.time)
            val label = DAY_LABEL_FMT.format(cal.time).replace(".", "").take(3).replaceFirstChar {
                it.uppercase(Locale("pt", "BR"))
            }
            val dayRev = rides.filter { it.date == dIso && it.status == "completed" }.sumOf { it.fare }
            val dayExp = expenses.filter { it.date == dIso }.sumOf { it.amount }
            series.add(DailyPoint(label = label, date = dIso, netProfit = dayRev - dayExp))
            cal.add(Calendar.DAY_OF_YEAR, 1)
        }

        return FinanceSummary(
            revenue = revenue,
            expenses = expTotal,
            netProfit = netProfit,
            totalKm = totalKm,
            totalMinutes = totalMin,
            completedRides = completed.size,
            rejectedRides = rejected,
            avgPerKm = avgPerKm,
            avgPerHour = avgPerHour,
            goalProgressPercent = goalPct,
            effectiveCostPerKm = effectiveCostPerKm(prefs, rides, expenses, shifts),
            dailySeries = series
        )
    }

    fun buildCsv(
        rides: List<RideEntry>,
        expenses: List<ExpenseEntry>,
        shifts: List<ShiftEntry>
    ): String {
        val sb = StringBuilder("Tipo,Data,App/Categoria,Descricao,Valor_BRL,Km,Minutos,Status\n")
        for (r in rides) {
            val desc = r.note.replace(",", " ")
            sb.append(
                String.format(
                    Locale.US,
                    "Corrida,%s,%s,%s,%.2f,%.1f,%d,%s\n",
                    r.date, r.platform, desc, r.fare, r.distanceKm, r.durationMin, r.status
                )
            )
        }
        for (e in expenses) {
            val desc = e.description.replace(",", " ")
            sb.append(
                String.format(
                    Locale.US,
                    "Despesa,%s,%s,%s,-%.2f,0,0,pago\n",
                    e.date, e.category, desc, e.amount
                )
            )
        }
        for (s in shifts) {
            val desc = s.notes.replace(",", " ")
            sb.append(
                String.format(
                    Locale.US,
                    "Turno,%s,%s,%s,0.00,%.1f,%d,registrado\n",
                    s.date, s.platform, desc, s.totalKm, s.durationMin
                )
            )
        }
        return sb.toString()
    }
}
