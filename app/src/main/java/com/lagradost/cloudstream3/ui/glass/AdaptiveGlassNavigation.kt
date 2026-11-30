package com.lagradost.cloudstream3.ui.glass

import android.animation.ValueAnimator
import androidx.core.graphics.ColorUtils
import android.content.Context
import android.graphics.Canvas
import android.graphics.Typeface
import android.graphics.drawable.Drawable
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.Shader
import android.os.Build
import android.util.AttributeSet
import android.text.Layout
import android.text.StaticLayout
import android.text.TextPaint
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.view.Choreographer
import android.view.MotionEvent
import android.view.View
import android.view.accessibility.AccessibilityManager
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.R as MaterialR
import kotlin.math.abs
import kotlin.math.roundToInt

/** One stable layout footprint. Only the rendered glass and native item transforms move. */
class AdaptiveGlassNavigation @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = MaterialR.attr.bottomNavigationStyle,
) : BottomNavigationView(context, attrs, defStyleAttr) {
    private val density = resources.displayMetrics.density
    private val gesture = AdaptiveNavScroll(34 * density, 30 * density)
    private val morph = LiquidSpring()
    private val selection = LiquidSpring()
    private val accessibility = context.getSystemService(AccessibilityManager::class.java)
    private val capsule = RectF()
    private val lens = RectF()
    private val clip = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glassMatrix = Matrix()
    private val lensMatrix = Matrix()
    private val glassLight = LinearGradient(0f, 0f, 0f, 1f,
        intArrayOf(0x2BFFFFFF, 0x08101010, 0x28151515), floatArrayOf(0f, .46f, 1f), Shader.TileMode.CLAMP)
    private val lensLight = LinearGradient(0f, 0f, 0f, 1f,
        intArrayOf(0x42FFFFFF, 0x37CCCCCC, 0x26888888), floatArrayOf(0f, .42f, 1f), Shader.TileMode.CLAMP)
    private val frame = Choreographer.FrameCallback(::animate)
    private val touchExplorationListener = AccessibilityManager.TouchExplorationStateChangeListener { enabled ->
        if (enabled) expand()
    }
    private val touchSlop = android.view.ViewConfiguration.get(context).scaledTouchSlop
    private var trackingPointer = false
    private var draggingSelection = false
    private var downX = 0f
    private var downY = 0f
    private var previousX = 0f
    private var previousEventTime = 0L
    private var framePending = false
    private var lastFrame = 0L
    private var frameTime = 0L
    private var targetSelection = Float.NaN
    private var activeScreen = View.NO_ID
    private var adaptive = false
    private val tabs = ArrayList<TabView>(5)
    private val geometry = AdaptiveNavGeometry()
    private var reducedMotion = false
    private var backdrop: View? = null
    private var opticalGlass: OpticalBackdrop? = null
    private val hardwareOptics = context.getSystemService(android.app.ActivityManager::class.java)
        ?.isLowRamDevice != true
    private var opticalUnavailable = false
    private var tint = 0xFF202B39.toInt()
    private var tintFrom = tint
    private var tintTarget = tint
    private var tintStart = 0L

    init {
        background = null
        elevation = 4 * density
        setItemActiveIndicatorEnabled(false)
        setItemHorizontalTranslationEnabled(false)
        itemRippleColor = null
        clipChildren = false

        // Retain the native menu model, presenter and NavController integration.
        // Its private item hierarchy is never used for the visible foreground.
        menuViewGroup.visibility = View.INVISIBLE
        menuViewGroup.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        syncTabs()
    }

    private fun syncTabs() {
        while (tabs.size < menu.size()) {
            val tab = TabView(context)
            addView(tab, tabs.size, FrameLayout.LayoutParams(1, 1))
            tabs.add(tab)
        }
        while (tabs.size > menu.size()) removeView(tabs.removeAt(tabs.lastIndex))
        for (index in tabs.indices) {
            val item = menu.getItem(index)
            tabs[index].bind(item)
        }
    }

    fun setScreen(id: Int, adapts: Boolean, source: View?) {
        if (activeScreen != id || adaptive != adapts) {
            gesture.expand()
            tint = 0xFF202B39.toInt()
            tintFrom = tint
            tintTarget = tint
            tintStart = 0L
        }
        if (backdrop !== source) opticalGlass?.discard()
        activeScreen = id
        adaptive = adapts
        backdrop = source
        reducedMotion = GlassMotion.reduced(context) ||
            (Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled())
        schedule()
    }

    fun setAmbientTint(screen: Int, color: Int) {
        if (activeScreen != screen) return
        val next = ColorUtils.blendARGB(0xFF202B39.toInt(), color, .55f)
        if (next == tintTarget) return
        tintFrom = tint
        tintTarget = next
        tintStart = 0L
        schedule()
    }

    fun onContentScroll(screen: Int, delta: Float, atTop: Boolean) {
        if (!adaptive || screen != activeScreen || !isShown) return
        if (accessibility?.isTouchExplorationEnabled == true) gesture.expand()
        else gesture.accept(delta, atTop)
        schedule()
    }

    fun refreshBackdrop(screen: Int) {
        if (adaptive && screen == activeScreen) schedule()
    }

    fun finishScroll(screen: Int) {
        if (screen == activeScreen) gesture.finishGesture()
    }

    fun expand() {
        gesture.expand()
        schedule()
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        syncTabs()
        updateTarget()
        updateGeometry()
    }

    private fun updateTarget() {
        val next = tabs.indexOfFirst { it.id == selectedItemId }
        if (next < 0 || next.toFloat() == targetSelection) return
        if (!targetSelection.isFinite() || reducedMotion) {
            selection.position = next.toFloat()
            selection.velocity = 0f
        }
        targetSelection = next.toFloat()
        schedule()
    }

    private fun schedule() {
        if (!isShown || !isAttachedToWindow || framePending) return
        framePending = true
        Choreographer.getInstance().postFrameCallback(frame)
    }

    private fun animate(timestamp: Long) {
        framePending = false
        if (!isShown) {
            stopFrames()
            return
        }
        frameTime = timestamp
        val elapsed = if (lastFrame == 0L) 1f / 120 else (timestamp - lastFrame) / 1_000_000_000f
        lastFrame = timestamp
        val compact = gesture.compact && accessibility?.isTouchExplorationEnabled != true
        val morphTarget = if (compact) 1f else 0f
        val moving = settle(morph, morphTarget, elapsed)
        val sliding = !draggingSelection && targetSelection.isFinite() && settle(selection, targetSelection, elapsed)
        if (tint != tintTarget) {
            if (tintStart == 0L) tintStart = timestamp
            val progress = if (reducedMotion) 1f else ((timestamp - tintStart) / 480_000_000f).coerceIn(0f, 1f)
            tint = ColorUtils.blendARGB(tintFrom, tintTarget, progress)
        }
        if (Build.VERSION.SDK_INT >= 35) {
            setRequestedFrameRate(if (moving || sliding) View.REQUESTED_FRAME_RATE_CATEGORY_HIGH
                else View.REQUESTED_FRAME_RATE_CATEGORY_NO_PREFERENCE)
        }
        updateGeometry()
        invalidate()
        if (moving || sliding || tint != tintTarget) schedule() else lastFrame = 0L
    }

    private fun settle(spring: LiquidSpring, target: Float, elapsed: Float): Boolean {
        if (!reducedMotion) spring.step(target, elapsed)
        if (reducedMotion || (abs(spring.position - target) < .002f && abs(spring.velocity) < .04f)) {
            spring.position = target
            spring.velocity = 0f
            return false
        }
        return true
    }

    private fun updateGeometry() {
        if (tabs.isEmpty() || width <= 0 || height <= 0) return
        geometry.update(width.toFloat(), height.toFloat(), density, tabs.size, morph.position, morph.velocity)
        capsule.set(geometry.left, geometry.top, geometry.right, geometry.bottom)
        for (index in tabs.indices) {
            val start = geometry.slotEdge(index)
            val end = geometry.slotEdge(index + 1)
            val tab = visualTab(index)
            tab.place(
                start.roundToInt(), capsule.top.roundToInt(), end.roundToInt(), capsule.bottom.roundToInt(),
                geometry.iconY, geometry.labelY, geometry.labelAlpha, geometry.labelScale,
                geometry.expandedLabelWidth,
            )
        }
    }

    private fun visualTab(index: Int): TabView =
        tabs[if (layoutDirection == View.LAYOUT_DIRECTION_RTL) tabs.lastIndex - index else index]

    override fun dispatchDraw(canvas: Canvas) {
        updateTarget()
        if (capsule.isEmpty || tabs.isEmpty()) {
            super.dispatchDraw(canvas)
            return
        }
        val radius = capsule.height() * .5f
        val selectionStretch = updateLens()
        clip.rewind()
        clip.addRoundRect(capsule, radius, radius, Path.Direction.CW)
        canvas.save()
        canvas.clipPath(clip)
        val source = backdrop
        val behindGlass = if (Build.VERSION.SDK_INT >= 31 && source != null && canvas.isHardwareAccelerated && hardwareOptics && !opticalUnavailable) {
            val optical = opticalGlass ?: runCatching { OpticalBackdrop(context) }
                .onFailure { opticalUnavailable = true }.getOrNull()?.also { opticalGlass = it }
            optical?.draw(canvas, source, this, capsule, lens, frameTime, morph.velocity + selection.velocity * .55f) == true
        } else false
        val graphite = ColorUtils.blendARGB(0xFF1D1D1F.toInt(), tint, .14f)
        paint.color = ColorUtils.setAlphaComponent(graphite, if (behindGlass) 142 else 222)
        canvas.drawRect(capsule, paint)
        glassMatrix.setScale(1f, capsule.height())
        glassMatrix.postTranslate(0f, capsule.top)
        glassLight.setLocalMatrix(glassMatrix)
        paint.shader = glassLight
        paint.color = Color.WHITE
        canvas.drawRect(capsule, paint)
        paint.shader = null
        drawSelection(canvas, selectionStretch)
        canvas.restore()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = .5f * density
        paint.color = 0x32FFFFFF
        canvas.drawRoundRect(capsule, radius, radius, paint)
        paint.style = Paint.Style.FILL
        for (index in tabs.indices) {
            val tab = tabs[index]
            tab.refreshStyle(menu.getItem(index))
        }
        super.dispatchDraw(canvas)
    }

    private fun updateLens(): Float {
        if (tabs.isEmpty() || !targetSelection.isFinite()) {
            lens.setEmpty()
            return 0f
        }
        val index = selection.position.coerceIn(0f, tabs.lastIndex.toFloat())
        val visualIndex = if (layoutDirection == View.LAYOUT_DIRECTION_RTL) tabs.lastIndex - index else index
        val center = capsule.left + (visualIndex + .5f) * capsule.width() / tabs.size
        val stretch = (abs(selection.velocity) * .28f * density).coerceAtMost(12f * density)
        val pad = 4 * density
        val halfWidth = capsule.width() / tabs.size * .45f + stretch
        val direction = if (layoutDirection == View.LAYOUT_DIRECTION_RTL) -1f else 1f
        val sweep = (selection.velocity * direction * .10f * density).coerceIn(-4f * density, 4f * density)
        lens.set(center - halfWidth + sweep, capsule.top + pad + stretch * .12f,
            center + halfWidth + sweep, capsule.bottom - pad - stretch * .12f)
        return stretch
    }

    private fun drawSelection(canvas: Canvas, stretch: Float) {
        if (lens.isEmpty) return
        val radius = lens.height() / 2
        lensMatrix.setScale(1f, lens.height())
        lensMatrix.postTranslate(0f, lens.top)
        lensLight.setLocalMatrix(lensMatrix)
        paint.color = Color.WHITE
        paint.shader = lensLight
        canvas.drawRoundRect(lens, radius, radius, paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = .9f * density
        paint.color = 0x26FFFFFF
        canvas.drawRoundRect(lens, radius, radius, paint)
        if (stretch > density && !reducedMotion) {
            paint.strokeWidth = .65f * density
            paint.color = 0x32E6F5FF
            canvas.drawRoundRect(lens.left - stretch * .32f, lens.top + density,
                lens.right + stretch * .32f, lens.bottom - density, radius, radius, paint)
        }
        paint.style = Paint.Style.FILL
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                if (!capsule.contains(event.x, event.y)) return false
                trackingPointer = accessibility?.isTouchExplorationEnabled != true && !reducedMotion
                downX = event.x
                downY = event.y
                previousX = event.x
                previousEventTime = event.eventTime
            }
            MotionEvent.ACTION_MOVE -> if (trackingPointer && tabs.isNotEmpty()) {
                val dx = abs(event.x - downX)
                if (!draggingSelection && dx > touchSlop && dx > abs(event.y - downY)) {
                    draggingSelection = true
                    MotionEvent.obtain(event).also { cancel ->
                        cancel.action = MotionEvent.ACTION_CANCEL
                        super.dispatchTouchEvent(cancel)
                        cancel.recycle()
                    }
                }
                if (draggingSelection) {
                    val stride = capsule.width() / tabs.size
                    val visual = ((event.x - capsule.left) / stride - .5f).coerceIn(0f, tabs.lastIndex.toFloat())
                    val rtl = layoutDirection == View.LAYOUT_DIRECTION_RTL
                    selection.position = if (rtl) tabs.lastIndex - visual else visual
                    val dt = (event.eventTime - previousEventTime).coerceAtLeast(1)
                    selection.velocity = ((event.x - previousX) / stride * 1_000f / dt *
                        if (rtl) -1f else 1f).coerceIn(-32f, 32f)
                    previousX = event.x
                    previousEventTime = event.eventTime
                    invalidate()
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> {
                trackingPointer = false
                if (draggingSelection) {
                    draggingSelection = false
                    if (event.actionMasked == MotionEvent.ACTION_UP) {
                        tabs.getOrNull(selection.position.roundToInt())?.let { selectedItemId = it.id }
                    }
                    updateTarget()
                    schedule()
                    return true
                }
            }
        }
        return super.dispatchTouchEvent(event)
    }

    private inner class TabView(context: Context) : View(context) {
        private val iconSize = (24 * density).roundToInt()
        private val textPaint = TextPaint(Paint.ANTI_ALIAS_FLAG).apply {
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        private var sourceIcon: Drawable? = null
        private var icon: Drawable? = null
        private var title: CharSequence = ""
        private var labelLayout: StaticLayout? = null
        private var maxLabelWidth = 0
        private var iconCenterY = 0f
        private var labelCenterY = 0f
        private var labelAlpha = 1f
        private var labelScale = 1f
        private var previousTint = 0
        private var previousSelected = false

        init {
            isClickable = true
            isFocusable = true
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
            setOnClickListener {
                selectedItemId = id
                updateTarget()
                invalidate()
            }
        }

        fun bind(item: android.view.MenuItem) {
            id = item.itemId
            refreshStyle(item)
        }

        fun refreshStyle(item: android.view.MenuItem) {
            if (title != item.title) {
                title = item.title ?: ""
                contentDescription = title
                labelLayout = null
            }
            val selected = item.isChecked
            val tint = if (selected) 0xFFFFFFFF.toInt() else 0xFFC7C7CB.toInt()
            if (sourceIcon !== item.icon) {
                sourceIcon = item.icon
                icon = sourceIcon?.let { drawable ->
                    (drawable.constantState?.newDrawable(resources, context.theme) ?: drawable).mutate()
                }
                previousTint = 0
            }
            if (tint != previousTint || selected != previousSelected) {
                previousTint = tint
                previousSelected = selected
                isSelected = selected
                icon?.state = if (selected) intArrayOf(android.R.attr.state_checked) else EMPTY_STATE_SET
                icon?.setTint(tint)
            }
            isEnabled = item.isEnabled
        }

        fun place(left: Int, top: Int, right: Int, bottom: Int, y: Float, labelY: Float,
            opacity: Float, scale: Float, expandedLabelWidth: Int) {
            layout(left, top, right, bottom)
            iconCenterY = y - top
            labelCenterY = labelY - top
            labelAlpha = opacity
            labelScale = scale
            if (maxLabelWidth != expandedLabelWidth) {
                maxLabelWidth = expandedLabelWidth
                labelLayout = null
            }
            invalidate()
        }

        override fun onDraw(canvas: Canvas) {
            // The icon is drawn at full opacity and never receives label transforms.
            val iconLeft = ((width - iconSize) * .5f).roundToInt()
            val iconTop = (iconCenterY - iconSize * .5f).roundToInt()
            icon?.setBounds(iconLeft, iconTop, iconLeft + iconSize, iconTop + iconSize)
            icon?.draw(canvas)
            if (labelAlpha <= 0f || maxLabelWidth <= 0) return
            val label = labelLayout ?: createLabel().also { labelLayout = it }
            textPaint.color = previousTint
            textPaint.alpha = (labelAlpha * 255).roundToInt()
            val areaTop = iconCenterY + iconSize * .5f + 2 * density
            val areaBottom = height - 4 * density
            if (areaBottom <= areaTop) return
            val widthScale = (width - 2 * density).coerceAtLeast(1f) / label.width
            val scale = minOf(labelScale, widthScale, (areaBottom - areaTop) / label.height.coerceAtLeast(1))
            val halfHeight = label.height * scale / 2f
            val center = labelCenterY.coerceIn(areaTop + halfHeight, maxOf(areaTop + halfHeight, areaBottom - halfHeight))
            canvas.save()
            canvas.translate(width / 2f, center)
            canvas.scale(scale, scale)
            canvas.translate(-label.width / 2f, -label.height / 2f)
            label.draw(canvas)
            canvas.restore()
        }

        private fun createLabel(): StaticLayout {
            val textSize = 11.5f * resources.displayMetrics.scaledDensity
            textPaint.textSize = textSize
            var layout = layoutLabel()
            if (layout.lineCount > 2) {
                // Narrow screens and long translations retain their full labels.
                textPaint.textSize *= (2f / layout.lineCount).coerceAtLeast(.58f)
                layout = layoutLabel()
            }
            return layout
        }

        private fun layoutLabel(): StaticLayout = StaticLayout.Builder
            .obtain(title, 0, title.length, textPaint, maxLabelWidth)
            .setAlignment(Layout.Alignment.ALIGN_CENTER)
            .setIncludePad(false)
            .build()

        override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(info)
            info.className = "android.widget.Button"
            info.isSelected = isSelected
        }
    }

    private fun stopFrames() {
        if (framePending) Choreographer.getInstance().removeFrameCallback(frame)
        framePending = false
        lastFrame = 0
        if (Build.VERSION.SDK_INT >= 35) setRequestedFrameRate(View.REQUESTED_FRAME_RATE_CATEGORY_NO_PREFERENCE)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        accessibility?.addTouchExplorationStateChangeListener(touchExplorationListener)
        schedule()
    }

    override fun onDetachedFromWindow() {
        accessibility?.removeTouchExplorationStateChangeListener(touchExplorationListener)
        stopFrames()
        opticalGlass?.discard()
        opticalGlass = null
        backdrop = null
        opticalUnavailable = false
        super.onDetachedFromWindow()
    }
}
