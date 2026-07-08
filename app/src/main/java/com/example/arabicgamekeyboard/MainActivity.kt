package com.example.arabicgamekeyboard

import android.content.Intent
import android.content.SharedPreferences
import android.os.Bundle
import android.provider.Settings
import android.view.inputmethod.InputMethodManager
import android.widget.Button
import android.widget.SeekBar
import android.widget.TextView
import androidx.appcompat.app.AppCompatActivity
import kotlin.math.roundToInt

class MainActivity : AppCompatActivity() {

    private lateinit var prefs: SharedPreferences

    // نطاق الحجم الفعلي (dp) - نفس النطاق المستخدم داخل خدمة الكيبورد
    private val minDp = ArabicKeyboardService.MIN_KEY_HEIGHT_DP
    private val maxDp = ArabicKeyboardService.MAX_KEY_HEIGHT_DP
    private val seekMax = 440 // دقة 0.1dp لكل خطوة تقريباً على كامل المدى

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContentView(R.layout.activity_main)

        prefs = getSharedPreferences(
            ArabicKeyboardService.PREFS_NAME,
            MODE_PRIVATE
        )

        findViewById<Button>(R.id.btnEnable).setOnClickListener {
            startActivity(Intent(Settings.ACTION_INPUT_METHOD_SETTINGS))
        }

        findViewById<Button>(R.id.btnSwitch).setOnClickListener {
            val imm = getSystemService(INPUT_METHOD_SERVICE) as InputMethodManager
            imm.showInputMethodPicker()
        }

        val sizeSeekBar = findViewById<SeekBar>(R.id.sizeSeekBar)
        val sizeValueLabel = findViewById<TextView>(R.id.sizeValueLabel)
        sizeSeekBar.max = seekMax

        val currentDp = prefs.getFloat(
            ArabicKeyboardService.PREF_KEY_HEIGHT_DP,
            ArabicKeyboardService.DEFAULT_KEY_HEIGHT_DP
        ).coerceIn(minDp, maxDp)

        sizeSeekBar.progress = dpToProgress(currentDp)
        sizeValueLabel.text = formatDp(currentDp)

        sizeSeekBar.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                val dpValue = progressToDp(progress)
                sizeValueLabel.text = formatDp(dpValue)
                // نحفظ فوراً مع كل حركة، عشان التحكم يكون فعلي ومباشر
                prefs.edit()
                    .putFloat(ArabicKeyboardService.PREF_KEY_HEIGHT_DP, dpValue)
                    .apply()
            }

            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })
    }

    private fun progressToDp(progress: Int): Float {
        val ratio = progress.toFloat() / seekMax.toFloat()
        return minDp + ratio * (maxDp - minDp)
    }

    private fun dpToProgress(dp: Float): Int {
        val ratio = (dp - minDp) / (maxDp - minDp)
        return (ratio * seekMax).roundToInt().coerceIn(0, seekMax)
    }

    private fun formatDp(dp: Float): String {
        val rounded = (dp * 10).roundToInt() / 10f
        return "$rounded dp"
    }
}
