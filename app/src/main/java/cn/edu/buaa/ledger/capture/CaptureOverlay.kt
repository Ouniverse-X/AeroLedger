package cn.edu.buaa.ledger.capture

import android.accessibilityservice.AccessibilityService
import android.graphics.Color
import android.graphics.PixelFormat
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.text.InputType
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.view.inputmethod.InputMethodManager
import android.widget.AdapterView
import android.widget.ArrayAdapter
import android.widget.Button
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Spinner
import android.widget.TextView
import androidx.compose.ui.graphics.toArgb
import androidx.core.graphics.ColorUtils
import cn.edu.buaa.ledger.LedgerRules
import cn.edu.buaa.ledger.R
import cn.edu.buaa.ledger.data.AppearanceSettings
import cn.edu.buaa.ledger.data.campusCategories
import cn.edu.buaa.ledger.ui.theme.ThemeColor
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter

/** Attached to the granted accessibility service, without a second floating icon or overlay permission. */
class CaptureOverlay(private val service: AccessibilityService,
    private val onRead: () -> Unit, private val onConfirm: (CaptureCandidate) -> Unit) {
    private val manager = service.getSystemService(WindowManager::class.java)
    private val handler = Handler(Looper.getMainLooper())
    private var tip: View? = null
    private var result: View? = null
    private var lastTip = ""
    private var lastTipAt = 0L
    private var priorityUntil = 0L
    private var appearance = AppearanceSettings("system", "blue")
    var candidateId: String? = null
        private set
    private val hideTip = Runnable { remove(tip); tip = null }
    private val hideResult = Runnable { dismissResult() }
    fun setAppearance(value: AppearanceSettings) { appearance = value }
    private fun dp(value: Int) = (value * service.resources.displayMetrics.density).toInt()
    private val accent get() = ThemeColor.fromKey(appearance.color)
    private val dark get() = appearance.mode == "dark" || appearance.mode == "system" &&
        service.resources.configuration.uiMode and android.content.res.Configuration.UI_MODE_NIGHT_MASK == android.content.res.Configuration.UI_MODE_NIGHT_YES
    private fun panel(): LinearLayout = LinearLayout(service).apply {
        orientation = LinearLayout.VERTICAL
        setPadding(dp(16), dp(12), dp(16), dp(12))
        background = GradientDrawable().apply {
            cornerRadius = dp(20).toFloat()
            setColor(ColorUtils.setAlphaComponent(if (dark) accent.darkContainer.toArgb() else accent.container.toArgb(), 222))
            setStroke(dp(1), ColorUtils.setAlphaComponent(accent.start.toArgb(), 100))
        }
        elevation = dp(7).toFloat()
    }
    private fun label(text: String, size: Float = 14f) = TextView(service).apply {
        this.text = text; textSize = size
        typeface = Typeface.create("sans-serif", Typeface.NORMAL)
        setTextColor(if (dark) accent.container.toArgb() else accent.end.toArgb())
        setPadding(0, dp(3), 0, dp(3))
    }
    private fun button(text: String, action: () -> Unit) = Button(service).apply {
        this.text = text; textSize = 14f; typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL); isAllCaps = false
        minWidth = 0; minimumWidth = 0; minHeight = dp(42); minimumHeight = dp(42)
        setPadding(dp(7), 0, dp(7), 0)
        background = GradientDrawable().apply { cornerRadius = dp(12).toFloat(); setColor(accent.start.toArgb()) }
        setTextColor(Color.WHITE); setOnClickListener { action() }
    }
    private fun attach(view: View, bottom: Int, focusable: Boolean = false, boundedHeight: Boolean = false): Boolean {
        val width = service.resources.displayMetrics.widthPixels - dp(32)
        val height = if (boundedHeight) minOf(service.resources.displayMetrics.heightPixels * 3 / 4, dp(620)) else WindowManager.LayoutParams.WRAP_CONTENT
        val flags = if (focusable) WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL else
            WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
        val params = WindowManager.LayoutParams(width, height,
            WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY,
            flags,
            PixelFormat.TRANSLUCENT).apply {
            gravity = Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL; y = dp(bottom)
            title = "航小账 · 账单识别反馈"
            softInputMode = if (focusable) WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE else WindowManager.LayoutParams.SOFT_INPUT_STATE_ALWAYS_HIDDEN
        }
        return runCatching { manager.addView(view, params); true }.getOrDefault(false)
    }
    private fun remove(view: View?) { if (view != null) runCatching { manager.removeViewImmediate(view) } }
    fun showTip(text: String, readAction: Boolean = false, force: Boolean = false) {
        if (!force && (result != null || SystemClock.elapsedRealtime() < priorityUntil)) return
        if (force) priorityUntil = SystemClock.elapsedRealtime() + 2000
        if (!force && text == lastTip && tip != null) return
        lastTip = text; lastTipAt = SystemClock.elapsedRealtime()
        handler.removeCallbacks(hideTip); remove(tip)
        val panel = panel().apply {
            addView(label(text))
            if (readAction) addView(button("重新读取此页", onRead))
        }
        if (attach(panel, 90)) { tip = panel; handler.postDelayed(hideTip, if (readAction) 6000 else 2400) }
    }
    fun showCandidate(candidate: CaptureCandidate) {
        handler.removeCallbacks(hideTip); hideTip.run(); dismissResult()
        val time = if (candidate.exactTime)
            Instant.ofEpochMilli(candidate.occurredAt).atZone(ZoneId.systemDefault()).format(DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm"))
        else candidate.recognizedDate?.let { "$it · 时间待补充" } ?: "交易时间待识别"
        val needsTimeCompletion = !candidate.exactTime
        val panel = panel().apply {
            addView(label(if (candidate.duplicateOf != null) "疑似重复 · 仍可入账" else "识别成功 · 核对后入账", 18f)
                .apply { setTypeface(typeface, Typeface.BOLD) })
            addView(label("${if (candidate.type == "income") "+" else "−"} ¥${LedgerRules.money(candidate.amountCents)}", 32f).apply { setTypeface(typeface, Typeface.BOLD) })
            addView(label(candidate.merchant.ifBlank { "商户待补充" }, 19f).apply { typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) })
            val category = campusCategories.firstOrNull { it.code == candidate.category }?.name.orEmpty()
            addView(label("$category · $time · ${candidate.platform}", 14f).apply { typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL) })
            val warning = when {
                candidate.duplicateOf != null -> "发现相似账目；仍可重复入账。"
                candidate.kind == "refund" -> "退款，请核对原支出与收支方向。"
                candidate.kind == "transfer" -> "转账、充值或还款，请核对是否实际收支。"
                !candidate.exactTime -> "未取得交易时间，请补齐后保存。"
                candidate.merchant.isBlank() -> "商户未识别，请补齐后保存。"
                else -> "这笔账单尚未入账。金额、日期或分类有误可点「修改」。"
            }
            addView(label(warning, 14f))
            addView(LinearLayout(service).apply {
                orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(8), 0, 0)
                fun addAction(text: String, action: () -> Unit) {
                    addView(button(text, action), LinearLayout.LayoutParams(0, dp(44), 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
                }
                addAction("取消") { dismissResult() }
                if (needsTimeCompletion) {
                    addAction("补全时间后入账") { showEditor(candidate) }
                } else {
                    addAction("修改") { showEditor(candidate) }
                    addAction(when {
                        candidate.duplicateOf != null -> "重复入账"
                        candidate.kind != "payment" -> "核对入账"
                        else -> "确认入账"
                    }) {
                        setBusy(true); onConfirm(candidate)
                    }
                }
            })
        }
        if (attach(panel, 32)) { result = panel; candidateId = candidate.id; handler.postDelayed(hideResult, 20_000) }
    }
    private fun editField(hint: String, value: String, inputType: Int, textSize: Float = 16f) = EditText(service).apply {
        setText(value); setHint(hint); this.textSize = textSize; this.inputType = inputType
        setSingleLine(true); setTextColor(if (dark) Color.WHITE else accent.end.toArgb())
        setHintTextColor(ColorUtils.setAlphaComponent(if (dark) Color.WHITE else accent.end.toArgb(), 120))
        setPadding(dp(12), dp(7), dp(12), dp(7))
        background = GradientDrawable().apply {
            cornerRadius = dp(11).toFloat()
            setColor(ColorUtils.setAlphaComponent(if (dark) Color.BLACK else Color.WHITE, if (dark) 65 else 180))
            setStroke(dp(1), ColorUtils.setAlphaComponent(accent.start.toArgb(), 90))
        }
    }
    private fun fieldRow(vararg views: View): LinearLayout = LinearLayout(service).apply {
        orientation = LinearLayout.HORIZONTAL
        views.forEach { addView(it, LinearLayout.LayoutParams(0, dp(48), 1f).apply { setMargins(dp(3), 0, dp(3), 0) }) }
    }
    private fun showEditor(candidate: CaptureCandidate) {
        dismissResult()
        val draft = candidate.draft()
        val root = ScrollView(service).apply { isFillViewport = false }
        val card = panel()
        root.addView(card, FrameLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT))
        card.addView(label("核对并修改账单", 18f).apply { setTypeface(typeface, Typeface.BOLD) })
        card.addView(label("修改金额、收支、商户、分类和时间；确认后直接入账。", 13f))

        card.addView(label("金额（元）"))
        val amount = editField("0.00", LedgerRules.money(candidate.amountCents), InputType.TYPE_CLASS_NUMBER or InputType.TYPE_NUMBER_FLAG_DECIMAL, 22f)
        card.addView(amount, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(54)))

        var selectedType = candidate.type
        var selectedCategory = candidate.category
        val categorySpinner = Spinner(service)
        var categories = campusCategories.filter { it.type == selectedType }
        fun updateCategories(preferred: String) {
            categories = campusCategories.filter { it.type == selectedType }
            if (categories.none { it.code == preferred }) selectedCategory = categories.first().code else selectedCategory = preferred
            categorySpinner.adapter = ArrayAdapter(service, android.R.layout.simple_spinner_item, categories.map { it.name }).also {
                it.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item)
            }
            categorySpinner.setSelection(categories.indexOfFirst { it.code == selectedCategory }.coerceAtLeast(0))
        }
        categorySpinner.onItemSelectedListener = object : AdapterView.OnItemSelectedListener {
            override fun onNothingSelected(parent: AdapterView<*>?) = Unit
            override fun onItemSelected(parent: AdapterView<*>?, view: View?, position: Int, id: Long) {
                categories.getOrNull(position)?.let { selectedCategory = it.code }
            }
        }
        updateCategories(candidate.category)

        lateinit var expenseChoice: TextView
        lateinit var incomeChoice: TextView
        fun paintTypeChoices() {
            listOf(expenseChoice to (selectedType == "expense"), incomeChoice to (selectedType == "income")).forEach { (view, selected) ->
                view.background = GradientDrawable().apply {
                    cornerRadius = dp(12).toFloat()
                    setColor(if (selected) accent.start.toArgb() else ColorUtils.setAlphaComponent(accent.start.toArgb(), 24))
                }
                view.setTextColor(if (selected) Color.WHITE else accent.end.toArgb())
            }
        }
        fun typeChoice(text: String, type: String) = TextView(service).apply {
            this.text = text; textSize = 15f; gravity = Gravity.CENTER
            setPadding(dp(10), dp(9), dp(10), dp(9))
            setOnClickListener {
                selectedType = type
                updateCategories("")
                paintTypeChoices()
            }
        }
        expenseChoice = typeChoice("支出", "expense")
        incomeChoice = typeChoice("收入", "income")
        paintTypeChoices()
        card.addView(label("收支类型"))
        card.addView(fieldRow(expenseChoice, incomeChoice), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)))

        card.addView(label("商户 / 备注"))
        val merchant = editField("补充商户或用途", candidate.merchant, InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_FLAG_CAP_SENTENCES)
        card.addView(merchant, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)))

        card.addView(label("分类"))
        card.addView(categorySpinner, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)))

        card.addView(label("交易日期与时间"))
        val date = editField("YYYY-MM-DD", draft.date, InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_DATE)
        val time = editField("HH:mm", draft.transactionTime, InputType.TYPE_CLASS_DATETIME or InputType.TYPE_DATETIME_VARIATION_TIME)
        card.addView(fieldRow(date, time), LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dp(48)))
        val error = label("", 13f).apply { setTextColor(if (dark) 0xFFFFB4AB.toInt() else 0xFFB3261E.toInt()) }
        card.addView(error)

        card.addView(LinearLayout(service).apply {
            orientation = LinearLayout.HORIZONTAL; setPadding(0, dp(9), 0, 0)
            addView(button("返回", { showCandidate(candidate) }), LinearLayout.LayoutParams(0, dp(46), 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
            addView(button("修改后入账") {
                val cents = try { LedgerRules.parseMoney(amount.text.toString()) } catch (_: IllegalArgumentException) {
                    error.text = service.getString(R.string.capture_invalid_amount); return@button
                }
                val day = try { LocalDate.parse(date.text.toString()).also { require(it.year in 1900..2100) } } catch (_: Exception) {
                    error.text = service.getString(R.string.capture_invalid_date); return@button
                }
                val clock = try { java.time.LocalTime.parse(time.text.toString()).also {
                    require(Regex("(?:[01][0-9]|2[0-3]):[0-5][0-9]").matches(time.text.toString()))
                } } catch (_: Exception) {
                    error.text = service.getString(R.string.capture_invalid_time); return@button
                }
                if (merchant.text.toString().trim().length > 200) { error.text = service.getString(R.string.capture_merchant_too_long); return@button }
                val zone = runCatching { ZoneId.of(draft.transactionZone) }.getOrDefault(ZoneId.systemDefault())
                val revised = candidate.copy(amountCents = cents, type = selectedType, category = selectedCategory,
                    merchant = merchant.text.toString().trim(), occurredAt = day.atTime(clock).atZone(zone).toInstant().toEpochMilli(), exactTime = true)
                setBusy(true); onConfirm(revised)
            }, LinearLayout.LayoutParams(0, dp(46), 1f).apply { setMargins(dp(3), 0, dp(3), 0) })
        })
        if (attach(root, 24, focusable = true, boundedHeight = true)) {
            result = root; candidateId = candidate.id; handler.postDelayed(hideResult, 60_000)
        }
    }
    fun setBusy(busy: Boolean) {
        fun apply(view: View) {
            if (view is Button) view.isEnabled = !busy
            if (view is EditText || view is Spinner) view.isEnabled = !busy
            if (view is android.view.ViewGroup) for (i in 0 until view.childCount) apply(view.getChildAt(i))
        }
        result?.let(::apply)
    }
    fun dismissResult() {
        handler.removeCallbacks(hideResult)
        result?.windowToken?.let { runCatching { service.getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(it, 0) } }
        remove(result); result = null; candidateId = null
    }
    fun hiddenForScreenshot(hidden: Boolean) {
        tip?.visibility = if (hidden) View.INVISIBLE else View.VISIBLE
        result?.visibility = if (hidden) View.INVISIBLE else View.VISIBLE
    }
    fun clear() { handler.removeCallbacksAndMessages(null); remove(tip); tip = null; lastTip = ""; priorityUntil = 0; dismissResult() }
}
