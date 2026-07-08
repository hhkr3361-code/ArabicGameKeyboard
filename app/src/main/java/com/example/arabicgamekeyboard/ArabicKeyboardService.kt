package com.example.arabicgamekeyboard

import android.content.Intent
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.StateListDrawable
import android.inputmethodservice.InputMethodService
import android.util.TypedValue
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.LinearLayout
import android.widget.TextView

class ArabicKeyboardService : InputMethodService() {

    // ---------- التصنيفات ----------
    private enum class Category(val label: String) {
        JAMAD(WordBank.JAMAD),
        WALAD(WordBank.WALAD),
        BINT(WordBank.BINT),
        DAWLA(WordBank.DAWLA),
        NABAT(WordBank.NABAT)
    }

    private var activeCategory: Category? = null
    private var decomposeActive: Boolean = false
    private var symbolsMode: Boolean = false

    private val categoryButtons = mutableMapOf<Category, Button>()
    private lateinit var decomposeButton: Button
    private lateinit var modeToggleButton: Button
    private lateinit var statusText: TextView

    // ترتيب الحروف مطابق تماماً لترتيب Gboard العربي القياسي:
    // الصف الأول: 11 حرف (بدون الدال)
    private val row1 = listOf("ض", "ص", "ث", "ق", "ف", "غ", "ع", "ه", "خ", "ح", "ج")
    // الصف الثاني: 11 حرف
    private val row2 = listOf("ش", "س", "ي", "ب", "ل", "ا", "ت", "ن", "م", "ك", "ط")
    // الصف الثالث: 10 أحرف + الدال في النهاية (زر الحذف يُضاف بعدها بنفس الصف)
    private val row3 = listOf("ذ", "ء", "ؤ", "ر", "ى", "ة", "و", "ز", "ظ", "د")

    // صف الأرقام والرموز، بشكل شبكة "كالكوليتر" مضغوطة (5 أعمدة) بدل الصفوف الطويلة
    private val numRow1 = listOf("(", ")", "1", "2", "3")
    private val numRow2 = listOf("+", "-", "4", "5", "6")
    private val numRow3 = listOf("/", "%", "7", "8", "9")

    // ألوان بأسلوب Gboard الوضع الداكن
    private val colorBg = "#121212"
    private val colorKey = "#2E2E31"
    private val colorKeyPressed = "#45454A"
    private val colorSpace = "#38383C"
    private val colorSpacePressed = "#4E4E54"
    private val colorAccentGreen = "#4CAF50"
    private val colorAccentGreenPressed = "#66BB6A"
    private val colorAccentOrange = "#FF9800"
    private val colorChip = "#232325"
    private val colorText = "#FFFFFF"
    private val colorTextDim = "#9E9E9E"

    // ---------- إعدادات حجم الكيبورد (تحكم دقيق ومستمر، وليس فئات) ----------
    // يُخزَّن ارتفاع المفتاح الأساسي بالـ dp مباشرة (رقم عشري كامل الدقة)
    private lateinit var prefs: SharedPreferences

    private fun keyHeightDp(): Float {
        val stored = prefs.getFloat(PREF_KEY_HEIGHT_DP, DEFAULT_KEY_HEIGHT_DP)
        return stored.coerceIn(MIN_KEY_HEIGHT_DP, MAX_KEY_HEIGHT_DP)
    }

    override fun onCreate() {
        super.onCreate()
        prefs = getSharedPreferences(PREFS_NAME, MODE_PRIVATE)
    }

    override fun onCreateInputView(): View = buildKeyboardView()

    override fun onStartInputView(info: EditorInfo?, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        // إعادة بناء الكيبورد كل مرة يفتح فيها، تحسباً لتغيّر إعداد الحجم من شاشة التطبيق
        setInputView(buildKeyboardView())
    }

    // ============================================================
    //  بناء الواجهة
    // ============================================================

    private fun buildKeyboardView(): View {
        val baseHeightDp = keyHeightDp()
        val root = LinearLayout(this)
        root.orientation = LinearLayout.VERTICAL
        root.setBackgroundColor(Color.parseColor(colorBg))
        root.setPadding(dp(2), dp(4), dp(2), dp(4))
        // نفرض اتجاه LTR على شبكة الكيبورد كلها حتى لا يعكس النظام ترتيب المفاتيح
        // تلقائياً بسبب لغة الجهاز العربية (RTL) - تماماً مثل ما تسوي لوحات المفاتيح
        // الحقيقية (Gboard وغيرها): شبكة المفاتيح ثابتة الاتجاه دائماً بغض النظر عن اللغة.
        root.layoutDirection = View.LAYOUT_DIRECTION_LTR

        // ارتفاع الشرائح فوق الكيبورد يتناسب مع حجم المفاتيح لكن أصغر نسبياً
        val chipHeightDp = (baseHeightDp * 0.72f).coerceIn(28f, 52f)
        // حجم الخط قريب من Gboard (٢٠sp تقريباً عند الحجم الافتراضي) ويتدرج مع المنزلق
        val letterTextSize = (baseHeightDp * 0.40f).coerceIn(14f, 24f)

        root.addView(buildTopRow(dpF(chipHeightDp)))
        root.addView(buildStatusLabel())

        val rowHeight = dpF(baseHeightDp)

        if (symbolsMode) {
            root.addView(buildKeyRow(numRow1, isLetters = false, rowHeight, letterTextSize, withBackspace = false, trailingSpacerWeight = 1.35f))
            root.addView(buildKeyRow(numRow2, isLetters = false, rowHeight, letterTextSize, withBackspace = false, trailingSpacerWeight = 1.35f))
            // زر الحذف بنهاية صف الأرقام الأخير، بنفس أسلوب صف الحروف
            root.addView(buildKeyRow(numRow3, isLetters = false, rowHeight, letterTextSize, withBackspace = true))
        } else {
            root.addView(buildKeyRow(row1, isLetters = true, rowHeight, letterTextSize, withBackspace = false))
            root.addView(buildKeyRow(row2, isLetters = true, rowHeight, letterTextSize, withBackspace = false))
            // زر الحذف يُدمج في نهاية صف الحروف الثالث تماماً كما في Gboard
            root.addView(buildKeyRow(row3, isLetters = true, rowHeight, letterTextSize, withBackspace = true))
        }

        if (symbolsMode) {
            // صف سفلي مضغوط خاص بوضع الأرقام، بنفس شكل لوحة الأرقام بالصورة المرجعية
            root.addView(buildNumericBottomRow(rowHeight, letterTextSize))
        } else {
            root.addView(buildBottomRow(rowHeight, letterTextSize))
        }

        updateButtonStyles()
        updateStatusLabel()
        return root
    }

    private fun buildTopRow(chipHeight: Int): View {
        val topRow = LinearLayout(this)
        topRow.orientation = LinearLayout.HORIZONTAL
        topRow.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )

        categoryButtons.clear()
        for (cat in Category.values()) {
            val b = makeChipButton(cat.label)
            b.setOnClickListener { onCategoryToggle(cat) }
            categoryButtons[cat] = b
            topRow.addView(b, chipParams(chipHeight))
        }

        decomposeButton = makeChipButton("تفكيك")
        decomposeButton.setOnClickListener {
            decomposeActive = !decomposeActive
            updateButtonStyles()
            updateStatusLabel()
        }
        topRow.addView(decomposeButton, chipParams(chipHeight))

        // زر إعدادات صغير لفتح شاشة التحكم الدقيق بحجم الكيبورد
        val settingsBtn = makeChipButton("⚙")
        settingsBtn.setOnClickListener { openSizeSettings() }
        topRow.addView(settingsBtn, chipParams(chipHeight, weight = 0.6f))

        return topRow
    }

    private fun openSizeSettings() {
        val intent = Intent(this, MainActivity::class.java)
        intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        intent.putExtra("open_size_settings", true)
        startActivity(intent)
    }

    private fun buildStatusLabel(): View {
        val tv = TextView(this)
        tv.setTextColor(Color.parseColor(colorTextDim))
        tv.textSize = 11f
        tv.gravity = Gravity.CENTER
        tv.setPadding(0, dp(2), 0, dp(4))
        statusText = tv
        return tv
    }

    private fun buildKeyRow(
        keys: List<String>,
        isLetters: Boolean,
        rowHeight: Int,
        textSize: Float,
        withBackspace: Boolean,
        trailingSpacerWeight: Float? = null
    ): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )
        for (k in keys) {
            val b = makeKeyButton(k, textSize)
            b.setOnClickListener {
                if (isLetters) handleLetterPress(k) else handleSymbolPress(k)
            }
            row.addView(b, weightedParams(height = rowHeight))
        }
        if (withBackspace) {
            val backspace = makeAccentKeyButton("⌫", textSize + 2f)
            backspace.setOnClickListener { handleBackspace() }
            backspace.setOnLongClickListener {
                currentInputConnection?.deleteSurroundingText(20, 0)
                true
            }
            // زر الحذف بنفس نسبة عرضه في Gboard (أعرض شوي من مفتاح الحرف العادي)
            row.addView(backspace, weightedParams(weight = 1.35f, height = rowHeight))
        } else if (trailingSpacerWeight != null) {
            // عمود سادس فاضٍ (بدون زر حذف) بنفس عرض عمود الحذف، عشان أعمدة الأرقام
            // تصطف عمودياً بشكل مطابق بين كل الصفوف، تماماً زي الصورة المرجعية.
            val spacer = View(this)
            spacer.background = null
            row.addView(spacer, weightedParams(weight = trailingSpacerWeight, height = rowHeight))
        }
        return row
    }

    private fun buildBottomRow(rowHeight: Int, textSize: Float): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )

        modeToggleButton = makeKeyButton(if (symbolsMode) "أ ب ت" else "123؟", textSize - 3f)
        modeToggleButton.setOnClickListener {
            symbolsMode = !symbolsMode
            setInputView(buildKeyboardView())
        }
        row.addView(modeToggleButton, weightedParams(weight = 1.2f, height = rowHeight))

        // زر الكرة الأرضية لتبديل لوحة المفاتيح - بنفس مكان زر الإيموجي بلوحة AOSP (الخانة الثانية)
        val globe = makeKeyButton("🌐", textSize)
        globe.setOnClickListener {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showInputMethodPicker()
        }
        row.addView(globe, weightedParams(weight = 0.9f, height = rowHeight))

        val comma = makeKeyButton("،", textSize)
        comma.setOnClickListener { commitRaw("،") }
        row.addView(comma, weightedParams(weight = 0.9f, height = rowHeight))

        val space = makeSpaceButton()
        space.setOnClickListener { commitRaw(" ") }
        space.setOnLongClickListener {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showInputMethodPicker()
            true
        }
        // زر المسافة أعرض بوضوح، بنفس نسبة Gboard تقريباً (قرابة 44% من عرض الصف)
        row.addView(space, weightedParams(weight = 3.8f, height = rowHeight))

        val period = makeKeyButton(".", textSize)
        period.setOnClickListener { commitRaw(".") }
        row.addView(period, weightedParams(weight = 0.9f, height = rowHeight))

        // زر الإرسال/الإدخال، بلون مميز وأيقونة سهم زي Gboard بالضبط
        val enter = makeAccentKeyButton("➤", textSize + 2f)
        enter.setOnClickListener { handleEnter() }
        row.addView(enter, weightedParams(weight = 1.2f, height = rowHeight))

        return row
    }

    /** صف سفلي مضغوط خاص بوضع الأرقام، بنفس شكل لوحة الأرقام بالصورة المرجعية (بدون مسافة عريضة) */
    private fun buildNumericBottomRow(rowHeight: Int, textSize: Float): View {
        val row = LinearLayout(this)
        row.orientation = LinearLayout.HORIZONTAL
        row.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT
        )

        modeToggleButton = makeKeyButton("أ ب ت", textSize - 3f)
        modeToggleButton.setOnClickListener {
            symbolsMode = !symbolsMode
            setInputView(buildKeyboardView())
        }
        row.addView(modeToggleButton, weightedParams(weight = 1.1f, height = rowHeight))

        val comma = makeKeyButton("،", textSize)
        comma.setOnClickListener { commitRaw("،") }
        row.addView(comma, weightedParams(weight = 1f, height = rowHeight))

        val asterisk = makeKeyButton("*", textSize)
        asterisk.setOnClickListener { commitRaw("*") }
        row.addView(asterisk, weightedParams(weight = 1f, height = rowHeight))

        val zero = makeKeyButton("0", textSize)
        zero.setOnClickListener { commitRaw("0") }
        row.addView(zero, weightedParams(weight = 1f, height = rowHeight))

        val period = makeKeyButton(".", textSize)
        period.setOnClickListener { commitRaw(".") }
        row.addView(period, weightedParams(weight = 1f, height = rowHeight))

        val enter2 = makeAccentKeyButton("➤", textSize + 2f)
        enter2.setOnClickListener { handleEnter() }
        row.addView(enter2, weightedParams(weight = 1.1f, height = rowHeight))

        return row
    }

    // ============================================================
    //  منطق اللعبة
    // ============================================================

    private fun onCategoryToggle(cat: Category) {
        activeCategory = if (activeCategory == cat) null else cat
        updateButtonStyles()
        updateStatusLabel()
    }

    private fun handleLetterPress(letter: String) {
        val ic = currentInputConnection ?: return

        val output: String = activeCategory?.let { cat ->
            WordBank.randomWord(cat.label, letter)
        } ?: letter

        val core = if (decomposeActive) {
            output.toCharArray().joinToString(" ")
        } else {
            output
        }

        val addTrailingSpace = activeCategory != null || decomposeActive
        val finalText = if (addTrailingSpace) "$core " else core

        ic.commitText(finalText, 1)
    }

    private fun handleSymbolPress(symbol: String) {
        commitRaw(symbol)
    }

    private fun commitRaw(text: String) {
        currentInputConnection?.commitText(text, 1)
    }

    private fun handleBackspace() {
        currentInputConnection?.deleteSurroundingText(1, 0)
    }

    private fun handleEnter() {
        val ic = currentInputConnection ?: return
        val ei = currentInputEditorInfo
        val action = ei?.imeOptions?.and(EditorInfo.IME_MASK_ACTION) ?: EditorInfo.IME_ACTION_NONE
        if (action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED) {
            ic.performEditorAction(action)
        } else {
            ic.commitText("\n", 1)
        }
    }

    // ============================================================
    //  الأنماط والألوان
    // ============================================================

    private fun updateButtonStyles() {
        for ((cat, btn) in categoryButtons) {
            setChipAppearance(btn, isOn = activeCategory == cat, onColor = colorAccentGreen)
        }
        setChipAppearance(decomposeButton, isOn = decomposeActive, onColor = colorAccentOrange)
    }

    private fun updateStatusLabel() {
        val parts = mutableListOf<String>()
        activeCategory?.let { parts.add("تخمين: ${it.label}") }
        if (decomposeActive) parts.add("تفكيك الحروف")
        statusText.text = if (parts.isEmpty()) "الوضع الطبيعي" else parts.joinToString("  •  ")
    }

    private fun setChipAppearance(btn: Button, isOn: Boolean, onColor: String) {
        val radius = (btn.height.takeIf { it > 0 } ?: dp(36)).toFloat() / 2f
        val bg = GradientDrawable()
        bg.cornerRadius = if (radius > 0) radius else dp(18).toFloat()
        if (isOn) {
            bg.setColor(Color.parseColor(onColor))
            btn.setTextColor(Color.BLACK)
        } else {
            bg.setColor(Color.parseColor(colorChip))
            btn.setTextColor(Color.parseColor(colorText))
        }
        btn.background = bg
    }

    // ============================================================
    //  أدوات مساعدة لبناء الأزرار (بأسلوب Gboard: حواف دائرية + تأثير ضغط)
    // ============================================================

    private fun makeChipButton(text: String): Button {
        val b = Button(this)
        b.text = text
        b.isAllCaps = false
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12.5f)
        b.setPadding(dp(2), 0, dp(2), 0)
        b.minWidth = 0
        b.minimumWidth = 0
        b.minHeight = 0
        b.minimumHeight = 0
        b.background = pillDrawable(colorChip)
        b.setTextColor(Color.parseColor(colorText))
        return b
    }

    private fun makeKeyButton(text: String, textSizeSp: Float): Button {
        val b = Button(this)
        b.text = text
        b.isAllCaps = false
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, textSizeSp)
        b.setTextColor(Color.parseColor(colorText))
        b.minWidth = 0
        b.minimumWidth = 0
        b.minHeight = 0
        b.minimumHeight = 0
        b.background = keyDrawable(colorKey, colorKeyPressed, dp(9).toFloat())
        b.elevation = 0f
        return b
    }

    private fun makeAccentKeyButton(text: String, textSizeSp: Float): Button {
        val b = makeKeyButton(text, textSizeSp)
        b.background = keyDrawable(colorAccentGreen, colorAccentGreenPressed, dp(9).toFloat())
        b.setTextColor(Color.BLACK)
        return b
    }

    private fun makeSpaceButton(): Button {
        val b = Button(this)
        b.text = "العربية"
        b.isAllCaps = false
        b.setTextSize(TypedValue.COMPLEX_UNIT_SP, 12f)
        b.setTextColor(Color.parseColor(colorTextDim))
        b.minWidth = 0
        b.minimumWidth = 0
        b.minHeight = 0
        b.minimumHeight = 0
        b.background = keyDrawable(colorSpace, colorSpacePressed, dp(9).toFloat())
        return b
    }

    /** خلفية مفتاح عادية بحواف دائرية مع لون مختلف عند الضغط (زي Gboard تماماً) */
    private fun keyDrawable(normal: String, pressed: String, radius: Float): StateListDrawable {
        val normalDrawable = GradientDrawable().apply {
            cornerRadius = radius
            setColor(Color.parseColor(normal))
        }
        val pressedDrawable = GradientDrawable().apply {
            cornerRadius = radius
            setColor(Color.parseColor(pressed))
        }
        val states = StateListDrawable()
        states.addState(intArrayOf(android.R.attr.state_pressed), pressedDrawable)
        states.addState(intArrayOf(), normalDrawable)
        return states
    }

    /** خلفية شريحة بيضاوية (pill) للأزرار الصغيرة فوق الكيبورد */
    private fun pillDrawable(normal: String): StateListDrawable {
        val normalDrawable = GradientDrawable().apply {
            cornerRadius = dp(999).toFloat()
            setColor(Color.parseColor(normal))
        }
        val pressedDrawable = GradientDrawable().apply {
            cornerRadius = dp(999).toFloat()
            setColor(Color.parseColor(colorKeyPressed))
        }
        val states = StateListDrawable()
        states.addState(intArrayOf(android.R.attr.state_pressed), pressedDrawable)
        states.addState(intArrayOf(), normalDrawable)
        return states
    }

    private fun weightedParams(weight: Float = 1f, height: Int = dp(40)): LinearLayout.LayoutParams {
        val p = LinearLayout.LayoutParams(0, height, weight)
        val m = dpF(1.5f) // هامش 1.5dp على كل جانب = فاصل ~3dp بين مفتاحين متجاورين
        p.setMargins(m, m, m, m)
        return p
    }

    private fun chipParams(height: Int, weight: Float = 1f): LinearLayout.LayoutParams {
        val p = LinearLayout.LayoutParams(0, height, weight)
        val m = dpF(1.5f)
        p.setMargins(m, m, m, m)
        return p
    }

    private fun dp(value: Int): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value.toFloat(), resources.displayMetrics).toInt()

    private fun dpF(value: Float): Int =
        TypedValue.applyDimension(TypedValue.COMPLEX_UNIT_DIP, value, resources.displayMetrics).toInt()

    companion object {
        const val PREFS_NAME = "kb_settings"
        const val PREF_KEY_HEIGHT_DP = "key_height_dp"
        const val DEFAULT_KEY_HEIGHT_DP = 50f
        const val MIN_KEY_HEIGHT_DP = 32f
        const val MAX_KEY_HEIGHT_DP = 76f
    }
}
