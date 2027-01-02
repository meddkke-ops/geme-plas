package com.meddkke.gemeplas

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.GestureDescription
import android.app.ActivityManager
import android.content.Context
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.graphics.Path
import android.graphics.PixelFormat
import android.graphics.Rect
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
import android.os.Looper
import android.view.Choreographer
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.SeekBar
import android.widget.TextView

class AutoClickService : AccessibilityService() {

    private lateinit var windowManager: WindowManager
    private var triangleView: View? = null
    private var panelView: LinearLayout? = null
    private var crosshairView: View? = null
    private var fpsView: TextView? = null

    private var triangleParams: WindowManager.LayoutParams? = null

    // إعدادات الميزات
    private var autoClickEnabled = false
    private var autoClickX = 300f
    private var autoClickY = 300f
    private var autoClickIntervalMs = 50L
    private var autoClickAlpha = 1.0f

    private var macroEnabled = false
    private var macroCount = 10
    private var macroX = 500f
    private var macroY = 800f
    private var macroDurationMs = 20L
    private var macroIntervalMs = 40L

    private var xAxisValue = 5
    private var yAxisValue = 10
    private var baseDpiValue = 420

    private var panelExpanded = false
    private var tapCount = 0
    private var lastTapTime = 0L

    private var clickThread: HandlerThread? = null
    private var clickHandler: Handler? = null
    private var fpsHandler: Handler? = null

    private var autoClickRunnable: Runnable? = null
    private var fpsRunnable: Runnable? = null

    private var frameCount = 0
    private var lastFpsTime = 0L
    private var currentFps = 0

    private lateinit var prefs: android.content.SharedPreferences

    override fun onServiceConnected() {
        super.onServiceConnected()
        prefs = getSharedPreferences("game_plus_prefs", Context.MODE_PRIVATE)

        // الميزة 6: إذا غير مفعل، لا تشتغل الخدمة
        val activated = prefs.getBoolean("is_activated", false)
        if (!activated) {
            stopSelf()
            return
        }

        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        clickThread = HandlerThread("AutoClickThread", android.os.Process.THREAD_PRIORITY_URGENT_DISPLAY)
        clickThread?.start()
        clickHandler = Handler(clickThread!!.looper)

        fpsHandler = Handler(Looper.getMainLooper())

        createTriangleOverlay()
        createCrosshairOverlay()
        createFpsOverlay()
        startFpsCounter()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    private fun createTriangleOverlay() {
        val size = dp(48)
        val view = object : View(this) {
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#00E5FF")
                style = Paint.Style.FILL
            }

            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                val path = Path()
                val w = width.toFloat()
                val h = height.toFloat()
                // مثلث مقلوب
                path.moveTo(w * 0.1f, h * 0.2f)
                path.lineTo(w * 0.9f, h * 0.2f)
                path.lineTo(w * 0.5f, h * 0.85f)
                path.close()
                canvas.drawPath(path, paint)
            }
        }

        val params = WindowManager.LayoutParams(
            size, size,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            else
                WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 200
            y = 60
        }

        view.setOnTouchListener(object : View.OnTouchListener {
            private var initialX = 0
            private var initialY = 0
            private var initialTouchX = 0f
            private var initialTouchY = 0f
            private var moved = false

            override fun onTouch(v: View?, event: MotionEvent?): Boolean {
                if (event == null) return false
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initialX = params.x
                        initialY = params.y
                        initialTouchX = event.rawX
                        initialTouchY = event.rawY
                        moved = false
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (event.rawX - initialTouchX).toInt()
                        val dy = (event.rawY - initialTouchY).toInt()
                        if (Math.abs(dx) > 10 || Math.abs(dy) > 10) moved = true
                        // سحب يمين/يسار فقط
                        params.x = (initialX + dx).coerceAtLeast(0)
                        windowManager.updateViewLayout(view, params)
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (!moved) {
                            val now = System.currentTimeMillis()
                            if (now - lastTapTime < 600) tapCount++ else tapCount = 1
                            lastTapTime = now
                            if (tapCount >= 3) {
                                tapCount = 0
                                togglePanel()
                            }
                        }
                        return true
                    }
                }
                return false
            }
        })

        triangleView = view
        triangleParams = params
        windowManager.addView(view, params)
    }

    private fun createCrosshairOverlay() {
        val size = dp(36)
        val view = object : View(this) {
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#FF4081")
                strokeWidth = 4f
                style = Paint.Style.STROKE
            }

            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                val cx = width / 2f
                val cy = height / 2f
                canvas.drawCircle(cx, cy, width * 0.35f, paint)
                canvas.drawLine(cx - 10, cy, cx + 10, cy, paint)
                canvas.drawLine(cx, cy - 10, cx, cy + 10, paint)
            }
        }

        val params = WindowManager.LayoutParams(
            size, size,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            else
                WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = autoClickX.toInt()
            y = autoClickY.toInt()
            alpha = autoClickAlpha
        }

        crosshairView = view
        view.visibility = View.GONE
        windowManager.addView(view, params)
    }

    private fun createFpsOverlay() {
        val tv = TextView(this).apply {
            text = "FPS: --"
            setTextColor(Color.parseColor("#FFEB3B"))
            textSize = 14f
            setBackgroundColor(Color.parseColor("#80000000"))
            setPadding(12, 6, 12, 6)
        }

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            else
                WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.END
            x = 20
            y = 80
        }

        fpsView = tv
        windowManager.addView(tv, params)
    }

    private fun startFpsCounter() {
        lastFpsTime = System.currentTimeMillis()
        Choreographer.getInstance().postFrameCallback(object : Choreographer.FrameCallback {
            override fun doFrame(frameTimeNanos: Long) {
                frameCount++
                val now = System.currentTimeMillis()
                if (now - lastFpsTime >= 1000) {
                    currentFps = frameCount
                    frameCount = 0
                    lastFpsTime = now
                    fpsView?.text = "FPS: $currentFps"
                }
                Choreographer.getInstance().postFrameCallback(this)
            }
        })
    }

    private fun togglePanel() {
        if (panelExpanded) {
            closePanel()
        } else {
            openPanel()
        }
    }

    private fun openPanel() {
        if (panelView != null) return
        panelExpanded = true

        val panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setBackgroundColor(Color.parseColor("#E60D0D0D"))
            setPadding(24, 24, 24, 24)
        }

        val title = TextView(this).apply {
            text = "Games Plus Control"
            setTextColor(Color.parseColor("#00E5FF"))
            textSize = 18f
            setPadding(0, 0, 0, 12)
        }
        panel.addView(title)

        // زر النقر المتكرر
        val btnAuto = Button(this).apply {
            text = if (autoClickEnabled) "إيقاف النقر المتكرر" else "تشغيل النقر المتكرر"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#00897B"))
        }
        btnAuto.setOnClickListener {
            autoClickEnabled = !autoClickEnabled
            btnAuto.text = if (autoClickEnabled) "إيقاف النقر المتكرر" else "تشغيل النقر المتكرر"
            toggleAutoClick()
        }
        panel.addView(btnAuto)

        // زر الماكرو
        val btnMacro = Button(this).apply {
            text = "تنفيذ ماكرو ($macroCount نقرة)"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#D81B60"))
        }
        btnMacro.setOnClickListener {
            runMacro()
        }
        panel.addView(btnMacro)

        // زر تعزيز الخلفية
        val btnBoost = Button(this).apply {
            text = "تنظيف الخلفية والتعزيز"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#43A047"))
        }
        btnBoost.setOnClickListener {
            killBackgroundProcesses()
            try {
                val activityManager = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
                activityManager.killBackgroundProcesses("com.dts.freefireth")
            } catch (_: Exception) {}
        }
        panel.addView(btnBoost)

        // شفافية العلامة
        val alphaLabel = TextView(this).apply {
            text = "الشفافية: ${(autoClickAlpha * 100).toInt()}%"
            setTextColor(Color.WHITE)
        }
        panel.addView(alphaLabel)

        val alphaSeek = SeekBar(this).apply {
            max = 100
            progress = (autoClickAlpha * 100).toInt()
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    autoClickAlpha = progress / 100f
                    alphaLabel.text = "الشفافية: $progress%"
                    crosshairView?.alpha = autoClickAlpha
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        panel.addView(alphaSeek)

        // إعدادات المحور X
        val xLabel = TextView(this).apply {
            text = "المحور X: $xAxisValue (عرضي: ${xAxisValue * 300})"
            setTextColor(Color.WHITE)
        }
        panel.addView(xLabel)

        val xSeek = SeekBar(this).apply {
            max = 20
            progress = xAxisValue
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    xAxisValue = progress.coerceAtLeast(1)
                    xLabel.text = "المحور X: $xAxisValue (عرضي: ${xAxisValue * 300})"
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        panel.addView(xSeek)

        // إعدادات المحور Y
        val yLabel = TextView(this).apply {
            text = "المحور Y: $yAxisValue (طولي: ${yAxisValue * 75})"
            setTextColor(Color.WHITE)
        }
        panel.addView(yLabel)

        val ySeek = SeekBar(this).apply {
            max = 20
            progress = yAxisValue
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    yAxisValue = progress.coerceAtLeast(1)
                    yLabel.text = "المحور Y: $yAxisValue (طولي: ${yAxisValue * 75})"
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        panel.addView(ySeek)

        // زر إغلاق اللوحة
        val btnClose = Button(this).apply {
            text = "إغلاق"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#424242"))
        }
        btnClose.setOnClickListener { closePanel() }
        panel.addView(btnClose)

        val params = WindowManager.LayoutParams(
            WindowManager.LayoutParams.WRAP_CONTENT,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            else
                WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.CENTER_HORIZONTAL
            y = 140
        }

        panelView = panel
        windowManager.addView(panel, params)
    }

    private fun closePanel() {
        panelView?.let {
            try { windowManager.removeView(it) } catch (_: Exception) {}
        }
        panelView = null
        panelExpanded = false
    }

    private fun toggleAutoClick() {
        if (autoClickEnabled) {
            crosshairView?.visibility = View.VISIBLE
            val runnable = object : Runnable {
                override fun run() {
                    if (autoClickEnabled) {
                        performClickAt(autoClickX, autoClickY, 1L)
                        clickHandler?.postDelayed(this, autoClickIntervalMs)
                    }
                }
            }
            autoClickRunnable = runnable
            clickHandler?.post(runnable)
        } else {
            crosshairView?.visibility = View.GONE
            autoClickRunnable?.let { clickHandler?.removeCallbacks(it) }
            autoClickRunnable = null
        }
    }

    private fun runMacro() {
        clickHandler?.post {
            for (i in 0 until macroCount) {
                performClickAt(macroX, macroY, macroDurationMs)
                try {
                    Thread.sleep(macroIntervalMs)
                } catch (_: InterruptedException) {}
            }
        }
    }

    private fun performClickAt(x: Float, y: Float, durationMs: Long) {
        val path = Path()
        path.moveTo(x, y)
        val stroke = GestureDescription.StrokeDescription(path, 0, durationMs.coerceAtLeast(1L))
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, null, null)
    }

    private fun killBackgroundProcesses() {
        try {
            val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val pm = packageManager
            val processes = am.runningAppProcesses ?: return
            for (info in processes) {
                if (info.pid != android.os.Process.myPid() && info.processName != packageName) {
                    am.killBackgroundProcesses(info.processName)
                }
            }
        } catch (_: Exception) {}
    }

    private fun dp(value: Int): Int {
        return (value * resources.displayMetrics.density).toInt()
    }

    override fun onDestroy() {
        super.onDestroy()
        autoClickRunnable?.let { clickHandler?.removeCallbacks(it) }
        closePanel()
        try { triangleView?.let { windowManager.removeView(it) } } catch (_: Exception) {}
        try { crosshairView?.let { windowManager.removeView(it) } } catch (_: Exception) {}
        try { fpsView?.let { windowManager.removeView(it) } } catch (_: Exception) {}
        clickThread?.quitSafely()
    }
}
