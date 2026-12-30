package com.meddkke.gemeplas

import android.app.Activity
import android.content.Intent
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.TextView
import android.widget.Toast

class MainActivity : Activity() {

    companion object {
        init {
            System.loadLibrary("native-lib")
        }
    }

    private external fun getRamInfo(): String
    private external fun getCpuInfo(): String
    private external fun getNetworkInfo(): String
    private external fun boostNative(): String

    private lateinit var ramText: TextView
    private lateinit var cpuText: TextView
    private lateinit var netText: TextView
    private lateinit var statusText: TextView

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)

        val scroll = ScrollView(this).apply {
            setBackgroundColor(Color.BLACK)
        }

        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(40, 60, 40, 60)
            setBackgroundColor(Color.BLACK)
        }

        val title = TextView(this).apply {
            text = "Geme Plus ⚡"
            textSize = 28f
            setTypeface(Typeface.DEFAULT_BOLD)
            setTextColor(Color.parseColor("#4DD0E1"))
            gravity = Gravity.CENTER
        }

        ramText = TextView(this).apply {
            text = "جاري قراءة الرام..."
            textSize = 17f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, 28, 0, 8)
        }

        cpuText = TextView(this).apply {
            text = "جاري قراءة المعالج..."
            textSize = 17f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 8)
        }

        netText = TextView(this).apply {
            text = "جاري قراءة الشبكة..."
            textSize = 17f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(0, 8, 0, 28)
        }

        val btnLaunch = Button(this).apply {
            text = "🚀 تشغيل Free Fire + تعزيز"
            textSize = 17f
            setTypeface(Typeface.DEFAULT_BOLD)
            setTextColor(Color.parseColor("#1B5E20"))
            background = roundedButton(Color.parseColor("#69F0AE"))
        }

        val btnBoost = Button(this).apply {
            text = "🧹 تنظيف وتحديث الحالة"
            textSize = 16f
            setTypeface(Typeface.DEFAULT_BOLD)
            setTextColor(Color.parseColor("#0D47A1"))
            background = roundedButton(Color.parseColor("#82B1FF"))
        }

        statusText = TextView(this).apply {
            text = ""
            textSize = 16f
            setTypeface(Typeface.DEFAULT_BOLD)
            setTextColor(Color.parseColor("#FFE082"))
            gravity = Gravity.CENTER
            setPadding(0, 28, 0, 0)
        }

        btnLaunch.setOnClickListener {
            val boostMsg = boostNative()
            statusText.text = boostMsg
            refreshStats()

            val launched = launchGame("com.dts.freefireth") ||
                    launchGame("com.dts.freefiremax")

            if (!launched) {
                statusText.text = "تعذر العثور على Free Fire على الجهاز"
                Toast.makeText(this, "تأكد أن اللعبة مثبتة", Toast.LENGTH_SHORT).show()
            }
        }

        btnBoost.setOnClickListener {
            val msg = boostNative()
            statusText.text = msg
            refreshStats()
        }

        root.addView(title)
        root.addView(ramText)
        root.addView(cpuText)
        root.addView(netText)
        root.addView(btnLaunch)
        root.addView(btnBoost)
        root.addView(statusText)

        scroll.addView(root)
        setContentView(scroll)

        refreshStats()
    }

    private fun refreshStats() {
        ramText.text = getRamInfo()
        cpuText.text = getCpuInfo()
        netText.text = getNetworkInfo()
    }

    private fun launchGame(packageName: String): Boolean {
        return try {
            val intent = packageManager.getLaunchIntentForPackage(packageName)
            if (intent != null) {
                intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                startActivity(intent)
                true
            } else {
                false
            }
        } catch (_: Exception) {
            false
        }
    }

    private fun roundedButton(color: Int): GradientDrawable {
        return GradientDrawable().apply {
            shape = GradientDrawable.RECTANGLE
            cornerRadius = 50f
            setColor(color)
        }
    }
}
