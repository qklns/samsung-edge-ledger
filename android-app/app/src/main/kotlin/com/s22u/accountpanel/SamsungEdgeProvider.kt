package com.s22u.accountpanel

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipboardManager
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import android.widget.Toast

class SamsungEdgeProvider : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        Log.d(TAG, "onReceive action=$action")

        when (action) {
            ACTION_KEY -> handleKey(context, intent.getStringExtra(EXTRA_KEY) ?: "")
            ACTION_CLEAR -> updateState(context) { it.copy(expr = "", status = "") }
            ACTION_BACK -> updateState(context) {
                it.copy(expr = if (it.expr.isNotEmpty()) it.expr.dropLast(1) else "", status = "")
            }
            ACTION_TYPE -> {
                val targetType = intent.getStringExtra(EXTRA_TYPE) ?: "expense"
                updateState(context) { it.copy(type = targetType, catIndex = 0, status = "") }
            }
            ACTION_CAT_SELECT -> {
                val idx = intent.getIntExtra(EXTRA_CAT_INDEX, 0)
                updateState(context) { it.copy(catIndex = idx.coerceIn(0, 5), status = "") }
            }
            ACTION_EVAL -> {
                val state = AccountStore.loadEdgeState(context)
                val settings = AccountStore.loadPanelSettings(context)
                val valNum = LedgerEvaluator.evaluate(state.expr)
                if (valNum != null) {
                    AccountStore.saveEdgeState(
                        context,
                        state.copy(
                            expr = LedgerEvaluator.formatPlainNumber(valNum),
                            status = "= ${LedgerEvaluator.formatAmount(valNum, settings.currency)}"
                        )
                    )
                } else if (state.expr.isNotEmpty()) {
                    AccountStore.saveEdgeState(context, state.copy(status = "Check math"))
                }
            }
            ACTION_SAVE -> {
                val entryJson = handleSave(context)
                val settings = AccountStore.loadPanelSettings(context)
                if (entryJson != null && settings.webhookUrl.isNotBlank()) {
                    val pending = goAsync()
                    val appCtx = context.applicationContext
                    Thread {
                        try {
                            val res = SheetUploader.postJson(settings.webhookUrl, entryJson)
                            val cur = AccountStore.loadEdgeState(appCtx)
                            val updatedStatus = if (res.ok) {
                                "${cur.status} · Sheet ✓"
                            } else {
                                "${cur.status} · Sync!"
                            }
                            AccountStore.saveEdgeState(appCtx, cur.copy(status = updatedStatus))
                            refreshAll(appCtx)
                        } finally {
                            pending.finish()
                        }
                    }.start()
                }
            }
            ACTION_COPY_ROW -> {
                val idx = intent.getIntExtra(EXTRA_ROW_INDEX, -1)
                val entries = AccountStore.loadEntries(context)
                if (idx in entries.indices) {
                    val e = entries[idx]
                    val dateStr = AccountStore.formatLocalDateShort(e.createdAt)
                    val tsv = "$dateStr\t${e.type}\t${e.category}\t${e.note}\t${LedgerEvaluator.formatPlainNumber(e.amount)}"
                    val cm = context.getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
                    cm.setPrimaryClip(ClipData.newPlainText("Account Panel", tsv))
                    Toast.makeText(context, "Copied entry for Sheets", Toast.LENGTH_SHORT).show()
                }
            }
        }

        val cocktailIds = intent.getIntArrayExtra("cocktailIds")
            ?: intent.getIntArrayExtra("com.samsung.android.cocktail.extra.COCKTAIL_IDS")
            ?: intent.getIntExtra("cocktailId", -1).takeIf { it > 0 }?.let { intArrayOf(it) }

        if (cocktailIds != null && cocktailIds.isNotEmpty()) {
            updatePanels(context, cocktailIds)
        } else {
            refreshAll(context)
        }
    }

    private fun updateState(context: Context, transform: (EdgeKeypadState) -> EdgeKeypadState) {
        val cur = AccountStore.loadEdgeState(context)
        AccountStore.saveEdgeState(context, transform(cur))
    }

    private fun handleKey(context: Context, key: String) {
        if (key.isEmpty()) return
        val operators = setOf("+", "-", "×", "÷")
        updateState(context) { cur ->
            var expr = cur.expr
            if (key in operators) {
                if (expr.isEmpty()) {
                    if (key == "-") expr = "-"
                    return@updateState cur.copy(expr = expr, status = "")
                }
                val last = expr.last().toString()
                if (last in operators) {
                    expr = expr.dropLast(1) + key
                    return@updateState cur.copy(expr = expr, status = "")
                }
            }
            if (expr.length < 24) {
                expr += key
            }
            cur.copy(expr = expr, status = "")
        }
    }

    private fun handleSave(context: Context): String? {
        val state = AccountStore.loadEdgeState(context)
        val settings = AccountStore.loadPanelSettings(context)
        val valNum = LedgerEvaluator.evaluate(state.expr)
        if (valNum == null || valNum <= 0.0) {
            AccountStore.saveEdgeState(context, state.copy(status = "Enter > 0"))
            return null
        }
        val cats = if (state.type == "income") settings.incomeCategories else settings.expenseCategories
        val cat = if (cats.isEmpty()) "Other" else cats[state.catIndex % cats.size]

        val entry = AccountStore.addEntryFromEdge(
            context = context,
            type = state.type,
            category = cat,
            expression = state.expr,
            amount = valNum
        )

        val sign = if (state.type == "income") "+" else "-"
        val savedLabel = "$sign${LedgerEvaluator.formatAmount(valNum, settings.currency)} ✓"
        AccountStore.saveEdgeState(
            context,
            state.copy(expr = "", status = savedLabel)
        )
        return entry.toString()
    }

    companion object {
        private const val TAG = "AccountPanelEdge"
        private const val ACTION_KEY = "com.s22u.accountpanel.EDGE_KEY"
        private const val ACTION_CLEAR = "com.s22u.accountpanel.EDGE_CLEAR"
        private const val ACTION_BACK = "com.s22u.accountpanel.EDGE_BACK"
        private const val ACTION_TYPE = "com.s22u.accountpanel.EDGE_TYPE"
        private const val ACTION_CAT_SELECT = "com.s22u.accountpanel.EDGE_CAT_SELECT"
        private const val ACTION_EVAL = "com.s22u.accountpanel.EDGE_EVAL"
        private const val ACTION_SAVE = "com.s22u.accountpanel.EDGE_SAVE"
        private const val ACTION_COPY_ROW = "com.s22u.accountpanel.EDGE_COPY_ROW"

        private const val EXTRA_KEY = "key"
        private const val EXTRA_TYPE = "type"
        private const val EXTRA_CAT_INDEX = "cat_index"
        private const val EXTRA_ROW_INDEX = "row_index"

        private val MANAGER_CLASSES = listOf(
            "com.samsung.android.cocktailbar.SemCocktailBarManager",
            "com.samsung.android.cocktailbar.CocktailBarManager",
            "com.samsung.android.sdk.look.cocktailbar.SlookCocktailManager"
        )

        private fun resolveManager(context: Context): Pair<Class<*>, Any>? {
            for (name in MANAGER_CLASSES) {
                try {
                    val cls = Class.forName(name)
                    val getInstance = cls.getMethod("getInstance", Context::class.java)
                    val mgr = getInstance.invoke(null, context.applicationContext)
                    if (mgr != null) return cls to mgr
                } catch (_: Throwable) {
                }
            }
            return null
        }

        fun refreshAll(context: Context) {
            try {
                val (cls, mgr) = resolveManager(context) ?: return
                val component = ComponentName(context, SamsungEdgeProvider::class.java)
                val getIds = cls.methods.firstOrNull {
                    it.name == "getCocktailIds" &&
                        it.parameterTypes.size == 1 &&
                        it.parameterTypes[0] == ComponentName::class.java
                } ?: return
                val ids = getIds.invoke(mgr, component) as? IntArray ?: return
                if (ids.isNotEmpty()) {
                    updatePanels(context, ids, cls, mgr)
                }
            } catch (t: Throwable) {
                Log.e(TAG, "refreshAll failed", t)
            }
        }

        private fun broadcastIntent(
            context: Context,
            requestCode: Int,
            action: String,
            configure: (Intent) -> Unit = {}
        ): PendingIntent {
            val intent = Intent(context, SamsungEdgeProvider::class.java).apply {
                this.action = action
                configure(this)
            }
            return PendingIntent.getBroadcast(
                context,
                requestCode,
                intent,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
        }

        private fun buildContentViews(context: Context): RemoteViews {
            val state = AccountStore.loadEdgeState(context)
            val settings = AccountStore.loadPanelSettings(context)
            val dark = settings.darkKeypad
            val isIncome = state.type == "income"
            val cats = (if (isIncome) settings.incomeCategories else settings.expenseCategories).take(6)
            val activeIdx = if (cats.isEmpty()) 0 else state.catIndex % cats.size

            val preview = when {
                state.status.isNotEmpty() -> state.status
                state.expr.isNotEmpty() -> {
                    val v = LedgerEvaluator.evaluate(state.expr)
                    if (v != null) "= ${LedgerEvaluator.formatAmount(v, settings.currency)}" else "..."
                }
                else -> ""
            }

            val cardBg = if (dark) R.drawable.edge_card_bg_dark else R.drawable.edge_card_bg
            val keyBg = if (dark) R.drawable.edge_key_bg_dark else R.drawable.edge_key_bg
            val pillOffBg = if (dark) R.drawable.edge_pill_off_dark else R.drawable.edge_pill_off
            val catOffBg = if (dark) R.drawable.edge_cat_off_dark else R.drawable.edge_cat_off_light
            val pillOffText = if (dark) Color.parseColor("#9CA3AF") else Color.parseColor("#4B5563")
            val catOffText = if (dark) Color.parseColor("#E5E7EB") else Color.parseColor("#374151")
            val digitColor = if (dark) Color.parseColor("#F3F4F6") else Color.parseColor("#374151")
            val mutedDigitColor = if (dark) Color.parseColor("#9CA3AF") else Color.parseColor("#6B7280")
            val opColor = if (dark) Color.parseColor("#93C5FD") else Color.parseColor("#6082E4")
            val gridDividerColor = if (dark) Color.parseColor("#181B24") else Color.parseColor("#D1D5DB")
            val exprColor = if (dark) Color.parseColor("#F9FAFB") else Color.parseColor("#1F2937")
            val previewColor = if (dark) Color.parseColor("#93C5FD") else Color.parseColor("#4B6DD1")

            return RemoteViews(context.packageName, R.layout.edge_panel_layout).apply {
                setInt(R.id.panel_root, "setBackgroundResource", cardBg)

                setTextViewText(R.id.tv_expr, state.expr.ifEmpty { "0" })
                setTextColor(R.id.tv_expr, exprColor)
                setTextViewText(R.id.tv_preview, preview)
                setTextColor(R.id.tv_preview, previewColor)

                setInt(
                    R.id.btn_type_out,
                    "setBackgroundResource",
                    if (!isIncome) R.drawable.edge_pill_expense else pillOffBg
                )
                setTextColor(R.id.btn_type_out, if (!isIncome) Color.WHITE else pillOffText)

                setInt(
                    R.id.btn_type_in,
                    "setBackgroundResource",
                    if (isIncome) R.drawable.edge_pill_income else pillOffBg
                )
                setTextColor(R.id.btn_type_in, if (isIncome) Color.WHITE else pillOffText)

                // All categories (up to 6) in 3x2 grid
                val catViews = listOf(R.id.cat_0, R.id.cat_1, R.id.cat_2, R.id.cat_3, R.id.cat_4, R.id.cat_5)
                setViewVisibility(R.id.cat_row_3, if (cats.size > 4) View.VISIBLE else View.GONE)
                catViews.forEachIndexed { idx, viewId ->
                    if (idx < cats.size) {
                        val selected = idx == activeIdx
                        setViewVisibility(viewId, View.VISIBLE)
                        setTextViewText(viewId, cats[idx])
                        setInt(viewId, "setBackgroundResource", if (selected) R.drawable.edge_cat_pill else catOffBg)
                        setTextColor(viewId, if (selected) Color.WHITE else catOffText)
                        setOnClickPendingIntent(
                            viewId,
                            broadcastIntent(context, 1500 + idx, ACTION_CAT_SELECT) {
                                it.putExtra(EXTRA_CAT_INDEX, idx)
                            }
                        )
                    } else {
                        setViewVisibility(viewId, View.INVISIBLE)
                    }
                }

                val gridRows = listOf(
                    R.id.grid_row_1, R.id.grid_row_2, R.id.grid_row_3,
                    R.id.grid_row_4, R.id.grid_row_5, R.id.grid_row_6
                )
                for (rowId in gridRows) {
                    setInt(rowId, "setBackgroundColor", gridDividerColor)
                }

                setOnClickPendingIntent(
                    R.id.btn_type_out,
                    broadcastIntent(context, 1001, ACTION_TYPE) { it.putExtra(EXTRA_TYPE, "expense") }
                )
                setOnClickPendingIntent(
                    R.id.btn_type_in,
                    broadcastIntent(context, 1002, ACTION_TYPE) { it.putExtra(EXTRA_TYPE, "income") }
                )
                setOnClickPendingIntent(R.id.btn_clear, broadcastIntent(context, 1004, ACTION_CLEAR))
                setOnClickPendingIntent(R.id.btn_back, broadcastIntent(context, 1005, ACTION_BACK))
                setOnClickPendingIntent(R.id.btn_eval, broadcastIntent(context, 1006, ACTION_EVAL))
                setOnClickPendingIntent(R.id.btn_save, broadcastIntent(context, 1007, ACTION_SAVE))

                val keyBindings = listOf(
                    Triple(R.id.key_0, "0", digitColor),
                    Triple(R.id.key_1, "1", digitColor),
                    Triple(R.id.key_2, "2", digitColor),
                    Triple(R.id.key_3, "3", digitColor),
                    Triple(R.id.key_4, "4", digitColor),
                    Triple(R.id.key_5, "5", digitColor),
                    Triple(R.id.key_6, "6", digitColor),
                    Triple(R.id.key_7, "7", digitColor),
                    Triple(R.id.key_8, "8", digitColor),
                    Triple(R.id.key_9, "9", digitColor),
                    Triple(R.id.key_00, "00", mutedDigitColor),
                    Triple(R.id.key_dot, ".", digitColor),
                    Triple(R.id.key_plus, "+", opColor),
                    Triple(R.id.key_minus, "-", opColor),
                    Triple(R.id.key_mul, "×", opColor),
                    Triple(R.id.key_div, "÷", opColor),
                    Triple(R.id.key_lparen, "(", opColor),
                    Triple(R.id.key_rparen, ")", opColor)
                )
                keyBindings.forEachIndexed { idx, (viewId, keyVal, textColor) ->
                    setInt(viewId, "setBackgroundResource", keyBg)
                    setTextColor(viewId, textColor)
                    setOnClickPendingIntent(
                        viewId,
                        broadcastIntent(context, 2000 + idx, ACTION_KEY) { it.putExtra(EXTRA_KEY, keyVal) }
                    )
                }
            }
        }

        private fun buildHelpViews(context: Context): RemoteViews {
            val (inStr, outStr, netStr) = AccountStore.computeTodaySummary(context)
            val settings = AccountStore.loadPanelSettings(context)
            val entries = AccountStore.loadEntries(context).take(6)

            val rowIds = listOf(
                Triple(R.id.row_0, R.id.row_0_meta, R.id.row_0_amt) to R.id.row_0_copy,
                Triple(R.id.row_1, R.id.row_1_meta, R.id.row_1_amt) to R.id.row_1_copy,
                Triple(R.id.row_2, R.id.row_2_meta, R.id.row_2_amt) to R.id.row_2_copy,
                Triple(R.id.row_3, R.id.row_3_meta, R.id.row_3_amt) to R.id.row_3_copy,
                Triple(R.id.row_4, R.id.row_4_meta, R.id.row_4_amt) to R.id.row_4_copy,
                Triple(R.id.row_5, R.id.row_5_meta, R.id.row_5_amt) to R.id.row_5_copy
            )

            return RemoteViews(context.packageName, R.layout.edge_help_layout).apply {
                setTextViewText(R.id.help_in, "+$inStr")
                setTextViewText(R.id.help_out, "-$outStr")
                setTextViewText(R.id.help_net, netStr)
                setViewVisibility(R.id.help_empty, if (entries.isEmpty()) View.VISIBLE else View.GONE)

                rowIds.forEachIndexed { idx, (ids, copyId) ->
                    val (rowContainer, metaId, amtId) = ids
                    if (idx < entries.size) {
                        val e = entries[idx]
                        val t = AccountStore.formatLocalTimeShort(e.createdAt)
                        val noteSuffix = if (e.note.isNotBlank()) " · ${e.note}" else ""
                        val meta = "${e.category}$noteSuffix" + if (t.isNotEmpty()) " ($t)" else ""
                        val sign = if (e.type == "income") "+" else "-"
                        val amtText = "$sign${LedgerEvaluator.formatAmount(e.amount, settings.currency)}"

                        setViewVisibility(rowContainer, View.VISIBLE)
                        setTextViewText(metaId, meta)
                        setTextViewText(amtId, amtText)
                        setTextColor(
                            amtId,
                            Color.parseColor(if (e.type == "income") "#34D399" else "#FB7185")
                        )
                        setOnClickPendingIntent(
                            copyId,
                            broadcastIntent(context, 3000 + idx, ACTION_COPY_ROW) {
                                it.putExtra(EXTRA_ROW_INDEX, idx)
                            }
                        )
                    } else {
                        setViewVisibility(rowContainer, View.GONE)
                    }
                }

                val openAppIntent = Intent(context, MainActivity::class.java).apply {
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                }
                val openPending = PendingIntent.getActivity(
                    context,
                    4001,
                    openAppIntent,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                setOnClickPendingIntent(R.id.help_btn_settings, openPending)
            }
        }

        private fun updatePanels(
            context: Context,
            cocktailIds: IntArray,
            cachedClass: Class<*>? = null,
            cachedManager: Any? = null
        ) {
            try {
                val (cls, mgr) = if (cachedClass != null && cachedManager != null) {
                    cachedClass to cachedManager
                } else {
                    resolveManager(context) ?: return
                }

                val contentView = buildContentViews(context)
                val helpView = buildHelpViews(context)

                val m5 = cls.methods.firstOrNull { m ->
                    m.name == "updateCocktail" &&
                        m.parameterTypes.size == 5 &&
                        m.parameterTypes[0] == Int::class.javaPrimitiveType &&
                        m.parameterTypes[1] == Int::class.javaPrimitiveType &&
                        m.parameterTypes[2] == Int::class.javaPrimitiveType &&
                        m.parameterTypes[3] == RemoteViews::class.java &&
                        m.parameterTypes[4] == RemoteViews::class.java
                }
                val m2 = cls.methods.firstOrNull { m ->
                    m.name == "updateCocktail" &&
                        m.parameterTypes.size == 2 &&
                        m.parameterTypes[0] == Int::class.javaPrimitiveType &&
                        m.parameterTypes[1] == RemoteViews::class.java
                }

                for (id in cocktailIds) {
                    when {
                        m5 != null -> m5.invoke(mgr, id, 1, 1, contentView, helpView)
                        m2 != null -> m2.invoke(mgr, id, contentView)
                    }
                }
            } catch (t: Throwable) {
                Log.e(TAG, "updatePanels failed", t)
            }
        }
    }
}
