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
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Handler
import android.os.HandlerThread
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
    private var startStopView: TextView? = null
    private var fpsView: TextView? = null
    private var boostPadView: View? = null

    private var triangleParams: WindowManager.LayoutParams? = null
    private var triangleSizeDp = 48

    private var autoClickEnabled = false
    private var autoClickX = 300f
    private var autoClickY = 300f
    private var autoClickIntervalMs = 50L
    private var autoClickAlpha = 1.0f

    private var macroCount = 10
    private var macroDurationMs = 20L
    private var macroIntervalMs = 40L

    private var xAxisValue = 5
    private var yAxisValue = 10

    private var boostPadEnabled = false

    private var panelExpanded = false
    private var tapCount = 0
    private var lastTapTime = 0L

    private var clickThread: HandlerThread? = null
    private var clickHandler: Handler? = null

    private var autoClickRunnable: Runnable? = null

    private var frameCount = 0
    private var lastFpsTime = 0L

    private lateinit var prefs: android.content.SharedPreferences

    override fun onServiceConnected() {
        super.onServiceConnected()
        prefs = getSharedPreferences("game_plus_prefs", Context.MODE_PRIVATE)

        val activated = prefs.getBoolean("is_activated", false)
        if (!activated) {
            stopSelf()
            return
        }

        windowManager = getSystemService(Context.WINDOW_SERVICE) as WindowManager

        clickThread = HandlerThread("AutoClickThread", android.os.Process.THREAD_PRIORITY_DEFAULT)
        clickThread?.start()
        clickHandler = Handler(clickThread!!.looper)

        createTriangleOverlay()
        createCrosshairOverlay()
        createStartStopOverlay()
        createFpsOverlay()
        createBoostPadOverlay()
        startFpsCounter()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    // ============ المثلث المقلوب (القائمة) ============
    private fun createTriangleOverlay() {
        val size = dp(triangleSizeDp)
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
                if (event == null || v == null) return false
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
                        params.x = (initialX + dx).coerceAtLeast(0)
                        params.y = (initialY + dy).coerceAtLeast(0)
                        windowManager.updateViewLayout(v, params)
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

    private fun updateTriangleSize(sizeDp: Int) {
        val size = dp(sizeDp)
        triangleParams?.let { params ->
            params.width = size
            params.height = size
            triangleView?.let { windowManager.updateViewLayout(it, params) }
        }
    }

    // ============ العلامة الحمراء (مكان النقر) ============
    private fun createCrosshairOverlay() {
        val size = dp(40)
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
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = autoClickX.toInt()
            y = autoClickY.toInt()
            alpha = autoClickAlpha
        }

        view.setOnTouchListener(object : View.OnTouchListener {
            private var initialX = 0
            private var initialY = 0
            private var initialTouchX = 0f
            private var initialTouchY = 0f

            override fun onTouch(v: View?, event: MotionEvent?): Boolean {
                if (event == null || v == null) return false
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initialX = params.x
                        initialY = params.y
                        initialTouchX = event.rawX
                        initialTouchY = event.rawY
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = (event.rawX - initialTouchX).toInt()
                        val dy = (event.rawY - initialTouchY).toInt()
                        params.x = (initialX + dx).coerceAtLeast(0)
                        params.y = (initialY + dy).coerceAtLeast(0)
                        autoClickX = params.x.toFloat()
                        autoClickY = params.y.toFloat()
                        windowManager.updateViewLayout(v, params)
                        return true
                    }
                }
                return false
            }
        })

        crosshairView = view
        windowManager.addView(view, params)
    }

    // ============ زر التشغيل / الإيقاف ============
    private fun createStartStopOverlay() {
        val tv = TextView(this).apply {
            text = "▶"
            textSize = 18f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setPadding(18, 12, 18, 12)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#00897B"))
            }
        }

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
            gravity = Gravity.TOP or Gravity.START
            x = 120
            y = 160
        }

        tv.setOnTouchListener(object : View.OnTouchListener {
            private var initialX = 0
            private var initialY = 0
            private var initialTouchX = 0f
            private var initialTouchY = 0f
            private var moved = false

            override fun onTouch(v: View?, event: MotionEvent?): Boolean {
                if (event == null || v == null) return false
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
                        params.x = (initialX + dx).coerceAtLeast(0)
                        params.y = (initialY + dy).coerceAtLeast(0)
                        windowManager.updateViewLayout(v, params)
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (!moved) {
                            toggleAutoClick()
                        }
                        return true
                    }
                }
                return false
            }
        })

        startStopView = tv
        windowManager.addView(tv, params)
    }

    // ============ بادة تعزيز المحاور X/Y ============
    private fun createBoostPadOverlay() {
        val size = dp(140)
        val pad = object : View(this) {
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#5500E5FF")
                style = Paint.Style.FILL
            }
            private val border = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#00E5FF")
                style = Paint.Style.STROKE
                strokeWidth = 4f
            }

            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                canvas.drawRoundRect(0f, 0f, width.toFloat(), height.toFloat(), 20f, 20f, paint)
                canvas.drawRoundRect(2f, 2f, width.toFloat() - 2f, height.toFloat() - 2f, 20f, 20f, border)
            }
        }

        val params = WindowManager.LayoutParams(
            size, size,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            else
                WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.BOTTOM or Gravity.START
            x = 40
            y = 160
        }

        var lastX = 0f
        var lastY = 0f
        var lastDispatchTime = 0L

        pad.setOnTouchListener(object : View.OnTouchListener {
            override fun onTouch(v: View?, event: MotionEvent?): Boolean {
                if (event == null || v == null) return false
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        lastX = event.rawX
                        lastY = event.rawY
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val now = System.currentTimeMillis()
                        if (!boostPadEnabled || now - lastDispatchTime < 40) {
                            lastX = event.rawX
                            lastY = event.rawY
                            return true
                        }
                        lastDispatchTime = now

                        val dx = event.rawX - lastX
                        val dy = event.rawY - lastY
                        lastX = event.rawX
                        lastY = event.rawY

                        val dm = resources.displayMetrics
                        val centerX = dm.widthPixels / 2f
                        val centerY = dm.heightPixels / 2f

                        val factorX = xAxisValue * 0.6f
                        val factorY = yAxisValue * 0.6f

                        val endX = (centerX + dx * factorX).coerceIn(0f, dm.widthPixels.toFloat())
                        val endY = (centerY + dy * factorY).coerceIn(0f, dm.heightPixels.toFloat())

                        performSwipe(centerX, centerY, endX, endY, 30L)
                        return true
                    }
                }
                return false
            }
        })

        boostPadView = pad
        windowManager.addView(pad, params)
        pad.visibility = View.GONE
    }

    // ============ عداد FPS ============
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
                    fpsView?.text = "FPS: $frameCount"
                    frameCount = 0
                    lastFpsTime = now
                }
                Choreographer.getInstance().postFrameCallback(this)
            }
        })
    }

    // ============ لوحة التحكم ============
    private fun togglePanel() {
        if (panelExpanded) closePanel() else openPanel()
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

        val btnAuto = Button(this).apply {
            text = if (autoClickEnabled) "إيقاف النقر المتكرر" else "تشغيل النقر المتكرر"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#00897B"))
        }
        btnAuto.setOnClickListener {
            toggleAutoClick()
            btnAuto.text = if (autoClickEnabled) "إيقاف النقر المتكرر" else "تشغيل النقر المتكرر"
        }
        panel.addView(btnAuto)

        val speedLabel = TextView(this).apply {
            text = "سرعة النقر: ${autoClickIntervalMs}ms"
            setTextColor(Color.WHITE)
        }
        panel.addView(speedLabel)

        val speedSeek = SeekBar(this).apply {
            max = 490
            progress = (autoClickIntervalMs - 10).toInt().coerceIn(0, 490)
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    autoClickIntervalMs = (progress + 10).toLong()
                    speedLabel.text = "سرعة النقر: ${autoClickIntervalMs}ms"
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        panel.addView(speedSeek)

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

        val triangleLabel = TextView(this).apply {
            text = "حجم المثلث: ${triangleSizeDp}dp"
            setTextColor(Color.WHITE)
        }
        panel.addView(triangleLabel)

        val triangleSeek = SeekBar(this).apply {
            max = 80 - 24
            progress = triangleSizeDp - 24
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    val newSize = progress + 24
                    triangleSizeDp = newSize
                    triangleLabel.text = "حجم المثلث: ${newSize}dp"
                    updateTriangleSize(newSize)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        panel.addView(triangleSeek)

        val macroLabel = TextView(this).apply {
            text = "عدد نقرات الماكرو: $macroCount"
            setTextColor(Color.WHITE)
        }
        panel.addView(macroLabel)

        val macroSeek = SeekBar(this).apply {
            max = 50
            progress = macroCount
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    macroCount = progress.coerceAtLeast(1)
                    macroLabel.text = "عدد نقرات الماكرو: $macroCount"
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        panel.addView(macroSeek)

        val btnMacro = Button(this).apply {
            text = "ماكرو"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#D81B60"))
        }
        btnMacro.setOnClickListener { runMacro() }
        panel.addView(btnMacro)

        val btnBoostPad = Button(this).apply {
            text = if (boostPadEnabled) "إيقاف مسرع المحاور" else "تفعيل مسرع المحاور X/Y"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#00E5FF"))
        }
        btnBoostPad.setOnClickListener {
            boostPadEnabled = !boostPadEnabled
            boostPadView?.visibility = if (boostPadEnabled) View.VISIBLE else View.GONE
            btnBoostPad.text = if (boostPadEnabled) "إيقاف مسرع المحاور" else "تفعيل مسرع المحاور X/Y"
        }
        panel.addView(btnBoostPad)

        val btnKill = Button(this).apply {
            text = "تنظيف الخلفية والتعزيز"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#43A047"))
        }
        btnKill.setOnClickListener { killBackgroundProcesses() }
        panel.addView(btnKill)

        val xLabel = TextView(this).apply {
            text = "المحور X: $xAxisValue"
            setTextColor(Color.WHITE)
        }
        panel.addView(xLabel)

        val xSeek = SeekBar(this).apply {
            max = 20
            progress = xAxisValue
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    xAxisValue = progress.coerceAtLeast(1)
                    xLabel.text = "المحور X: $xAxisValue"
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        panel.addView(xSeek)

        val yLabel = TextView(this).apply {
            text = "المحور Y: $yAxisValue"
            setTextColor(Color.WHITE)
        }
        panel.addView(yLabel)

        val ySeek = SeekBar(this).apply {
            max = 20
            progress = yAxisValue
            setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    yAxisValue = progress.coerceAtLeast(1)
                    yLabel.text = "المحور Y: $yAxisValue"
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
        }
        panel.addView(ySeek)

        val btnStopApp = Button(this).apply {
            text = "إيقاف التطبيق"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#B71C1C"))
        }
        btnStopApp.setOnClickListener { stopServiceAndOverlays() }
        panel.addView(btnStopApp)

        val btnClose = Button(this).apply {
            text = "إغلاق اللوحة"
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
        panelView?.let { try { windowManager.removeView(it) } catch (_: Exception) {} }
        panelView = null
        panelExpanded = false
    }

    // ============ تشغيل/إيقاف النقر المتكرر ============
    private fun toggleAutoClick() {
        autoClickEnabled = !autoClickEnabled

        if (autoClickEnabled) {
            startStopView?.text = "■"
            startStopView?.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#C62828"))
            }

            val runnable = object : Runnable {
                override fun run() {
                    if (!autoClickEnabled) return
                    performClickAt(autoClickX, autoClickY, 1L)
                    clickHandler?.postDelayed(this, autoClickIntervalMs)
                }
            }
            autoClickRunnable = runnable
            clickHandler?.post(runnable)
        } else {
            startStopView?.text = "▶"
            startStopView?.background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#00897B"))
            }
            autoClickRunnable?.let { clickHandler?.removeCallbacks(it) }
            autoClickRunnable = null
        }
    }

    // ============ الماكرو ============
    private fun runMacro() {
        val x = autoClickX
        val y = autoClickY
        clickHandler?.post {
            for (i in 0 until macroCount) {
                performClickAt(x, y, macroDurationMs)
                try { Thread.sleep(macroIntervalMs) } catch (_: InterruptedException) {}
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

    private fun performSwipe(startX: Float, startY: Float, endX: Float, endY: Float, durationMs: Long) {
        val path = Path()
        path.moveTo(startX, startY)
        path.lineTo(endX, endY)
        val stroke = GestureDescription.StrokeDescription(path, 0, durationMs.coerceAtLeast(1L))
        val gesture = GestureDescription.Builder().addStroke(stroke).build()
        dispatchGesture(gesture, null, null)
    }

    private fun killBackgroundProcesses() {
        try {
            val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val processes = am.runningAppProcesses ?: return
            for (info in processes) {
                if (info.pid != android.os.Process.myPid() && info.processName != packageName) {
                    am.killBackgroundProcesses(info.processName)
                }
            }
        } catch (_: Exception) {}
    }

    private fun stopServiceAndOverlays() {
        autoClickRunnable?.let { clickHandler?.removeCallbacks(it) }
        autoClickEnabled = false
        closePanel()
        try { triangleView?.let { windowManager.removeView(it) } } catch (_: Exception) {}
        try { crosshairView?.let { windowManager.removeView(it) } } catch (_: Exception) {}
        try { startStopView?.let { windowManager.removeView(it) } } catch (_: Exception) {}
        try { boostPadView?.let { windowManager.removeView(it) } } catch (_: Exception) {}
        try { fpsView?.let { windowManager.removeView(it) } } catch (_: Exception) {}
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            disableSelf()
        } else {
            stopSelf()
        }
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
        try { startStopView?.let { windowManager.removeView(it) } } catch (_: Exception) {}
        try { boostPadView?.let { windowManager.removeView(it) } } catch (_: Exception) {}
        try { fpsView?.let { windowManager.removeView(it) } } catch (_: Exception) {}
        clickThread?.quitSafely()
    }
}
