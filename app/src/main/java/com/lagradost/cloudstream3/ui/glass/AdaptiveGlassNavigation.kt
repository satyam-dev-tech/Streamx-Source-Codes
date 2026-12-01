package com.lagradost.cloudstream3.ui.glass

import android.animation.ValueAnimator
import androidx.compose.foundation.Canvas as ComposeCanvas
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.ComposeView
import androidx.core.graphics.ColorUtils
import android.content.Context
import android.graphics.Canvas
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
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import android.view.Choreographer
import com.lagradost.cloudstream3.CloudStreamApp.Companion.getActivity
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.MainScope
import kotlinx.coroutines.cancel
import kotlinx.coroutines.launch
import android.view.MotionEvent
import android.view.View
import android.view.ViewGroup
import android.view.accessibility.AccessibilityManager
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.R as MaterialR
import kotlin.math.abs
import kotlin.math.roundToInt

/** Fixed native hit targets with a Compose lens drawn over the tab foreground. */
class AdaptiveGlassNavigation @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = MaterialR.attr.bottomNavigationStyle,
) : BottomNavigationView(context, attrs, defStyleAttr) {
    private val density = resources.displayMetrics.density
    private val selection = LiquidSpring(attenuation = 19f, frequency = 11.8f)
    private val searchSelection = LiquidSpring(attenuation = 21f, frequency = 11f)
    private val accessibility = context.getSystemService(AccessibilityManager::class.java)
    private val capsule = RectF()
    private val searchCircle = RectF()
    private val sampleBounds = RectF()
    private val searchClip = Path()
    private val mainLastIndex get() = tabs.lastIndex - 1
    private val lens = RectF()
    private val clip = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glassMatrix = Matrix()
    private val lensMatrix = Matrix()
    private val glassLight = LinearGradient(0f, 0f, 0f, 1f,
        intArrayOf(0x2BFFFFFF, 0x08101010, 0x28151515), floatArrayOf(0f, .46f, 1f), Shader.TileMode.CLAMP)
    private val lensLight = LinearGradient(0f, 0f, 0f, 1f,
        intArrayOf(0x36FFFFFF, 0x09FFFFFF, 0x22C2ACFF), floatArrayOf(0f, .42f, 1f), Shader.TileMode.CLAMP)
    private val frame = Choreographer.FrameCallback(::animate)
    private val touchSlop = android.view.ViewConfiguration.get(context).scaledTouchSlop
    private var trackingPointer = false
    private var draggingSelection = false
    private var downX = 0f
    private var downY = 0f
    private var previousX = 0f
    private var previousEventTime = 0L
    private var highFrameRate = false
    private var framePending = false
    private var lastFrame = 0L
    private var targetSelection = Float.NaN
    private var mainSelectionTarget = 0f
    private var activeScreen = View.NO_ID
    private val tabs = ArrayList<TabView>(5)
    private var reducedMotion = false
    private var backdrop: View? = null
    private var opticalGlass: OpticalBackdrop? = null
    private var quality = GraphicsQuality.tier(context)
    private var automaticQuality = GraphicsQuality.preference(context) == GraphicsPreference.AUTO
    private var qualityScope: CoroutineScope? = null
    private var frameMonitor: AutoCloseable? = null
    private var samplePending = false
    private val sampleFrame = Runnable {
        samplePending = false
        if (!isShown || framePending || quality.sampleScale <= 0f || opticalUnavailable || draggingSelection) return@Runnable
        val source = backdrop ?: return@Runnable
        if (Build.VERSION.SDK_INT >= 31) {
            val optical = opticalGlass ?: runCatching { OpticalBackdrop(context, quality) }
                .onFailure { opticalUnavailable = true }.getOrNull()?.also { opticalGlass = it }
            if (optical?.sample(source, this, sampleBounds) == true) invalidateGlass()
        }
    }
    private val glassLayer = object : View(context) {
        override fun onDraw(canvas: Canvas) = drawGlass(canvas)
    }
    private var lensOptics: DockLensOptics? = null
    private var lensOpticsUnavailable = false
    private var lensSourceDirty = true
    private val lensFrame = mutableIntStateOf(0)
    private val selectionLayer = ComposeView(context).apply {
        isFocusable = false
        isClickable = false
        setContent {
            ComposeCanvas(Modifier.fillMaxSize()) {
                lensFrame.intValue
                drawLensLayer(drawContext.canvas.nativeCanvas)
            }
        }
    }

    private fun invalidateLens() {
        lensFrame.intValue++
    }

    private fun invalidateGlass() {
        lensSourceDirty = true
        glassLayer.invalidate()
        invalidateLens()
    }

    private fun drawLensLayer(canvas: Canvas) {
        if (capsule.isEmpty) return
        val searchProgress = searchSelection.position.coerceIn(0f, 1f)
        val mainOpacity = if (draggingSelection) 1f else 1f - searchProgress
        val stretch = updateLens(mainOpacity)
        drawLens(canvas, capsule, clip, stretch, mainOpacity, refract = true)
        if (searchProgress > 0f && !searchCircle.isEmpty) {
            val radius = searchCircle.width() * (.33f + .06f * searchProgress)
            lens.set(searchCircle.centerX() - radius, searchCircle.centerY() - radius,
                searchCircle.centerX() + radius, searchCircle.centerY() + radius)
            drawLens(canvas, searchCircle, searchClip, 0f, searchProgress, refract = false)
        }
    }

    private fun drawLens(
        canvas: Canvas, bounds: RectF, shape: Path, stretch: Float, opacity: Float, refract: Boolean,
    ) {
        if (lens.isEmpty || opacity <= 0f) return
        val save = canvas.save()
        canvas.clipPath(shape)
        if (refract && Build.VERSION.SDK_INT >= 33 && quality == GlassQuality.FLAGSHIP &&
            canvas.isHardwareAccelerated && !lensOpticsUnavailable
        ) {
            runCatching {
                val optics = lensOptics ?: DockLensOptics().also { lensOptics = it }
                if (lensSourceDirty) {
                    optics.record(width, height, ::drawGlass)
                    lensSourceDirty = false
                }
                optics.draw(canvas, bounds, lens, selection.velocity, opacity)
            }.onFailure { lensOpticsUnavailable = true }
        }
        drawSelection(canvas, stretch, opacity)
        canvas.restoreToCount(save)
    }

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
        clipToPadding = false
        // MainActivity reserves the gesture inset in the dock margin. Material's
        // default inset listener would also subtract it from MATCH_PARENT layers.
        androidx.core.view.ViewCompat.setOnApplyWindowInsetsListener(this) { _, insets -> insets }

        // Retain the native menu model, presenter and NavController integration.
        // Its private item hierarchy is never used for the visible foreground.
        menuViewGroup.visibility = View.INVISIBLE
        menuViewGroup.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS
        for (layer in listOf(glassLayer, selectionLayer)) {
            layer.importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            addView(layer, childCount, FrameLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT))
        }
        syncTabs()
    }

    private fun syncTabs() {
        while (tabs.size < menu.size()) {
            val tab = TabView(context)
            addView(tab, childCount, FrameLayout.LayoutParams(1, 1))
            tabs.add(tab)
        }
        while (tabs.size > menu.size()) removeView(tabs.removeAt(tabs.lastIndex))
        if (getChildAt(childCount - 1) !== selectionLayer) selectionLayer.bringToFront()
        for (index in tabs.indices) {
            val item = menu.getItem(index)
            tabs[index].bind(item)
        }
    }

    fun setScreen(id: Int, source: View?) {
        if (activeScreen != id) {
            tintFrom = tint
            tintTarget = 0xFF202B39.toInt()
            tintStart = 0L
        }
        // A tab change within the same host can reuse the existing frost while the lens moves.
        if (backdrop !== source) {
            opticalGlass?.discard()
            invalidateGlass()
        }
        activeScreen = id
        backdrop = source
        reducedMotion = GlassMotion.reduced(context) ||
            (Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled())
        schedule()
        requestSample()
    }

    private fun requestSample() {
        if (samplePending || quality.sampleScale <= 0f || backdrop == null || !isShown) return
        samplePending = true
        postDelayed(sampleFrame, quality.samplePeriodMs)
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

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
        val layerWidth = MeasureSpec.makeMeasureSpec(measuredWidth, MeasureSpec.EXACTLY)
        val layerHeight = MeasureSpec.makeMeasureSpec(measuredHeight, MeasureSpec.EXACTLY)
        glassLayer.measure(layerWidth, layerHeight)
        selectionLayer.measure(layerWidth, layerHeight)
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        syncTabs()
        glassLayer.layout(0, 0, width, height)
        selectionLayer.layout(0, 0, width, height)
        val inset = density
        val diameter = minOf(height - 2 * inset, maxOf(48 * density, width * .18f))
        val gap = 8 * density
        val topEdge = (height - diameter) / 2f
        searchCircle.set(width - inset - diameter, topEdge, width - inset, topEdge + diameter)
        capsule.set(inset, topEdge, searchCircle.left - gap, searchCircle.bottom)
        sampleBounds.set(capsule.left, capsule.top, searchCircle.right, searchCircle.bottom)
        clip.rewind()
        searchClip.rewind()
        clip.addRoundRect(capsule, diameter / 2f, diameter / 2f, Path.Direction.CW)
        searchClip.addCircle(searchCircle.centerX(), searchCircle.centerY(), diameter / 2f, Path.Direction.CW)
        for (index in 0..mainLastIndex) {
            val start = capsule.left + capsule.width() * index / (mainLastIndex + 1)
            val end = capsule.left + capsule.width() * (index + 1) / (mainLastIndex + 1)
            visualTab(index).place(start.roundToInt(), capsule.top.roundToInt(),
                end.roundToInt(), capsule.bottom.roundToInt())
        }
        tabs.lastOrNull()?.place(searchCircle.left.roundToInt(), searchCircle.top.roundToInt(),
            searchCircle.right.roundToInt(), searchCircle.bottom.roundToInt())
        invalidateGlass()
        updateTarget()
        requestSample()
    }

    private fun updateTarget() {
        val next = tabs.indexOfFirst { it.id == selectedItemId }
        if (next < 0 || next.toFloat() == targetSelection) return
        if (!targetSelection.isFinite() || reducedMotion) {
            selection.position = next.coerceAtMost(mainLastIndex).toFloat()
            selection.velocity = 0f
            searchSelection.position = if (next == tabs.lastIndex) 1f else 0f
            searchSelection.velocity = 0f
        }
        if (next != tabs.lastIndex) mainSelectionTarget = next.toFloat()
        // Cancel an already queued backdrop capture before navigation animation begins.
        removeCallbacks(sampleFrame)
        samplePending = false
        targetSelection = next.toFloat()
        for (index in tabs.indices) tabs[index].refreshStyle(menu.getItem(index))
        invalidateLens()
        schedule()
    }

    private fun schedule() {
        if (!isShown || !isAttachedToWindow || framePending) return
        framePending = true
        Choreographer.getInstance().postFrameCallback(frame)
    }

    private fun updateFrameRate(motion: Boolean) {
        val high = motion && quality == GlassQuality.FLAGSHIP
        if (high == highFrameRate) return
        highFrameRate = high
        if (Build.VERSION.SDK_INT >= 35) {
            setRequestedFrameRate(if (high) View.REQUESTED_FRAME_RATE_CATEGORY_HIGH
                else View.REQUESTED_FRAME_RATE_CATEGORY_NO_PREFERENCE)
        }
    }

    private fun animate(timestamp: Long) {
        framePending = false
        if (!isShown) {
            stopFrames()
            return
        }
        val elapsed = if (lastFrame == 0L) 1f / 120 else (timestamp - lastFrame) / 1_000_000_000f
        lastFrame = timestamp
        val previousSelection = selection.position
        val previousSelectionVelocity = selection.velocity
        val selectingSearch = targetSelection == tabs.lastIndex.toFloat()
        val sliding = !draggingSelection && targetSelection.isFinite() &&
            settle(selection, mainSelectionTarget, elapsed)
        val previousSearch = searchSelection.position
        val searchMoving = settle(searchSelection, if (selectingSearch) 1f else 0f, elapsed)
        // Let the optical layer reuse its display list while the selection is in motion.
        if (tint != tintTarget && !sliding && !searchMoving && !draggingSelection) {
            if (tintStart == 0L) tintStart = timestamp
            val progress = if (reducedMotion) 1f else ((timestamp - tintStart) / 220_000_000f).coerceIn(0f, 1f)
            tint = ColorUtils.blendARGB(tintFrom, tintTarget, smoothstep(progress))
            invalidateGlass()
        }
        if (selection.position != previousSelection || selection.velocity != previousSelectionVelocity ||
            searchSelection.position != previousSearch
        ) {
            invalidateLens()
        }
        var coloring = false
        for (index in tabs.indices) {
            if (tabs[index].animateColor(elapsed)) coloring = true
        }
        updateFrameRate(sliding || searchMoving || draggingSelection || coloring)
        if (sliding || searchMoving || coloring || (tint != tintTarget && !draggingSelection)) schedule()
        else {
            lastFrame = 0L
            requestSample()
        }
    }

    private fun smoothstep(progress: Float): Float = progress * progress * (3f - 2f * progress)

    private fun settle(spring: LiquidSpring, target: Float, elapsed: Float): Boolean {
        if (!reducedMotion) spring.step(target, elapsed)
        if (reducedMotion || (abs(spring.position - target) < .002f && abs(spring.velocity) < .04f)) {
            spring.position = target
            spring.velocity = 0f
            return false
        }
        return true
    }

    private fun visualTab(index: Int): TabView =
        tabs[if (layoutDirection == View.LAYOUT_DIRECTION_RTL) mainLastIndex - index else index]

    override fun dispatchDraw(canvas: Canvas) {
        // NavController drives the menu's checked ID. Observe it without rebuilding foreground state.
        updateTarget()
        super.dispatchDraw(canvas)
    }

    private fun drawGlass(canvas: Canvas) {
        drawGlassSurface(canvas, capsule, clip)
        drawGlassSurface(canvas, searchCircle, searchClip)
    }

    private fun drawGlassSurface(canvas: Canvas, bounds: RectF, shape: Path) {
        if (bounds.isEmpty) return
        val radius = bounds.height() / 2f
        canvas.save()
        canvas.clipPath(shape)
        val drawsBackdrop = Build.VERSION.SDK_INT >= 31 && opticalGlass?.draw(canvas, sampleBounds) == true
        val graphite = ColorUtils.blendARGB(0xFF161618.toInt(), tint, .10f)
        paint.color = ColorUtils.setAlphaComponent(graphite, if (drawsBackdrop) 190 else 232)
        canvas.drawRect(bounds, paint)
        glassMatrix.setScale(1f, bounds.height())
        glassMatrix.postTranslate(0f, bounds.top)
        glassLight.setLocalMatrix(glassMatrix)
        paint.shader = glassLight
        paint.color = Color.WHITE
        canvas.drawRect(bounds, paint)
        paint.shader = null
        canvas.restore()
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = .5f * density
        paint.color = 0x32FFFFFF
        canvas.drawRoundRect(bounds, radius, radius, paint)
        paint.style = Paint.Style.FILL
    }

    private fun updateLens(opacity: Float): Float {
        if (mainLastIndex < 1 || !targetSelection.isFinite()) {
            lens.setEmpty()
            return 0f
        }
        val index = selection.position.coerceIn(-.18f, mainLastIndex + .18f)
        val visualIndex = if (layoutDirection == View.LAYOUT_DIRECTION_RTL) mainLastIndex - index else index
        val from = kotlin.math.floor(visualIndex).toInt().coerceIn(0, mainLastIndex - 1)
        val first = visualTab(from)
        val second = visualTab(from + 1)
        val firstCenter = (first.left + first.right) * .5f
        val secondCenter = (second.left + second.right) * .5f
        val center = firstCenter + (secondCenter - firstCenter) * (visualIndex - from)
        val speed = abs(selection.velocity)
        val stretch = 11f * density * speed / (speed + 19f)
        val pad = (if (draggingSelection) 6f else 8f) * density
        val halfWidth = (capsule.width() / (mainLastIndex + 1) * .45f + stretch +
            (if (draggingSelection) 2 * density else 0f)) * (.88f + .12f * opacity)
        val direction = if (layoutDirection == View.LAYOUT_DIRECTION_RTL) -1f else 1f
        val sweep = (selection.velocity * direction * .08f * density).coerceIn(-3f * density, 3f * density)
        val edge = 2 * density
        val lensCenter = (center + sweep).coerceIn(
            capsule.left + edge + halfWidth, capsule.right - edge - halfWidth,
        )
        val halfHeight = minOf(halfWidth * .90f, capsule.height() / 2f - pad - stretch * .12f)
        lens.set(lensCenter - halfWidth, capsule.centerY() - halfHeight,
            lensCenter + halfWidth, capsule.centerY() + halfHeight)
        return stretch
    }

    private fun drawSelection(canvas: Canvas, stretch: Float, opacity: Float) {
        if (lens.isEmpty) return
        val radius = minOf(lens.width(), lens.height()) / 2f
        lensMatrix.setScale(1f, lens.height())
        lensMatrix.postTranslate(0f, lens.top)
        lensLight.setLocalMatrix(lensMatrix)
        paint.color = ColorUtils.setAlphaComponent(Color.WHITE, (255 * opacity).roundToInt())
        paint.shader = lensLight
        canvas.drawRoundRect(lens, radius, radius, paint)
        paint.shader = null
        paint.style = Paint.Style.STROKE
        paint.strokeWidth = .9f * density
        paint.color = ColorUtils.setAlphaComponent(Color.WHITE, (38 * opacity).roundToInt())
        canvas.drawRoundRect(lens, radius, radius, paint)
        if (stretch > density && !reducedMotion) {
            paint.strokeWidth = .65f * density
            paint.color = ColorUtils.setAlphaComponent(0xFFE6F5FF.toInt(), (50 * opacity).roundToInt())
            canvas.drawRoundRect(lens.left + density, lens.top + density,
                lens.right - density, lens.bottom - density, radius - density, radius - density, paint)
        }
        paint.style = Paint.Style.FILL
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                val insideCapsule = capsule.contains(event.x, event.y)
                if (!insideCapsule && !searchCircle.contains(event.x, event.y)) return false
                trackingPointer = insideCapsule && accessibility?.isTouchExplorationEnabled != true && !reducedMotion
                downX = event.x
                downY = event.y
                previousX = event.x
                previousEventTime = event.eventTime
            }
            MotionEvent.ACTION_MOVE -> if (trackingPointer && tabs.isNotEmpty()) {
                val dx = abs(event.x - downX)
                if (!draggingSelection && dx > touchSlop && dx > abs(event.y - downY)) {
                    draggingSelection = true
                    parent?.requestDisallowInterceptTouchEvent(true)
                    removeCallbacks(sampleFrame)
                    samplePending = false
                    updateFrameRate(true)
                    MotionEvent.obtain(event).also { cancel ->
                        cancel.action = MotionEvent.ACTION_CANCEL
                        super.dispatchTouchEvent(cancel)
                        cancel.recycle()
                    }
                }
                if (draggingSelection) {
                    val stride = capsule.width() / (mainLastIndex + 1)
                    val raw = (event.x - capsule.left) / stride - .5f
                    val edge = raw.coerceIn(0f, mainLastIndex.toFloat())
                    val outside = raw - edge
                    val visual = edge + outside * .18f / (1f + abs(outside))
                    val rtl = layoutDirection == View.LAYOUT_DIRECTION_RTL
                    selection.position = if (rtl) mainLastIndex - visual else visual
                    val dt = (event.eventTime - previousEventTime).coerceAtLeast(1)
                    val touchVelocity = ((event.x - previousX) / stride * 1_000f / dt *
                        if (rtl) -1f else 1f).coerceIn(-32f, 32f)
                    selection.velocity += (touchVelocity - selection.velocity) * (dt / (dt + 18f))
                    previousX = event.x
                    previousEventTime = event.eventTime
                    invalidateLens()
                    return true
                }
            }
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> {
                trackingPointer = false
                if (draggingSelection) {
                    draggingSelection = false
                    parent?.requestDisallowInterceptTouchEvent(false)
                    if (event.actionMasked == MotionEvent.ACTION_UP) {
                        val index = if (searchCircle.contains(event.x, event.y)) tabs.lastIndex
                        else selection.position.roundToInt().coerceIn(0, mainLastIndex)
                        selectedItemId = tabs[index].id
                    }
                    updateTarget()
                    invalidateLens()
                    schedule()
                    return true
                }
            }
        }
        return super.dispatchTouchEvent(event)
    }

    private inner class TabView(context: Context) : View(context) {
        private val iconSize = (24 * density).roundToInt()
        private var sourceIcon: Drawable? = null
        private var icon: Drawable? = null
        private var previousTint = 0
        private var tintTarget = 0
        private var tintStart = 0
        private var colorTime = 0f
        private var previousSelected = false

        init {
            isClickable = true
            translationZ = 1f
            isFocusable = true
            importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
            setOnClickListener {
                selectedItemId = id
                updateTarget()
            }
        }

        fun bind(item: android.view.MenuItem) {
            id = item.itemId
            refreshStyle(item)
        }

        fun refreshStyle(item: android.view.MenuItem) {
            contentDescription = item.contentDescription ?: item.title
            val selected = item.isChecked
            val tint = if (selected) 0xFFC5A1FF.toInt() else Color.WHITE
            if (sourceIcon !== item.icon) {
                sourceIcon = item.icon
                icon = sourceIcon?.let { drawable ->
                    (drawable.constantState?.newDrawable(resources, context.theme) ?: drawable).mutate()
                }
                updateIconBounds()
                previousTint = 0
                tintTarget = 0
            }
            if (tint != tintTarget || selected != previousSelected) {
                tintTarget = tint
                tintStart = previousTint
                colorTime = 0f
                previousSelected = selected
                isSelected = selected
                icon?.state = if (selected) intArrayOf(android.R.attr.state_checked) else EMPTY_STATE_SET
                if (previousTint == 0 || reducedMotion) applyTint(tint)
                else schedule()
            }
            isEnabled = item.isEnabled
        }

        private fun applyTint(color: Int) {
            previousTint = color
            icon?.setTint(color)
            invalidate()
        }

        fun animateColor(elapsed: Float): Boolean {
            if (previousTint == tintTarget) return false
            colorTime += elapsed
            val progress = if (reducedMotion) 1f else (colorTime / .19f).coerceAtMost(1f)
            applyTint(ColorUtils.blendARGB(tintStart, tintTarget, smoothstep(progress)))
            return progress < 1f
        }

        fun place(left: Int, top: Int, right: Int, bottom: Int) {
            measure(MeasureSpec.makeMeasureSpec(right - left, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(bottom - top, MeasureSpec.EXACTLY))
            layout(left, top, right, bottom)
            updateIconBounds()
        }

        private fun updateIconBounds() {
            val left = (width - iconSize) / 2
            val top = (height - iconSize) / 2
            icon?.setBounds(left, top, left + iconSize, top + iconSize)
        }

        override fun onDraw(canvas: Canvas) {
            icon?.draw(canvas)
        }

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
        updateFrameRate(false)
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        qualityScope = MainScope().also { scope ->
            scope.launch {
                GraphicsQuality.changes.collect {
                    automaticQuality = GraphicsQuality.preference(context) == GraphicsPreference.AUTO
                    val next = GraphicsQuality.tier(context)
                    if (next != quality) {
                        quality = next
                        if (Build.VERSION.SDK_INT >= 31) opticalGlass?.discard()
                        opticalGlass = null
                        opticalUnavailable = false
                        invalidateGlass()
                    }
                    requestSample()
                }
            }
        }
        if (Build.VERSION.SDK_INT >= 31) {
            frameMonitor = context.getActivity()?.window?.let { window ->
                GlassFrameMonitor(window, context, isActive = { automaticQuality && isShown })
            }
        }
        schedule()
    }

    override fun onDetachedFromWindow() {
        stopFrames()
        qualityScope?.cancel()
        qualityScope = null
        frameMonitor?.close()
        frameMonitor = null
        removeCallbacks(sampleFrame)
        samplePending = false
        opticalGlass?.discard()
        opticalGlass = null
        backdrop = null
        lensOptics = null
        lensSourceDirty = true
        opticalUnavailable = false
        super.onDetachedFromWindow()
    }
}
