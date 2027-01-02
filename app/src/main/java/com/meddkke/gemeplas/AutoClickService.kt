package com.meddkke.gemeplas

import android.accessibilityservice.AccessibilityService
import android.accessibilityservice.AccessibilityService.GestureResultCallback
import android.accessibilityservice.GestureDescription
import android.accessibilityservice.GestureDescription.StrokeDescription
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
import android.view.Gravity
import android.view.InputDevice
import android.view.MotionEvent
import android.view.View
import android.view.WindowManager
import android.view.accessibility.AccessibilityEvent
import android.widget.Button
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.SeekBar
import android.widget.TextView
import android.widget.Toast
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

class AutoClickService : AccessibilityService() {

    private lateinit var windowManager: WindowManager
    private val mainHandler = Handler(Looper.getMainLooper())

    private var triangleView: View? = null
    private var targetView: View? = null
    private var triggerView: TextView? = null
    private var panelContainer: LinearLayout? = null

    private var triangleParams: WindowManager.LayoutParams? = null
    private var targetParams: WindowManager.LayoutParams? = null
    private var triggerParams: WindowManager.LayoutParams? = null

    private var triangleSizeDp = 48
    private var triggerSizeDp = 76
    private var targetSizeDp = 56

    private var clickIntervalMs = 40L
    private var clickDurationMs = 25L
    private var targetAlpha = 0.85f
    private var triggerAlpha = 0.9f

    private var isHolding = false
    private var isDispatching = false
    private var dispatchToken = 0

    private var physicalTouchDeviceId = -1
    private var triggerPointerId = -1

    private var pendingHoldRunnable: Runnable? = null
    private var holdLoopRunnable: Runnable? = null

    private var panelExpanded = false
    private var tapCount = 0
    private var lastTapTime = 0L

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

        if (Build.VERSION.SDK_INT >= 34) {
            try {
                setMotionEventSources(InputDevice.SOURCE_TOUCHSCREEN)
            } catch (_: Exception) {}
        }

        createTriangleOverlay()
        createTargetOverlay()
        createTriggerOverlay()
        Toast.makeText(this, "خدمة النقر جاهزة ✓", Toast.LENGTH_SHORT).show()
    }

    override fun onAccessibilityEvent(event: AccessibilityEvent?) {}
    override fun onInterrupt() {}

    // تتبع اللمس الفيزيائي للإصبع اللي ضاغط على زر التشغيل (حتى بعد إلغاء ACTION_CANCEL)
    override fun onMotionEvent(event: MotionEvent?) {
        if (event == null || !isHolding) return
        if (event.deviceId != physicalTouchDeviceId) return
        if (triggerPointerId < 0) return

        val action = event.actionMasked
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_POINTER_UP) {
            val idx = event.actionIndex
            val pid = event.getPointerId(idx)
            if (pid == triggerPointerId) {
                stopHolding()
            }
        }
    }

    private fun screenSize(): Pair<Int, Int> {
        val dm = resources.displayMetrics
        return Pair(dm.widthPixels, dm.heightPixels)
    }

    private fun dpToPx(dp: Int): Int {
        return (dp * resources.displayMetrics.density).toInt()
    }

    // ============ المثلث (كبستان لفتح اللوحة) ============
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
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 160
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
                        if (abs(dx) > 10f || abs(dy) > 10f) moved = true
                        val (sw, sh) = screenSize()
                        params.x = (initX + dx.toInt()).coerceIn(0, max(0, sw - v.width))
                        params.y = (initY + dy.toInt()).coerceIn(0, max(0, sh - v.height))
                        windowManager.updateViewLayout(v, params)
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        if (!moved) {
                            val now = System.currentTimeMillis()
                            if (now - lastTapTime < 500) tapCount++ else tapCount = 1
                            lastTapTime = now
                            if (tapCount >= 2) {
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

    // ============ علامة التنفيذ 🎯 (قابلة للسحب وقت الخمول، وغير قابلة للمس وقت النقر) ============
    private fun createTargetOverlay() {
        val size = dpToPx(targetSizeDp)
        val view = object : View(this) {
            private val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply {
                color = Color.parseColor("#FF4081")
                strokeWidth = 5f
                style = Paint.Style.STROKE
            }

            override fun onDraw(canvas: Canvas) {
                super.onDraw(canvas)
                val cx = width / 2f
                val cy = height / 2f
                canvas.drawCircle(cx, cy, width * 0.38f, paint)
                canvas.drawLine(cx - width * 0.22f, cy, cx + width * 0.22f, cy, paint)
                canvas.drawLine(cx, cy - width * 0.22f, cx, cy + width * 0.22f, paint)
            }
        }

        val params = WindowManager.LayoutParams(
            size, size,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            else
                WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 320
            y = 300
            alpha = targetAlpha
        }

        view.setOnTouchListener(object : View.OnTouchListener {
            private var initX = 0
            private var initY = 0
            private var downRawX = 0f
            private var downRawY = 0f

            override fun onTouch(v: View?, event: MotionEvent?): Boolean {
                if (event == null || v == null) return false
                if (isHolding) return false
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

    private fun setTargetTouchable(touchable: Boolean) {
        val p = targetParams ?: return
        val v = targetView ?: return
        p.flags = if (touchable) {
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
        } else {
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCHABLE
        }
        try {
            windowManager.updateViewLayout(v, p)
        } catch (_: Exception) {}
    }

    private fun moveTargetBy(dx: Int, dy: Int) {
        val p = targetParams ?: return
        val v = targetView ?: return
        val (sw, sh) = screenSize()
        p.x = (p.x + dx).coerceIn(0, max(0, sw - v.width))
        p.y = (p.y + dy).coerceIn(0, max(0, sh - v.height))
        try {
            windowManager.updateViewLayout(v, p)
        } catch (_: Exception) {}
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

    // ============ زر التشغيل 🔥 (اضغط باستمرار = نقر، ارفع إصبعك = يوقف فوراً) ============
    private fun createTriggerOverlay() {
        val size = dpToPx(triggerSizeDp)
        val tv = TextView(this).apply {
            text = "🔥"
            textSize = 26f
            gravity = Gravity.CENTER
            setTextColor(Color.WHITE)
            background = GradientDrawable().apply {
                shape = GradientDrawable.OVAL
                setColor(Color.parseColor("#00A86B"))
            }
            alpha = triggerAlpha
        }

        val params = WindowManager.LayoutParams(
            size, size,
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O)
                WindowManager.LayoutParams.TYPE_ACCESSIBILITY_OVERLAY
            else
                WindowManager.LayoutParams.TYPE_PHONE,
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL or
                    WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN,
            PixelFormat.TRANSLUCENT
        ).apply {
            gravity = Gravity.TOP or Gravity.START
            x = 80
            y = 520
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
                        physicalTouchDeviceId = event.deviceId
                        triggerPointerId = event.getPointerId(0)
                        scheduleHoldStart()
                        return true
                    }
                    MotionEvent.ACTION_MOVE -> {
                        val dx = event.rawX - downRawX
                        val dy = event.rawY - downRawY
                        if (abs(dx) > 14f || abs(dy) > 14f) {
                            if (!moved) {
                                moved = true
                                cancelPendingHold()
                                if (isHolding) stopHolding()
                            }
                            val (sw, sh) = screenSize()
                            params.x = (initX + dx.toInt()).coerceIn(0, max(0, sw - v.width))
                            params.y = (initY + dy.toInt()).coerceIn(0, max(0, sh - v.height))
                            windowManager.updateViewLayout(v, params)
                        }
                        return true
                    }
                    MotionEvent.ACTION_UP -> {
                        cancelPendingHold()
                        if (isHolding) {
                            stopHolding()
                        }
                        return true
                    }
                    MotionEvent.ACTION_CANCEL -> {
                        // إذا صار إلغاء بسبب dispatchGesture، لا نوقف إذا كنا نضغط فعلاً
                        if (isHolding) {
                            return true
                        }
                        cancelPendingHold()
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

    private fun scheduleHoldStart() {
        cancelPendingHold()
        val r = Runnable {
            if (!isHolding) {
                startHolding()
            }
        }
        pendingHoldRunnable = r
        mainHandler.postDelayed(r, 120L)
    }

    private fun cancelPendingHold() {
        pendingHoldRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingHoldRunnable = null
    }

    private fun setTriggerState(active: Boolean) {
        triggerView?.text = if (active) "■" else "🔥"
        triggerView?.background = GradientDrawable().apply {
            shape = GradientDrawable.OVAL
            setColor(if (active) Color.parseColor("#C62828") else Color.parseColor("#00A86B"))
        }
    }

    // ============ محرك النقر الآمن والسريع ============
    private fun dispatchClickOnce(onDone: () -> Unit) {
        if (isDispatching) {
            onDone()
            return
        }
        isDispatching = true
        dispatchToken++
        val myToken = dispatchToken

        val (cx, cy) = getTargetCenter()
        val path = Path().apply { moveTo(cx, cy) }
        val stroke = StrokeDescription(path, 0L, clickDurationMs.coerceAtLeast(15L))
        val gesture = GestureDescription.Builder().addStroke(stroke).build()

        val cb = object : GestureResultCallback() {
            override fun onCompleted(gestureDescription: GestureDescription?) {
                if (myToken == dispatchToken) {
                    isDispatching = false
                    onDone()
                }
            }
            override fun onCancelled(gestureDescription: GestureDescription?) {
                if (myToken == dispatchToken) {
                    isDispatching = false
                    onDone()
                }
            }
        }

        // حماية من تعليق النظام إذا ما وصل رد
        mainHandler.postDelayed({
            if (myToken == dispatchToken && isDispatching) {
                dispatchToken++
                isDispatching = false
                onDone()
            }
        }, 120L)

        try {
            dispatchGesture(gesture, cb, mainHandler)
        } catch (_: Exception) {
            if (myToken == dispatchToken) {
                isDispatching = false
                onDone()
            }
        }
    }

    private fun startHolding() {
        if (isHolding) return
        isHolding = true
        setTriggerState(true)
        setTargetTouchable(false) // مهم جداً: النقر يمر للعبة

        val loop = object : Runnable {
            override fun run() {
                if (!isHolding) return
                dispatchClickOnce {
                    if (isHolding) {
                        mainHandler.postDelayed(this, clickIntervalMs.coerceAtLeast(20L))
                    }
                }
            }
        }
        holdLoopRunnable = loop
        mainHandler.post(loop)
    }

    private fun stopHolding() {
        if (!isHolding) return
        isHolding = false
        cancelPendingHold()
        holdLoopRunnable?.let { mainHandler.removeCallbacks(it) }
        holdLoopRunnable = null
        dispatchToken++
        isDispatching = false
        setTriggerState(false)
        setTargetTouchable(true)
        triggerPointerId = -1
    }

    // ============ لوحة التحكم ============
    private fun togglePanel() {
        if (panelExpanded) closePanel() else openPanel()
    }

    private fun openPanel() {
        if (panelContainer != null) return
        panelExpanded = true

        val (sw, sh) = screenSize()
        val panelWidth = min((sw * 0.86f).toInt(), dpToPx(340))
        val scrollHeight = (sh * 0.65f).toInt()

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
            WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE or
                    WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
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

        addLabel("اضغط باستمرار على 🔥 للنقر السريع، وارفع إصبعك للإيقاف الفوري. اسحب 🎯 و 🔥 لأي مكان.")

        val speedLabel = TextView(this).apply {
            text = "سرعة النقر: $clickIntervalMs ms"
            setTextColor(Color.WHITE)
            textSize = 13f
            setPadding(0, 10, 0, 4)
        }
        content.addView(speedLabel)
        addSeekBar(180, (clickIntervalMs - 20).toInt().coerceIn(0, 180)) { progress ->
            clickIntervalMs = (progress + 20).toLong()
            speedLabel.text = "سرعة النقر: $clickIntervalMs ms"
        }

        val targetAlphaLabel = TextView(this).apply {
            text = "شفافية الهدف 🎯: ${(targetAlpha * 100).toInt()}%"
            setTextColor(Color.WHITE)
            textSize = 13f
            setPadding(0, 10, 0, 4)
        }
        content.addView(targetAlphaLabel)
        addSeekBar(100, (targetAlpha * 100).toInt().coerceIn(20, 100)) { progress ->
            targetAlpha = progress.coerceAtLeast(20) / 100f
            targetAlphaLabel.text = "شفافية الهدف 🎯: ${progress.coerceAtLeast(20)}%"
            targetView?.alpha = targetAlpha
        }

        val triggerAlphaLabel = TextView(this).apply {
            text = "شفافية زر التشغيل 🔥: ${(triggerAlpha * 100).toInt()}%"
            setTextColor(Color.WHITE)
            textSize = 13f
            setPadding(0, 10, 0, 4)
        }
        content.addView(triggerAlphaLabel)
        addSeekBar(100, (triggerAlpha * 100).toInt().coerceIn(20, 100)) { progress ->
            triggerAlpha = progress.coerceAtLeast(20) / 100f
            triggerAlphaLabel.text = "شفافية زر التشغيل 🔥: ${progress.coerceAtLeast(20)}%"
            triggerView?.alpha = triggerAlpha
        }

        val triLabel = TextView(this).apply {
            text = "حجم المثلث: $triangleSizeDp dp"
            setTextColor(Color.WHITE)
            textSize = 13f
            setPadding(0, 10, 0, 4)
        }
        content.addView(triLabel)
        addSeekBar(80, (triangleSizeDp - 24).coerceIn(0, 80)) { progress ->
            val newSize = progress + 24
            triangleSizeDp = newSize
            triLabel.text = "حجم المثلث: $newSize dp"
            val px = dpToPx(newSize)
            triangleParams?.let { p ->
                p.width = px
                p.height = px
                triangleView?.let { windowManager.updateViewLayout(it, p) }
            }
        }

        val trigLabel = TextView(this).apply {
            text = "حجم زر التشغيل 🔥: $triggerSizeDp dp"
            setTextColor(Color.WHITE)
            textSize = 13f
            setPadding(0, 10, 0, 4)
        }
        content.addView(trigLabel)
        addSeekBar(80, (triggerSizeDp - 48).coerceIn(0, 80)) { progress ->
            val newSize = progress + 48
            triggerSizeDp = newSize
            trigLabel.text = "حجم زر التشغيل 🔥: $newSize dp"
            val px = dpToPx(newSize)
            triggerParams?.let { p ->
                p.width = px
                p.height = px
                triggerView?.let { windowManager.updateViewLayout(it, p) }
            }
        }

        // تحريك دقيق للهدف 🎯
        addLabel("تحريك دقيق للهدف 🎯 (بكسل):")
        val targetPosLabel = TextView(this).apply {
            val p = targetParams
            text = "X: ${p?.x ?: 0} | Y: ${p?.y ?: 0}"
            setTextColor(Color.parseColor("#FFE082"))
            textSize = 13f
        }
        content.addView(targetPosLabel)

        fun updatePosLabel() {
            val p = targetParams
            targetPosLabel.text = "X: ${p?.x ?: 0} | Y: ${p?.y ?: 0}"
        }

        val nudgeRow1 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        fun addNudge(btnText: String, dx: Int, dy: Int) {
            val b = Button(this).apply {
                text = btnText
                textSize = 14f
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor("#37474F"))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = 4
                }
                setOnClickListener {
                    moveTargetBy(dx, dy)
                    updatePosLabel()
                }
            }
            nudgeRow1.addView(b)
        }
        addNudge("◀ -10", -10, 0)
        addNudge("▲ -10", 0, -10)
        addNudge("▼ +10", 0, 10)
        addNudge("▶ +10", 10, 0)
        content.addView(nudgeRow1)

        val nudgeRow2 = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
        }
        fun addNudge2(btnText: String, dx: Int, dy: Int) {
            val b = Button(this).apply {
                text = btnText
                textSize = 14f
                setTextColor(Color.WHITE)
                setBackgroundColor(Color.parseColor("#455A64"))
                layoutParams = LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1f).apply {
                    marginEnd = 4
                }
                setOnClickListener {
                    moveTargetBy(dx, dy)
                    updatePosLabel()
                }
            }
            nudgeRow2.addView(b)
        }
        addNudge2("◀ -1", -1, 0)
        addNudge2("▲ -1", 0, -1)
        addNudge2("▼ +1", 0, 1)
        addNudge2("▶ +1", 1, 0)
        content.addView(nudgeRow2)

        val btnTest = Button(this).apply {
            text = "اختبار نقرة على الهدف 🎯"
            setTextColor(Color.WHITE)
            setBackgroundColor(Color.parseColor("#00897B"))
        }
        btnTest.setOnClickListener {
            // إخفاء الهدف مؤقتاً وقت الاختبار حتى تمر النقرة
            setTargetTouchable(false)
            dispatchClickOnce {
                mainHandler.postDelayed({
                    if (!isHolding) setTargetTouchable(true)
                }, 80L)
            }
        }
        content.addView(btnTest)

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
        windowManager.addView(container, params)
    }

    private fun closePanel() {
        panelContainer?.let { try { windowManager.removeView(it) } catch (_: Exception) {} }
        panelContainer = null
        panelExpanded = false
    }

    override fun onDestroy() {
        super.onDestroy()
        isHolding = false
        cancelPendingHold()
        holdLoopRunnable?.let { mainHandler.removeCallbacks(it) }
        closePanel()
        try { triangleView?.let { windowManager.removeView(it) } } catch (_: Exception) {}
        try { targetView?.let { windowManager.removeView(it) } } catch (_: Exception) {}
        try { triggerView?.let { windowManager.removeView(it) } } catch (_: Exception) {}
    }
}
