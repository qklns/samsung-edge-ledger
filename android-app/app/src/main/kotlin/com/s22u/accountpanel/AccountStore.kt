package com.s22u.accountpanel

import android.content.Context
import org.json.JSONArray
import org.json.JSONObject
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

data class LedgerEntry(
    val id: String,
    val createdAt: String,
    val type: String,
    val category: String,
    val note: String,
    val expression: String,
    val amount: Double
)

data class PanelSettings(
    val currency: String,
    val expenseCategories: List<String>,
    val incomeCategories: List<String>,
    val webhookUrl: String = "",
    val darkKeypad: Boolean = false
)

data class EdgeKeypadState(
    val expr: String,
    val type: String,
    val catIndex: Int,
    val status: String
)

object AccountStore {
    private const val PREFS_NAME = "s22u_account_panel_prefs"
    private const val KEY_TX_JSON = "tx_json"
    private const val KEY_SETTINGS_JSON = "settings_json"
    private const val KEY_SUMMARY_IN = "summary_in"
    private const val KEY_SUMMARY_OUT = "summary_out"
    private const val KEY_SUMMARY_NET = "summary_net"

    private const val KEY_EDGE_EXPR = "edge_expr"
    private const val KEY_EDGE_TYPE = "edge_type"
    private const val KEY_EDGE_CAT_IDX = "edge_cat_idx"
    private const val KEY_EDGE_STATUS = "edge_status"

    private val DEFAULT_EXPENSE = listOf("Food", "Transport", "Shopping", "Bills", "Health", "Other")
    private val DEFAULT_INCOME = listOf("Salary", "Freelance", "Sales", "Bonus", "Other")

    private fun prefs(context: Context) =
        context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)

    fun saveTransactionsJson(context: Context, json: String) {
        prefs(context).edit().putString(KEY_TX_JSON, json).apply()
    }

    fun loadTransactionsJson(context: Context): String {
        return prefs(context).getString(KEY_TX_JSON, "[]") ?: "[]"
    }

    fun saveSettingsJson(context: Context, json: String) {
        prefs(context).edit().putString(KEY_SETTINGS_JSON, json).apply()
    }

    fun loadSettingsJson(context: Context): String {
        return prefs(context).getString(KEY_SETTINGS_JSON, "") ?: ""
    }

    fun saveSummary(context: Context, income: String, expense: String, net: String) {
        prefs(context).edit()
            .putString(KEY_SUMMARY_IN, income)
            .putString(KEY_SUMMARY_OUT, expense)
            .putString(KEY_SUMMARY_NET, net)
            .apply()
    }

    fun loadPanelSettings(context: Context): PanelSettings {
        val raw = loadSettingsJson(context)
        if (raw.isBlank()) {
            return PanelSettings("฿", DEFAULT_EXPENSE, DEFAULT_INCOME, "", false)
        }
        return try {
            val obj = JSONObject(raw)
            val currency = obj.optString("currency", "฿").ifBlank { "฿" }
            val exp = jsonArrayToList(obj.optJSONArray("expenseCategories")).take(6).ifEmpty { DEFAULT_EXPENSE }
            val inc = jsonArrayToList(obj.optJSONArray("incomeCategories")).take(6).ifEmpty { DEFAULT_INCOME }
            val webhook = obj.optString("webhookUrl", "").trim()
            val darkKeypad = obj.optBoolean("darkKeypad", false)
            PanelSettings(currency, exp, inc, webhook, darkKeypad)
        } catch (_: Throwable) {
            PanelSettings("฿", DEFAULT_EXPENSE, DEFAULT_INCOME, "", false)
        }
    }

    private fun jsonArrayToList(arr: JSONArray?): List<String> {
        if (arr == null) return emptyList()
        val list = ArrayList<String>(arr.length())
        for (i in 0 until arr.length()) {
            val s = arr.optString(i, "").trim()
            if (s.isNotEmpty()) list.add(s)
        }
        return list
    }

    fun loadEdgeState(context: Context): EdgeKeypadState {
        val p = prefs(context)
        return EdgeKeypadState(
            expr = p.getString(KEY_EDGE_EXPR, "") ?: "",
            type = p.getString(KEY_EDGE_TYPE, "expense") ?: "expense",
            catIndex = p.getInt(KEY_EDGE_CAT_IDX, 0),
            status = p.getString(KEY_EDGE_STATUS, "") ?: ""
        )
    }

    fun saveEdgeState(context: Context, state: EdgeKeypadState) {
        prefs(context).edit()
            .putString(KEY_EDGE_EXPR, state.expr)
            .putString(KEY_EDGE_TYPE, state.type)
            .putInt(KEY_EDGE_CAT_IDX, state.catIndex)
            .putString(KEY_EDGE_STATUS, state.status)
            .apply()
    }

    fun loadEntries(context: Context): List<LedgerEntry> {
        val raw = loadTransactionsJson(context)
        return try {
            val arr = JSONArray(raw)
            val list = ArrayList<LedgerEntry>(arr.length())
            for (i in 0 until arr.length()) {
                val obj = arr.optJSONObject(i) ?: continue
                list.add(
                    LedgerEntry(
                        id = obj.optString("id", "$i"),
                        createdAt = obj.optString("createdAt", ""),
                        type = obj.optString("type", "expense"),
                        category = obj.optString("category", "Other"),
                        note = obj.optString("note", ""),
                        expression = obj.optString("expression", ""),
                        amount = obj.optDouble("amount", 0.0)
                    )
                )
            }
            list
        } catch (_: Throwable) {
            emptyList()
        }
    }

    fun addEntryFromEdge(
        context: Context,
        type: String,
        category: String,
        expression: String,
        amount: Double
    ): JSONObject {
        val isoFmt = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss.SSS'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val arr = try {
            JSONArray(loadTransactionsJson(context))
        } catch (_: Throwable) {
            JSONArray()
        }

        val entry = JSONObject().apply {
            put("id", "${System.currentTimeMillis()}-${UUID.randomUUID().toString().take(5)}")
            put("createdAt", isoFmt.format(Date()))
            put("type", type)
            put("category", category)
            put("note", "")
            put("expression", expression)
            put("amount", amount)
        }

        val updated = JSONArray().apply {
            put(entry)
            for (i in 0 until arr.length()) {
                put(arr.get(i))
            }
        }
        saveTransactionsJson(context, updated.toString())
        return entry
    }

    fun computeTodaySummary(context: Context): Triple<String, String, String> {
        val settings = loadPanelSettings(context)
        val entries = loadEntries(context)
        val localDay = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        val todayStr = localDay.format(Date())
        val isoParser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }

        var inc = 0.0
        var exp = 0.0
        for (e in entries) {
            val dayStr = try {
                val parsed = isoParser.parse(e.createdAt.take(19))
                if (parsed != null) localDay.format(parsed) else ""
            } catch (_: Throwable) {
                ""
            }
            if (dayStr == todayStr) {
                if (e.type == "income") inc += e.amount else exp += e.amount
            }
        }
        val inFmt = LedgerEvaluator.formatAmount(inc, settings.currency)
        val outFmt = LedgerEvaluator.formatAmount(exp, settings.currency)
        val netFmt = LedgerEvaluator.formatAmount(inc - exp, settings.currency)
        saveSummary(context, inFmt, outFmt, netFmt)
        return Triple(inFmt, outFmt, netFmt)
    }

    fun formatLocalTimeShort(iso: String): String {
        return try {
            val isoParser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val parsed = isoParser.parse(iso.take(19)) ?: return ""
            SimpleDateFormat("HH:mm", Locale.US).format(parsed)
        } catch (_: Throwable) {
            ""
        }
    }

    fun formatLocalDateShort(iso: String): String {
        return try {
            val isoParser = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss", Locale.US).apply {
                timeZone = TimeZone.getTimeZone("UTC")
            }
            val parsed = isoParser.parse(iso.take(19)) ?: return ""
            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(parsed)
        } catch (_: Throwable) {
            ""
        }
    }
}
