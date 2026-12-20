package br.com.rotalucro.copiloto

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject

object LocalDataStore {
    private const val FILE = "rotalucro_ledger"
    private const val KEY_RIDES = "rides_json"
    private const val KEY_EXPENSES = "expenses_json"
    private const val KEY_SHIFTS = "shifts_json"

    fun loadRides(context: Context): MutableList<RideEntry> {
        val raw = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY_RIDES, "[]")
        val out = mutableListOf<RideEntry>()
        val arr = try { JSONArray(raw) } catch (_: Exception) { JSONArray() }
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(
                RideEntry(
                    id = o.optString("id"),
                    date = o.optString("date"),
                    platform = o.optString("platform", "Uber"),
                    fare = o.optDouble("fare", 0.0),
                    distanceKm = o.optDouble("distanceKm", 0.0),
                    durationMin = o.optInt("durationMin", 0),
                    status = o.optString("status", "completed"),
                    note = o.optString("note", "")
                )
            )
        }
        return out
    }

    fun addRide(context: Context, ride: RideEntry) {
        val list = loadRides(context)
        list.add(0, ride)
        saveRides(context, list)
    }

    fun deleteRide(context: Context, id: String) {
        saveRides(context, loadRides(context).filterNot { it.id == id })
    }

    private fun saveRides(context: Context, list: List<RideEntry>) {
        val arr = JSONArray()
        for (r in list.take(500)) {
            arr.put(
                JSONObject()
                    .put("id", r.id)
                    .put("date", r.date)
                    .put("platform", r.platform)
                    .put("fare", r.fare)
                    .put("distanceKm", r.distanceKm)
                    .put("durationMin", r.durationMin)
                    .put("status", r.status)
                    .put("note", r.note)
            )
        }
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString(KEY_RIDES, arr.toString())
            .apply()
    }

    fun loadExpenses(context: Context): MutableList<ExpenseEntry> {
        val raw = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY_EXPENSES, "[]")
        val out = mutableListOf<ExpenseEntry>()
        val arr = try { JSONArray(raw) } catch (_: Exception) { JSONArray() }
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(
                ExpenseEntry(
                    id = o.optString("id"),
                    date = o.optString("date"),
                    category = o.optString("category", "Combustível"),
                    amount = o.optDouble("amount", 0.0),
                    description = o.optString("description", "")
                )
            )
        }
        return out
    }

    fun addExpense(context: Context, expense: ExpenseEntry) {
        val list = loadExpenses(context)
        list.add(0, expense)
        saveExpenses(context, list)
    }

    fun deleteExpense(context: Context, id: String) {
        saveExpenses(context, loadExpenses(context).filterNot { it.id == id })
    }

    private fun saveExpenses(context: Context, list: List<ExpenseEntry>) {
        val arr = JSONArray()
        for (e in list.take(500)) {
            arr.put(
                JSONObject()
                    .put("id", e.id)
                    .put("date", e.date)
                    .put("category", e.category)
                    .put("amount", e.amount)
                    .put("description", e.description)
            )
        }
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString(KEY_EXPENSES, arr.toString())
            .apply()
    }

    fun loadShifts(context: Context): MutableList<ShiftEntry> {
        val raw = context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString(KEY_SHIFTS, "[]")
        val out = mutableListOf<ShiftEntry>()
        val arr = try { JSONArray(raw) } catch (_: Exception) { JSONArray() }
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            out.add(
                ShiftEntry(
                    id = o.optString("id"),
                    date = o.optString("date"),
                    platform = o.optString("platform", "Uber / 99"),
                    totalKm = o.optDouble("totalKm", 0.0),
                    durationMin = o.optInt("durationMin", 0),
                    notes = o.optString("notes", "")
                )
            )
        }
        return out
    }

    fun addShift(context: Context, shift: ShiftEntry) {
        val list = loadShifts(context)
        list.add(0, shift)
        saveShifts(context, list)
    }

    fun deleteShift(context: Context, id: String) {
        saveShifts(context, loadShifts(context).filterNot { it.id == id })
    }

    private fun saveShifts(context: Context, list: List<ShiftEntry>) {
        val arr = JSONArray()
        for (s in list.take(300)) {
            arr.put(
                JSONObject()
                    .put("id", s.id)
                    .put("date", s.date)
                    .put("platform", s.platform)
                    .put("totalKm", s.totalKm)
                    .put("durationMin", s.durationMin)
                    .put("notes", s.notes)
            )
        }
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit()
            .putString(KEY_SHIFTS, arr.toString())
            .apply()
    }
}
