package com.meddkke.gemeplas

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityService.GestureResultCallback
import android.accessibilityservice.GestureDescription
import android.accessibilityservice.GestureDescription.StrokeDescription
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
import android.os.Looper
import android.view.Choreographer
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class AutoClickService : AccessibilityService() {

    private lateinit var windowManager: WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var triangleView: View? = null
    private var targetView: View? = null
    private var triggerView: TextView? = null
    private var fpsView: TextView? = null
    private var boostPadContainer: LinearLayout? = null
    private var boostPadTouchView: View? = null
    private var panelContainer: LinearLayout? = null

    private var triangleParams: WindowManager.LayoutParams? = null
    private var targetParams: WindowManager.LayoutParams? = null
    private var triggerParams: WindowManager.LayoutParams? = null
    private var padParams: WindowManager.LayoutParams? = null
    private var panelParams: WindowManager.LayoutParams? = null

    private var triangleSizeDp = 48
    private var triggerSizeDp = 72
    private var padSizeDp = 160
    private var targetSizeDp = 44

    // إعدادات النقر المتكرر والماكرو
    private var autoClickIntervalMs = 25L
    private var autoClickAlpha = 0.85f
    private var macroCount = 10

    private var holdingTrigger = false
    private var isMacroRunning = false
    private var macroRemaining = 0

    private var isGestureBusy = false
    private var pendingClickRunnable: Runnable? = null

    // إعدادات المحاور X و Y
    private var xAxisValue = 5
    private var yAxisValue = 10
    private var boostPadEnabled = false

    // حالة سحب الباد (لمنع الهنّج والتحكم الصحيح)
    private var padTouching = false
    private var padLastX = 0f
    private var padLastY = 0f
    private var padAimX = 0f
    private var padAimY = 0f
    private var padPendingDx = 0f
    private var padPendingDy = 0f
    private var activeStroke: StrokeDescription? = null
    private var boostStrokeBusy = false
    private var pendingBoostEnd = false
    private var boostElapsedMs = 0L

    // حالة لوحة التحكم والمثلث
    private var panelExpanded = false
    private var tapCount = 0
    private var lastTapTime = 0L

    // FPS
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

        createTriangleOverlay()
        createTargetOverlay()
        createTriggerOverlay()
        createBoostPadOverlay()
        createFpsOverlay()
        startFpsCounter()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    private fun screenSize(): Pair<Int, Int> {
        val dm = resources.displayMetrics
        return Pair(dm.widthPixels, dm.heightPixels)
    }

    private fun dpToPx(dp: Int): Int {
        return (dp * resources.displayMetrics.density).toInt()
    }

    // ================= المثلث المقلوب =================
    private fun createTriangleOverlay() {
        val size = dpToPx(triangleSizeDp)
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
            x = 180
            y = 60
        }

        view.setOnTouchListener(object : View.OnTouchListener {
            private var initX = 0
            private var initY = 0
            private var downRawX = 0f
            private var downRawY = 0f
            private var moved = false

            override fun onTouch(v: View?, event: MotionEvent?): Boolean {
                if (event == null || v == null) return false
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initX = params.x
                        initY = params.y
                        downRawX = event.rawX
                        downRawY = event.rawY
                        moved = false
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - downRawX
                        val dy = event.rawY - downRawY
                        if (abs(dx) > 12f || abs(dy) > 12f) moved = true
                        val (sw, sh) = screenSize()
                        params.x = (initX + dx.toInt()).coerceIn(0, max(0, sw - v.width))
                        params.y = (initY + dy.toInt()).coerceIn(0, max(0, sh - v.height))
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

    private fun updateTriangleSize(newDp: Int) {
        triangleSizeDp = newDp
        val size = dpToPx(newDp)
        triangleParams?.let { p ->
            p.width = size
            p.height = size
            triangleView?.let { windowManager.updateViewLayout(it, p) }
        }
    }

    // ================= علامة الهدف (مكان النقر) =================
    private fun createTargetOverlay() {
        val size = dpToPx(targetSizeDp)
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
                canvas.drawLine(cx - width * 0.25f, cy, cx + width * 0.25f, cy, paint)
                canvas.drawLine(cx, cy - width * 0.25f, cx, cy + width * 0.25f, paint)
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
            x = 350
            y = 300
            alpha = autoClickAlpha
        }

        view.setOnTouchListener(object : View.OnTouchListener {
            private var initX = 0
            private var initY = 0
            private var downRawX = 0f
            private var downRawY = 0f

            override fun onTouch(v: View?, event: MotionEvent?): Boolean {
                if (event == null || v == null) return false
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initX = params.x
                        initY = params.y
                        downRawX = event.rawX
                        downRawY = event.rawY
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - downRawX
                        val dy = event.rawY - downRawY
                        val (sw, sh) = screenSize()
                        params.x = (initX + dx.toInt()).coerceIn(0, max(0, sw - v.width))
                        params.y = (initY + dy.toInt()).coerceIn(0, max(0, sh - v.height))
                        windowManager.updateViewLayout(v, params)
                        return true
                    }
                }
                return false
            }
        })

        targetView = view
        targetParams = params
        windowManager.addView(view, params)
    }

    private fun getTargetCenter(): Pair<Float, Float> {
        val v = targetView
        if (v != null) {
            val loc = IntArray(2)
            v.getLocationOnScreen(loc)
            return Pair(loc[0] + v.width / 2f, loc[1] + v.height / 2f)
        }
        val (sw, sh) = screenSize()
        return Pair(sw / 2f, sh / 2f)
    }

    // ================= زر النقر المتكرر (اضغط باستمرار) =================
    private fun createTriggerOverlay() {
        val size = dpToPx(triggerSizeDp)
        val tv = TextView(this).apply {
            text = "🔥"
            textSize = 24f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#00A86B"))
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
            x = 80
            y = 500
            alpha = autoClickAlpha
        }

        tv.setOnTouchListener(object : View.OnTouchListener {
            private var initX = 0
            private var initY = 0
            private var downRawX = 0f
            private var downRawY = 0f
            private var moved = false

            override fun onTouch(v: View?, event: MotionEvent?): Boolean {
                if (event == null || v == null) return false
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initX = params.x
                        initY = params.y
                        downRawX = event.rawX
                        downRawY = event.rawY
                        moved = false
                        startHoldingClick()
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - downRawX
                        val dy = event.rawY - downRawY
                        if (abs(dx) > 45f || abs(dy) > 45f) {
                            if (!moved) {
                                moved = true
                                stopHoldingClick()
                            }
                            val (sw, sh) = screenSize()
                            params.x = (initX + dx.toInt()).coerceIn(0, max(0, sw - v.width))
                            params.y = (initY + dy.toInt()).coerceIn(0, max(0, sh - v.height))
                            windowManager.updateViewLayout(v, params)
                        }
                        return true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        stopHoldingClick()
                        return true
                    }
                }
                return false
            }
        })

        triggerView = tv
        triggerParams = params
        windowManager.addView(tv, params)
    }

    private fun updateTriggerSize(newDp: Int) {
        triggerSizeDp = newDp
        val size = dpToPx(newDp)
        triggerParams?.let { p ->
            p.width = size
            p.height = size
            triggerView?.let { windowManager.updateViewLayout(it, p) }
        }
    }

    private fun setTriggerVisual(firing: Boolean) {
        triggerView?.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (firing) Color.parseColor("#C62828") else Color.parseColor("#00A86B"))
        }
    }

    // ================= محرك النقرات المتسلسل (بدون كراش) =================
    private fun dispatchSingleClick(durationMs: Long, onDone: () -> Unit) {
        if (isGestureBusy) {
            mainHandler.postDelayed({ dispatchSingleClick(durationMs, onDone) }, 10L)
            return
        }
        isGestureBusy = true
        val (cx, cy) = getTargetCenter()
        val path = Path().apply { moveTo(cx, cy) }
        val stroke = StrokeDescription(path, 0L, durationMs.coerceAtLeast(1L))
        val gesture = GestureDescription.Builder().addStroke(stroke).build()

        val callback = object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                isGestureBusy = false
                onDone()
            }
            override fun onCancelled(gestureDescription: GestureDescription?) {
                isGestureBusy = false
                onDone()
            }
        }

        try {
            dispatchGesture(gesture, callback, mainHandler)
        } catch (_: Exception) {
            isGestureBusy = false
        }
    }

    private fun startHoldingClick() {
        if (holdingTrigger) return
        holdingTrigger = true
        setTriggerVisual(true)
        pendingClickRunnable?.let { mainHandler.removeCallbacks(it) }
        fireAutoClickStep()
    }

    private fun fireAutoClickStep() {
        if (!holdingTrigger) return
        dispatchSingleClick(1L) {
            if (holdingTrigger) {
                val r = Runnable { fireAutoClickStep() }
                pendingClickRunnable = r
                mainHandler.postDelayed(r, autoClickIntervalMs.coerceAtLeast(15L))
            }
        }
    }

    private fun stopHoldingClick() {
        holdingTrigger = false
        pendingClickRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingClickRunnable = null
        setTriggerVisual(false)
    }

    // ================= الماكرو =================
    private fun runMacro() {
        if (isMacroRunning) return
        if (macroCount <= 0) return
        stopHoldingClick()
        isMacroRunning = true
        macroRemaining = macroCount
        fireMacroStep()
    }

    private fun fireMacroStep() {
        if (!isMacroRunning || macroRemaining <= 0) {
            isMacroRunning = false
            return
        }
        macroRemaining--
        dispatchSingleClick(15L) {
            if (isMacroRunning && macroRemaining > 0) {
                mainHandler.postDelayed({ fireMacroStep() }, 20L)
            } else {
                isMacroRunning = false
            }
        }
    }

    // ================= باد مسرع المحاور X/Y =================
    private fun createBoostPadOverlay() {
        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 24f
                setColor(Color.parseColor("#5500E5FF"))
                setStroke(4, Color.parseColor("#00E5FF"))
            }
        }

        val handle = TextView(this).apply {
            text = "✥ مسرع X/Y"
            textSize = 11f
            setTextColor(Color.WHITE)
            gravity = Gravity.CENTER
            setBackgroundColor(Color.parseColor("#9900E5FF"))
            setPadding(8, 6, 8, 6)
        }

        val touchPad = object : View(this) {
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#22FFFFFF")
                style = Paint.Style.FILL
            }

            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                canvas.drawCircle(width / 2f, height / 2f, min(width, height) * 0.35f, paint)
            }
        }

        touchPad.setOnTouchListener(object : View.OnTouchListener {
            override fun onTouch(v: View?, event: MotionEvent?): Boolean {
                if (event == null || v == null) return false
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        padTouching = true
                        padLastX = event.rawX
                        padLastY = event.rawY
                        padPendingDx = 0f
                        padPendingDy = 0f
                        val (sw, sh) = screenSize()
                        padAimX = sw / 2f
                        padAimY = sh / 2f
                        activeStroke = null
                        boostStrokeBusy = false
                        pendingBoostEnd = false
                        boostElapsedMs = 0L
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        if (!boostPadEnabled) return true
                        val dx = event.rawX - padLastX
                        val dy = event.rawY - padLastY
                        padLastX = event.rawX
                        padLastY = event.rawY
                        if (dx == 0f && dy == 0f) return true

                        // مضاعفة الحركة حسب X و Y
                        padPendingDx += dx * (xAxisValue * 0.5f)
                        padPendingDy += dy * (yAxisValue * 0.5f)
                        sendBoostStep()
                        return true
                    }
                    MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                        padTouching = false
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O && activeStroke != null) {
                            if (boostStrokeBusy) {
                                pendingBoostEnd = true
                            } else {
                                finishBoostStroke()
                            }
                        } else {
                            activeStroke = null
                        }
                        return true
                    }
                }
                return false
            }
        })

        val padHeight = dpToPx(padSizeDp)
        container.addView(handle, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, dpToPx(26)))
        container.addView(touchPad, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, padHeight - dpToPx(26)))

        val params = WindowManager.LayoutParams(
            dpToPx(padSizeDp), dpToPx(padSizeDp),
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            else
                WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 40
            y = 700
        }

        // سحب الباد من المقبض العلوي
        handle.setOnTouchListener(object : View.OnTouchListener {
            private var initX = 0
            private var initY = 0
            private var downRawX = 0f
            private var downRawY = 0f

            override fun onTouch(v: View?, event: MotionEvent?): Boolean {
                if (event == null || v == null) return false
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initX = params.x
                        initY = params.y
                        downRawX = event.rawX
                        downRawY = event.rawY
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - downRawX
                        val dy = event.rawY - downRawY
                        val (sw, sh) = screenSize()
                        params.x = (initX + dx.toInt()).coerceIn(0, max(0, sw - params.width))
                        params.y = (initY + dy.toInt()).coerceIn(0, max(0, sh - params.height))
                        windowManager.updateViewLayout(container, params)
                        return true
                    }
                }
                return false
            }
        })

        boostPadContainer = container
        boostPadTouchView = touchPad
        padParams = params
        container.visibility = View.GONE
        windowManager.addView(container, params)
    }

    private fun updatePadSize(newDp: Int) {
        padSizeDp = newDp
        val size = dpToPx(newDp)
        padParams?.let { p ->
            p.width = size
            p.height = size
            boostPadContainer?.let { windowManager.updateViewLayout(it, p) }
        }
        boostPadTouchView?.layoutParams = LinearLayout.LayoutParams(
            LinearLayout.LayoutParams.MATCH_PARENT,
            size - dpToPx(26)
        )
    }

    private fun sendBoostStep() {
        if (!padTouching || !boostPadEnabled || boostStrokeBusy) return
        if (abs(padPendingDx) < 0.5f && abs(padPendingDy) < 0.5f) return

        val stepX = padPendingDx
        val stepY = padPendingDy
        padPendingDx = 0f
        padPendingDy = 0f

        val (sw, sh) = screenSize()
        val newX = (padAimX + stepX).coerceIn(1f, sw - 1f)
        val newY = (padAimY + stepY).coerceIn(1f, sh - 1f)
        val path = Path().apply {
            moveTo(padAimX, padAimY)
            lineTo(newX, newY)
        }
        padAimX = newX
        padAimY = newY

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val prev = activeStroke
            val duration = 20L
            val stroke = try {
                if (prev == null) {
                    boostElapsedMs = 0L
                    StrokeDescription(path, 0L, duration, true)
                } else {
                    prev.continueStroke(path, boostElapsedMs, duration, true)
                }
            } catch (_: Exception) {
                null
            }

            if (stroke == null) return

            activeStroke = stroke
            boostElapsedMs += duration
            boostStrokeBusy = true

            val gesture = GestureDescription.Builder().addStroke(stroke).build()
            try {
                dispatchGesture(gesture, object : GestureResultCallback() {
                    override fun onCompleted(gestureDescription: GestureDescription?) {
                        boostStrokeBusy = false
                        if (pendingBoostEnd) {
                            finishBoostStroke()
                        } else if (padTouching) {
                            sendBoostStep()
                        }
                    }

                    override fun onCancelled(gestureDescription: GestureDescription?) {
                        boostStrokeBusy = false
                        activeStroke = null
                    }
                }, mainHandler)
            } catch (_: Exception) {
                boostStrokeBusy = false
            }
        } else {
            val gesture = GestureDescription.Builder()
                .addStroke(StrokeDescription(path, 0L, 20L))
                .build()
            try { dispatchGesture(gesture, null, null) } catch (_: Exception) {}
        }
    }

    private fun finishBoostStroke() {
        pendingBoostEnd = false
        val prev = activeStroke ?: return
        val endPath = Path().apply {
            moveTo(padAimX, padAimY)
            lineTo(padAimX, padAimY)
        }
        val endStroke = try {
            prev.continueStroke(endPath, boostElapsedMs, 1L, false)
        } catch (_: Exception) {
            null
        }
        activeStroke = null
        boostElapsedMs = 0L
        if (endStroke != null) {
            val gesture = GestureDescription.Builder().addStroke(endStroke).build()
            try { dispatchGesture(gesture, null, null) } catch (_: Exception) {}
        }
    }

    // ================= عداد FPS =================
    private fun createFpsOverlay() {
        val tv = TextView(this).apply {
            text = "FPS: --"
            setTextColor(Color.parseColor("#FFEB3B"))
            textSize = 13f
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

    // ================= لوحة التحكم (قابلة للسحب والتمرير) =================
    private fun togglePanel() {
        if (panelExpanded) closePanel() else openPanel()
    }

    private fun openPanel() {
        if (panelContainer != null) return
        panelExpanded = true

        val (sw, sh) = screenSize()
        val panelWidth = min((sw * 0.86f).toInt(), dpToPx(330))
        val scrollHeight = (sh * 0.72f).toInt()

        val container = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = 24f
                setColor(Color.parseColor("#F00D0D0D"))
                setStroke(2, Color.parseColor("#00E5FF"))
            }
        }

        val header = TextView(this).apply {
            text = "✥ Games Plus Control (اسحبني)"
            setTextColor(Color.parseColor("#00E5FF"))
            textSize = 15f
            gravity = Gravity.CENTER
            setPadding(16, 16, 16, 16)
            setBackgroundColor(Color.parseColor("#CC111A2C"))
        }

        val params = WindowManager.LayoutParams(
            panelWidth,
            WindowManager.LayoutParams.WRAP_CONTENT,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            else
                WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = (sw - panelWidth) / 2
            y = 140
        }

        header.setOnTouchListener(object : View.OnTouchListener {
            private var initX = 0
            private var initY = 0
            private var downRawX = 0f
            private var downRawY = 0f

            override fun onTouch(v: View?, event: MotionEvent?): Boolean {
                if (event == null || v == null) return false
                when (event.action) {
                    MotionEvent.ACTION_DOWN -> {
                        initX = params.x
                        initY = params.y
                        downRawX = event.rawX
                        downRawY = event.rawY
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - downRawX
                        val dy = event.rawY - downRawY
                        params.x = (initX + dx.toInt()).coerceIn(0, max(0, sw - panelWidth))
                        params.y = (initY + dy.toInt()).coerceIn(0, max(0, sh - 200))
                        windowManager.updateViewLayout(container, params)
                        return true
                    }
                }
                return false
            }
        })

        val scroll = ScrollView(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                scrollHeight
            )
        }

        val content = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(20, 16, 20, 20)
        }

        fun addLabel(text: String) {
            content.addView(TextView(this).apply {
                this.text = text
                setTextColor(Color.WHITE)
                textSize = 13f
                setPadding(0, 10, 0, 4)
            })
        }

        fun addSeekBar(maxVal: Int, progressVal: Int, onChange: (Int) -> Unit) {
            val sb = SeekBar(this).apply {
                max = maxVal
                progress = progressVal
            }
            sb.setOnSeekBarChangeListener(object : SeekBar.OnSeekBarChangeListener {
                override fun onProgressChanged(seekBar: SeekBar?, progress: Int, fromUser: Boolean) {
                    onChange(progress)
                }
                override fun onStartTrackingTouch(seekBar: SeekBar?) {}
                override fun onStopTrackingTouch(seekBar: SeekBar?) {}
            })
            content.addView(sb)
        }

        addLabel("💡 اضغط باستمرار على زر 🔥 للنقر المتكرر، وارفع إصبعك للإيقاف")

        val speedLabel = TextView(this).apply {
            text = "سرعة النقر: $autoClickIntervalMs ms"
            setTextColor(Color.WHITE)
            textSize = 13f
            setPadding(0, 10, 0, 4)
        }
        content.addView(speedLabel)
        addSeekBar(285, (autoClickIntervalMs - 15).toInt().coerceIn(0, 285)) { progress ->
            autoClickIntervalMs = (progress + 15).toLong()
            speedLabel.text = "سرعة النقر: $autoClickIntervalMs ms"
        }

        val alphaLabel = TextView(this).apply {
            text = "الشفافية: ${(autoClickAlpha * 100).toInt()}%"
            setTextColor(Color.WHITE)
            textSize = 13f
            setPadding(0, 10, 0, 4)
        }
        content.addView(alphaLabel)
        addSeekBar(100, (autoClickAlpha * 100).toInt().coerceIn(10, 100)) { progress ->
            autoClickAlpha = progress.coerceAtLeast(10) / 100f
            alphaLabel.text = "الشفافية: ${progress.coerceAtLeast(10)}%"
            targetView?.alpha = autoClickAlpha
            triggerView?.alpha = autoClickAlpha
        }

        val triLabel = TextView(this).apply {
            text = "حجم المثلث: $triangleSizeDp dp"
            setTextColor(Color.WHITE)
            textSize = 13f
            setPadding(0, 10, 0, 4)
        }
        content.addView(triLabel)
        addSeekBar(80, (triangleSizeDp - 20).coerceIn(0, 80)) { progress ->
            val newSize = progress + 20
            triLabel.text = "حجم المثلث: $newSize dp"
            updateTriangleSize(newSize)
        }

        val trigLabel = TextView(this).apply {
            text = "حجم زر النقر: $triggerSizeDp dp"
            setTextColor(Color.WHITE)
            textSize = 13f
            setPadding(0, 10, 0, 4)
        }
        content.addView(trigLabel)
        addSeekBar(80, (triggerSizeDp - 40).coerceIn(0, 80)) { progress ->
            val newSize = progress + 40
            trigLabel.text = "حجم زر النقر: $newSize dp"
            updateTriggerSize(newSize)
        }

        val macroLabel = TextView(this).apply {
            text = "عدد نقرات الماكرو: $macroCount"
            setTextColor(Color.WHITE)
            textSize = 13f
            setPadding(0, 10, 0, 4)
        }
        content.addView(macroLabel)
        addSeekBar(50, macroCount.coerceIn(1, 50)) { progress ->
            macroCount = progress.coerceAtLeast(1)
            macroLabel.text = "عدد نقرات الماكرو: $macroCount"
        }

        val btnMacro = Button(this).apply {
            text = "ماكرو"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#D81B60"))
        }
        btnMacro.setOnClickListener { runMacro() }
        content.addView(btnMacro)

        val btnBoostPad = Button(this).apply {
            text = if (boostPadEnabled) "إيقاف مسرع المحاور X/Y" else "تفعيل مسرع المحاور X/Y"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#00E5FF"))
        }
        btnBoostPad.setOnClickListener {
            boostPadEnabled = !boostPadEnabled
            boostPadContainer?.visibility = if (boostPadEnabled) View.VISIBLE else View.GONE
            btnBoostPad.text = if (boostPadEnabled) "إيقاف مسرع المحاور X/Y" else "تفعيل مسرع المحاور X/Y"
        }
        content.addView(btnBoostPad)

        val padSizeLabel = TextView(this).apply {
            text = "حجم مسرع المحاور: $padSizeDp dp"
            setTextColor(Color.WHITE)
            textSize = 13f
            setPadding(0, 10, 0, 4)
        }
        content.addView(padSizeLabel)
        addSeekBar(140, (padSizeDp - 100).coerceIn(0, 140)) { progress ->
            val newSize = progress + 100
            padSizeLabel.text = "حجم مسرع المحاور: $newSize dp"
            updatePadSize(newSize)
        }

        val xLabel = TextView(this).apply {
            text = "المحور العرضي X: $xAxisValue"
            setTextColor(Color.WHITE)
            textSize = 13f
            setPadding(0, 10, 0, 4)
        }
        content.addView(xLabel)
        addSeekBar(19, (xAxisValue - 1).coerceIn(0, 19)) { progress ->
            xAxisValue = progress + 1
            xLabel.text = "المحور العرضي X: $xAxisValue"
        }

        val yLabel = TextView(this).apply {
            text = "المحور الطولي Y: $yAxisValue"
            setTextColor(Color.WHITE)
            textSize = 13f
            setPadding(0, 10, 0, 4)
        }
        content.addView(yLabel)
        addSeekBar(19, (yAxisValue - 1).coerceIn(0, 19)) { progress ->
            yAxisValue = progress + 1
            yLabel.text = "المحور الطولي Y: $yAxisValue"
        }

        val btnClean = Button(this).apply {
            text = "تنظيف الخلفية والتعزيز"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#43A047"))
        }
        btnClean.setOnClickListener { safeCleanBackground() }
        content.addView(btnClean)

        val btnStopApp = Button(this).apply {
            text = "إيقاف التطبيق"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#B71C1C"))
        }
        btnStopApp.setOnClickListener { stopServiceAndOverlays() }
        content.addView(btnStopApp)

        val btnClose = Button(this).apply {
            text = "إغلاق اللوحة"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#424242"))
        }
        btnClose.setOnClickListener { closePanel() }
        content.addView(btnClose)

        scroll.addView(content)
        container.addView(header)
        container.addView(scroll)

        panelContainer = container
        panelParams = params
        windowManager.addView(container, params)
    }

    private fun closePanel() {
        panelContainer?.let { try { windowManager.removeView(it) } catch (_: Exception) {} }
        panelContainer = null
        panelExpanded = false
    }

    private fun safeCleanBackground() {
        try {
            val am = getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
            val processes = am.runningAppProcesses ?: return
            for (p in processes) {
                if (p.pid == android.os.Process.myPid()) continue
                if (p.processName == packageName) continue
                if (p.processName == "com.dts.freefireth" || p.processName == "com.dts.freefiremax") continue
                if (p.processName.startsWith("android") || p.processName.startsWith("com.android.")) continue
                if (p.importance <= ActivityManager.RunningAppProcessInfo.IMPORTANCE_VISIBLE) continue
                try { am.killBackgroundProcesses(p.processName) } catch (_: Exception) {}
            }
        } catch (_: Exception) {}
        System.gc()
    }

    private fun stopServiceAndOverlays() {
        holdingTrigger = false
        isMacroRunning = false
        pendingClickRunnable?.let { mainHandler.removeCallbacks(it) }
        closePanel()
        try { triangleView?.let { windowManager.removeView(it) } } catch (_: Exception) {}
        try { targetView?.let { windowManager.removeView(it) } } catch (_: Exception) {}
        try { triggerView?.let { windowManager.removeView(it) } } catch (_: Exception) {}
        try { boostPadContainer?.let { windowManager.removeView(it) } } catch (_: Exception) {}
        try { fpsView?.let { windowManager.removeView(it) } } catch (_: Exception) {}
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            disableSelf()
        } else {
            stopSelf()
        }
    }

    override fun onDestroy() {
        super.onDestroy()
        holdingTrigger = false
        isMacroRunning = false
        pendingClickRunnable?.let { mainHandler.removeCallbacks(it) }
        closePanel()
        try { triangleView?.let { windowManager.removeView(it) } } catch (_: Exception) {}
        try { targetView?.let { windowManager.removeView(it) } } catch (_: Exception) {}
        try { triggerView?.let { windowManager.removeView(it) } } catch (_: Exception) {}
        try { boostPadContainer?.let { windowManager.removeView(it) } } catch (_: Exception) {}
        try { fpsView?.let { windowManager.removeView(it) } } catch (_: Exception) {}
    }
}
