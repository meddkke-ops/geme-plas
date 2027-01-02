package com.meddkke.gemeplas

import android.app.Activity
import android.content.Context
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.provider.Settings
import android.view.Gravity
import android.view.ViewGroup
import android.widget.Button
import android.widget.EditText
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    companion object {
        init {
            System.loadLibrary("native-lib")
        }
    }

    private external fun verifyActivationCode(input: String): Boolean
    private external fun calculateXAxisDpi(x: Int): Int
    private external fun calculateYAxisDpi(y: Int): Int
    private external fun getRamInfo(): String
    private external fun getCpuInfo(): String
    private external fun getNetworkInfo(): String
    private external fun boostNative(): String
    private external fun applyDpiCommand(dpi: Int): String

    private lateinit var prefs: android.content.SharedPreferences

    private var xAxisVal = 5
    private var yAxisVal = 10
    private var currentDpi = 420

    private lateinit var ramText: TextView
    private lateinit var cpuText: TextView
    private lateinit var netText: TextView
    private lateinit var statusText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        prefs = getSharedPreferences("game_plus_prefs", Context.MODE_PRIVATE)

        val activated = prefs.getBoolean("is_activated", false)
        if (activated) {
            showMainUI()
        } else {
            showActivationUI()
        }
    }

    // ============ شاشة التفعيل (الميزة 6) ============
    private fun showActivationUI() {
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#0A0F1C"))
            setPadding(48, 48, 48, 48)
        }

        val title = TextView(this).apply {
            text = "Games Plus"
            textSize = 32f
            setTypeface(Typeface.DEFAULT_BOLD)
            setTextColor(Color.parseColor("#00E5FF"))
            gravity = Gravity.CENTER
        }

        val subtitle = TextView(this).apply {
            text = "أدخل كود التفعيل للمتابعة"
            textSize = 17f
            setTextColor(Color.parseColor("#B0BEC5"))
            gravity = Gravity.CENTER
            setPadding(0, 16, 0, 32)
        }

        val codeInput = EditText(this).apply {
            hint = "كود التفعيل"
            setHintTextColor(Color.parseColor("#546E7A"))
            setTextColor(Color.WHITE)
            textSize = 18f
            gravity = Gravity.CENTER
            singleLine = true
            background = roundedBg(Color.parseColor("#162032"), 16f, Color.parseColor("#00E5FF"))
            setPadding(24, 24, 24, 24)
        }

        val errorText = TextView(this).apply {
            text = ""
            setTextColor(Color.parseColor("#FF5252"))
            textSize = 15f
            gravity = Gravity.CENTER
            setPadding(0, 16, 0, 16)
        }

        val activateBtn = Button(this).apply {
            text = "تفعيل التطبيق"
            setTextColor(Color.parseColor("#0A0F1C"))
            textSize = 18f
            setTypeface(Typeface.DEFAULT_BOLD)
            background = roundedBg(Color.parseColor("#00E5FF"), 16f, Color.parseColor("#00E5FF"))
        }

        activateBtn.setOnClickListener {
            val input = codeInput.text.toString().trim()
            if (input.isEmpty()) {
                errorText.text = "الرجاء إدخال الكود"
                return@setOnClickListener
            }
            if (verifyActivationCode(input)) {
                prefs.edit().putBoolean("is_activated", true).apply()
                showMainUI()
            } else {
                errorText.text = "كود التفعيل غير صحيح"
            }
        }

        root.addView(title)
        root.addView(subtitle)
        root.addView(codeInput, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT))
        root.addView(errorText)
        root.addView(activateBtn, LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 120))

        setContentView(root)
    }

    // ============ الواجهة الرئيسية ============
    private fun showMainUI() {
        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.parseColor("#0A0F1C"))
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(36, 48, 36, 48)
            setBackgroundColor(Color.parseColor("#0A0F1C"))
        }

        val header = TextView(this).apply {
            text = "🎮 Games Plus"
            textSize = 28f
            setTypeface(Typeface.DEFAULT_BOLD)
            setTextColor(Color.parseColor("#00E5FF"))
            gravity = Gravity.CENTER
        }

        val subHeader = TextView(this).apply {
            text = "أداء أسرع | تحكم كامل | تجربة أفضل"
            textSize = 14f
            setTextColor(Color.parseColor("#78909C"))
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 24)
        }

        // كارت حالة الجهاز
        val statsCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(Color.parseColor("#111A2C"), 20f, Color.parseColor("#1E2A44"))
            setPadding(28, 24, 28, 24)
        }

        ramText = TextView(this).apply {
            text = getRamInfo()
            setTextColor(Color.WHITE)
            textSize = 16f
            setPadding(0, 6, 0, 6)
        }
        cpuText = TextView(this).apply {
            text = getCpuInfo()
            setTextColor(Color.WHITE)
            textSize = 16f
            setPadding(0, 6, 0, 6)
        }
        netText = TextView(this).apply {
            text = getNetworkInfo()
            setTextColor(Color.WHITE)
            textSize = 16f
            setPadding(0, 6, 0, 6)
        }

        statsCard.addView(ramText)
        statsCard.addView(cpuText)
        statsCard.addView(netText)

        // أزرار التشغيل
        val btnBoost = createNeonButton("⚡ تعزيز وتنظيف الخلفية", "#00E5FF", "#0A0F1C")
        btnBoost.setOnClickListener {
            val msg = boostNative()
            statusText.text = msg
            refreshStats()
        }

        val btnLaunch = createNeonButton("🚀 تشغيل Free Fire", "#FF4081", "#FFFFFF")
        btnLaunch.setOnClickListener {
            statusText.text = boostNative()
            refreshStats()
            val launched = launchGame("com.dts.freefireth") || launchGame("com.dts.freefiremax")
            if (!launched) {
                statusText.text = "تأكد أن Free Fire مثبت على الجهاز"
            }
        }

        val btnOverlay = createNeonButton("🛡️ السماح بالنافذة العائمة", "#7C4DFF", "#FFFFFF")
        btnOverlay.setOnClickListener {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.M && !Settings.canDrawOverlays(this)) {
                val intent = Intent(Settings.ACTION_MANAGE_OVERLAY_PERMISSION, Uri.parse("package:$packageName"))
                startActivity(intent)
            } else {
                statusText.text = "صلاحية النافذة العائمة مفعّلة"
            }
        }

        val btnAccessibility = createNeonButton("🎯 تفعيل خدمة النقر (Accessibility)", "#00E676", "#0A0F1C")
        btnAccessibility.setOnClickListener {
            try {
                val intent = Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                startActivity(intent)
                statusText.text = "فعّل Games Plus من قائمة الخدمات"
            } catch (_: Exception) {
                statusText.text = "تعذر فتح إعدادات إمكانية الوصول"
            }
        }

        // كارت DPI (الميزة 4)
        val dpiCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(Color.parseColor("#111A2C"), 20f, Color.parseColor("#1E2A44"))
            setPadding(28, 24, 28, 24)
        }

        val dpiTitle = TextView(this).apply {
            text = "📱 التحكم بـ DPI (الميزة 4): $currentDpi"
            setTextColor(Color.parseColor("#00E5FF"))
            textSize = 16f
            setTypeface(Typeface.DEFAULT_BOLD)
        }
        val dpiSeek = SeekBar(this).apply {
            max = 1300
            progress = currentDpi - 200
        }
        dpiSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                currentDpi = progress + 200
                dpiTitle.text = "📱 التحكم بـ DPI (الميزة 4): $currentDpi"
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        val btnApplyDpi = createNeonButton("تطبيق DPI", "#FFC107", "#0A0F1C")
        btnApplyDpi.setOnClickListener {
            statusText.text = applyDpiCommand(currentDpi)
        }

        dpiCard.addView(dpiTitle)
        dpiCard.addView(dpiSeek)
        dpiCard.addView(btnApplyDpi)

        // كارت المحورين X و Y (الميزة 8)
        val axisCard = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = roundedBg(Color.parseColor("#111A2C"), 20f, Color.parseColor("#1E2A44"))
            setPadding(28, 24, 28, 24)
        }

        val xTitle = TextView(this).apply {
            text = "⚙️ المحور X: $xAxisVal | عرضي: ${calculateXAxisDpi(xAxisVal)}"
            setTextColor(Color.parseColor("#FF4081"))
            textSize = 15f
            setTypeface(Typeface.DEFAULT_BOLD)
        }
        val xSeek = SeekBar(this).apply {
            max = 19
            progress = xAxisVal - 1
        }
        xSeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                xAxisVal = progress + 1
                xTitle.text = "⚙️ المحور X: $xAxisVal | عرضي: ${calculateXAxisDpi(xAxisVal)}"
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        val yTitle = TextView(this).apply {
            text = "⚙️ المحور Y: $yAxisVal | طولي: ${calculateYAxisDpi(yAxisVal)}"
            setTextColor(Color.parseColor("#FF4081"))
            textSize = 15f
            setTypeface(Typeface.DEFAULT_BOLD)
        }
        val ySeek = SeekBar(this).apply {
            max = 19
            progress = yAxisVal - 1
        }
        ySeek.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
            override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                yAxisVal = progress + 1
                yTitle.text = "⚙️ المحور Y: $yAxisVal | طولي: ${calculateYAxisDpi(yAxisVal)}"
            }
            override fun onStartTrackingTouch(seekBar: SeekBar?) {}
            override fun onStopTrackingTouch(seekBar: SeekBar?) {}
        })

        axisCard.addView(xTitle)
        axisCard.addView(xSeek)
        axisCard.addView(yTitle)
        axisCard.addView(ySeek)

        statusText = TextView(this).apply {
            text = "جاهز للعمل ⚡"
            setTextColor(Color.parseColor("#FFE082"))
            textSize = 16f
            setTypeface(Typeface.DEFAULT_BOLD)
            gravity = Gravity.CENTER
            setPadding(0, 24, 0, 0)
        }

        root.addView(header)
        root.addView(subHeader)
        root.addView(statsCard)
        root.addView(space(16))
        root.addView(btnBoost)
        root.addView(space(10))
        root.addView(btnLaunch)
        root.addView(space(10))
        root.addView(btnOverlay)
        root.addView(space(10))
        root.addView(btnAccessibility)
        root.addView(space(20))
        root.addView(dpiCard)
        root.addView(space(16))
        root.addView(axisCard)
        root.addView(statusText)

        scroll.addView(root)
        setContentView(scroll)
    }

    private fun refreshStats() {
        ramText.text = getRamInfo()
        cpuText.text = getCpuInfo()
        netText.text = getNetworkInfo()
    }

    private fun launchGame(pkg: String): Boolean {
        return try {
            val intent = packageManager.getLaunchIntentForPackage(pkg)
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(intent)
                true
            } else false
        } catch (_: Exception) {
            false
        }
    }

    private fun createNeonButton(textVal: String, bgColor: String, textColor: String): Button {
        return Button(this).apply {
            text = textVal
            textSize = 16f
            setTypeface(Typeface.DEFAULT_BOLD)
            setTextColor(Color.parseColor(textColor))
            background = roundedBg(Color.parseColor(bgColor), 16f, Color.parseColor(bgColor))
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        }
    }

    private fun roundedBg(color: Int, radius: Float, strokeColor: Int): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = radius
            setColor(color)
            setStroke(2, strokeColor)
        }
    }

    private fun space(dp: Int): android.view.View {
        return android.view.View(this).apply {
            layoutParams = LinearLayout.LayoutParams(1, (dp * resources.displayMetrics.density).toInt())
        }
    }
}
