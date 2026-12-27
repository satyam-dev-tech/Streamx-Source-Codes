package com.lagradost.cloudstream3.ui.glass

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.ComposeShader
import android.graphics.Color
import android.graphics.LinearGradient
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Path
import android.graphics.RectF
import android.graphics.RuntimeShader
import android.os.Build
import androidx.annotation.RequiresApi
import android.graphics.PorterDuff
import android.graphics.PorterDuffColorFilter
import android.graphics.Shader
import android.graphics.drawable.Drawable
import android.util.AttributeSet
import android.view.View
import android.view.MotionEvent
import android.view.ViewConfiguration
import android.view.accessibility.AccessibilityManager
import android.view.ViewGroup
import android.view.accessibility.AccessibilityNodeInfo
import android.widget.FrameLayout
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.keyframes
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.unit.LayoutDirection
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.R as MaterialR
import kotlin.math.roundToInt

/** Fixed native hit targets with one draw pass for the lens and its foreground icons. */
class AdaptiveGlassNavigation @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = MaterialR.attr.bottomNavigationStyle,
) : BottomNavigationView(context, attrs, defStyleAttr) {
    private val density = resources.displayMetrics.density
    private val capsule = RectF()
    private val touchDragSupported = GraphicsQuality.tier(context) != GlassQuality.TV
    private val accessibility = context.getSystemService(Context.ACCESSIBILITY_SERVICE) as AccessibilityManager
    private val lastSlot get() = tabs.lastIndex
    private val clip = Path()
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val glassMatrix = Matrix()
    private val glassLight = LinearGradient(0f, 0f, 0f, 1f,
        intArrayOf(0x2BFFFFFF, 0x08101010, 0x28151515), floatArrayOf(0f, .46f, 1f), Shader.TileMode.CLAMP)
    private var selectedIndex by mutableIntStateOf(-1)
    private var lensTarget by mutableIntStateOf(-1)
    private var lensGeometry by mutableStateOf(LensGeometry(0f, 0f, 0f, 0f))
    private val position = Animatable(0f)
    private var dragging by mutableStateOf(false)
    private var lensPressed by mutableStateOf(false)
    private var touchEpoch by mutableIntStateOf(0)
    private var landedEpoch by mutableIntStateOf(-1)
    private var pendingLandingEpoch = -1
    private var playedLandingEpoch = -1
    private val landingShape = Animatable(0f)
    private var iconRevision by mutableIntStateOf(0)
    private val lensBounds = RectF()
    private var lensRadius = 0f
    private val lensPaint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val lensRim = Paint(Paint.ANTI_ALIAS_FLAG).apply {
        style = Paint.Style.STROKE
        strokeWidth = .6f * density
        color = 0x23FFFFFF
    }
    private val rippleMatrix = Matrix()
    private val rippleGradient = LinearGradient(
        0f, 0f, 1f, 0f,
        intArrayOf(0xE332DAFF.toInt(), 0xF06F8DFF.toInt(), 0xEDA378FF.toInt(), 0xF5FFBF53.toInt(), 0xE9FF81B4.toInt()),
        floatArrayOf(0f, .22f, .43f, .68f, 1f), Shader.TileMode.CLAMP,
    )
    private val ripplePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
    private var prism: DockPrism? = null
    private var prismInitialized = false
    private val warmPrism = android.os.MessageQueue.IdleHandler {
        // A tap before the queue is idle uses the cached gradient. Never compile onDraw.
        if (Build.VERSION.SDK_INT >= 33 && isAttachedToWindow && !prismInitialized) {
            prismInitialized = true
            prism = runCatching { DockPrism() }.getOrNull()
        }
        false
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        if (Build.VERSION.SDK_INT >= 33 && !prismInitialized) {
            android.os.Looper.myQueue().addIdleHandler(warmPrism)
        }
    }

    override fun onDetachedFromWindow() {
        android.os.Looper.myQueue().removeIdleHandler(warmPrism)
        super.onDetachedFromWindow()
    }
    private var dragPosition by mutableFloatStateOf(Float.NaN)
    private var settleRevision by mutableIntStateOf(0)
    private val touchSlop = ViewConfiguration.get(context).scaledTouchSlop
    private var lastFeedbackSlot = -1
    private var dragCandidate = false
    private var downX = 0f
    private var downY = 0f
    private var fingerOffset = 0f
    private val tabs = ArrayList<TabView>(5)
    private val glassLayer = object : View(context) {
        override fun onDraw(canvas: Canvas) = drawGlass(canvas)
    }
    private val selectionLayer = ComposeView(context).apply {
        isFocusable = false
        isClickable = false
        setContent {
            val target = lensTarget
            val reducedMotion = GlassMotion.reduced(context)
            val lift = animateFloatAsState(if (lensPressed && !reducedMotion) 1f else 0f,
                spring(dampingRatio = 1f, stiffness = 650f), label = "dock press")
            LaunchedEffect(landedEpoch, touchEpoch, target, reducedMotion) {
                if (reducedMotion) {
                    landingShape.snapTo(0f)
                } else if (landedEpoch == touchEpoch && landedEpoch != playedLandingEpoch &&
                    target >= 0 && selectedIndex == target) {
                    playedLandingEpoch = landedEpoch
                    landingShape.animateTo(0f, keyframes {
                        durationMillis = 210
                        0.075f at 52
                        -0.028f at 116
                        0f at 210
                    })
                } else if (landingShape.value != 0f) {
                    landingShape.animateTo(0f, tween(75))
                }
            }
            LaunchedEffect(target, dragging, settleRevision) {
                if (dragging) {
                    position.stop()
                    return@LaunchedEffect
                }
                // Keep the release position on screen until the animation owns it.
                if (!dragPosition.isNaN()) {
                    position.snapTo(dragPosition)
                    dragPosition = Float.NaN
                }
                if (target < 0) return@LaunchedEffect
                val landing = pendingLandingEpoch
                pendingLandingEpoch = -1
                if (reducedMotion) position.snapTo(target.toFloat())
                else {
                    position.animateTo(target.toFloat(), spring(dampingRatio = 1f, stiffness = 500f))
                    if (landing >= 0 && landing == touchEpoch && selectedIndex == target) landedEpoch = landing
                }
            }
            val geometry = lensGeometry
            val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
            Box(Modifier.fillMaxSize().drawWithCache {
                onDrawBehind {
                    iconRevision
                    val showLens = target >= 0 && selectedIndex in 0..lastSlot && geometry.width > 0f
                    val moving = showLens && !reducedMotion && (dragging || position.isRunning || !dragPosition.isNaN())
                    drawIntoCanvas { composeCanvas ->
                        val canvas = composeCanvas.nativeCanvas
                        if (showLens) {
                            val rendered = renderedPosition()
                            val visualIndex = if (rtl) lastSlot - rendered else rendered
                            val centerX = geometry.left + geometry.stride * (visualIndex + .5f)
                            val press = lift.value
                            val squash = landingShape.value
                            val halfWidth = geometry.width * (stretch(reducedMotion, press) + squash) / 2f
                            val halfHeight = geometry.height * (1f + press * .06f - squash) / 2f
                            val centerY = geometry.top + geometry.height / 2f - press * density
                            lensBounds.set(centerX - halfWidth, centerY - halfHeight, centerX + halfWidth, centerY + halfHeight)
                            lensRadius = minOf(halfWidth, halfHeight)
                            lensPaint.color = Color.argb(32 + (press * 20f).roundToInt(), 255, 255, 255)
                            val rimSave = canvas.save()
                            canvas.clipPath(clip)
                            canvas.drawRoundRect(lensBounds, lensRadius, lensRadius, lensPaint)
                            canvas.drawRoundRect(lensBounds, lensRadius, lensRadius, lensRim)
                            canvas.restoreToCount(rimSave)
                            if (moving) {
                                rippleMatrix.setScale(lensBounds.width(), 1f)
                                rippleMatrix.postTranslate(lensBounds.left, 0f)
                                rippleGradient.setLocalMatrix(rippleMatrix)
                            }
                        }
                        for (index in tabs.indices) tabs[index].drawDockIcon(canvas, moving && showLens && index <= lastSlot)
                    }
                }
            })
        }
    }

    private data class LensGeometry(
        val left: Float, val top: Float, val width: Float, val height: Float, val stride: Float = 0f,
    )

    private fun stretch(reducedMotion: Boolean, press: Float): Float {
        if (reducedMotion) return 1f
        val travel = if (dragging) .12f else (kotlin.math.abs(position.velocity) * .012f).coerceAtMost(.20f)
        return 1f + press * .06f + travel
    }

    init {
        background = null
        elevation = 0f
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
        val diameter = minOf(height - 2 * inset, 62 * density).coerceAtLeast(0f)
        val topEdge = (height - diameter) / 2f
        capsule.set(inset, topEdge, width - inset, topEdge + diameter)
        val stride = if (lastSlot < 0) 0f else capsule.width() / (lastSlot + 1)
        val lensHeight = minOf(stride * .84f, diameter - 10 * density).coerceAtLeast(0f)
        lensGeometry = LensGeometry(capsule.left, capsule.centerY() - lensHeight / 2,
            stride * .96f, lensHeight, stride)
        clip.rewind()
        clip.addRoundRect(capsule, diameter / 2f, diameter / 2f, Path.Direction.CW)

        for (index in 0..lastSlot) {
            val start = capsule.left + stride * index
            val end = start + stride
            visualTab(index).place(start.roundToInt(), capsule.top.roundToInt(),
                end.roundToInt(), capsule.bottom.roundToInt())
        }
        iconRevision++
        glassLayer.invalidate()
        updateTarget()
    }

    private fun renderedPosition(): Float =
        if (dragPosition.isNaN()) position.value else dragPosition

    private fun logicalPosition(x: Float): Float {
        val visual = (x - lensGeometry.left) / lensGeometry.stride - .5f
        return if (layoutDirection == View.LAYOUT_DIRECTION_RTL) lastSlot - visual else visual
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean {
        when (event.actionMasked) {
            MotionEvent.ACTION_DOWN -> {
                touchEpoch++
                pendingLandingEpoch = -1
                downX = event.x
                downY = event.y
                val geometry = lensGeometry
                val accessible = accessibility.isTouchExplorationEnabled
                dragCandidate = !accessible && touchDragSupported && selectedIndex in 0..lastSlot &&
                    geometry.stride > 0f && event.y >= geometry.top && event.y <= geometry.top + geometry.height &&
                    kotlin.math.abs(logicalPosition(event.x) - renderedPosition()) * geometry.stride <= geometry.width / 2f
                lensPressed = dragCandidate
            }
            MotionEvent.ACTION_MOVE -> {
                if (dragCandidate && !dragging) {
                    val dx = kotlin.math.abs(event.x - downX)
                    val dy = kotlin.math.abs(event.y - downY)
                    if (dy > touchSlop && dy >= dx) {
                        dragCandidate = false
                        lensPressed = false
                    }
                    else if (dx > touchSlop && dx > dy) {
                        // Rebase at interception, including an in-flight settle, without jumping.
                        dragPosition = renderedPosition()
                        fingerOffset = logicalPosition(event.x) - dragPosition
                        lastFeedbackSlot = dragPosition.roundToInt()
                        dragging = true
                        parent?.requestDisallowInterceptTouchEvent(true)
                        val cancel = MotionEvent.obtain(event)
                        cancel.action = MotionEvent.ACTION_CANCEL
                        super.dispatchTouchEvent(cancel)
                        cancel.recycle()
                    }
                }
                if (dragging) {
                    dragPosition = (logicalPosition(event.x) - fingerOffset).coerceIn(0f, lastSlot.toFloat())
                    val slot = dragPosition.roundToInt()
                    if (slot != lastFeedbackSlot && kotlin.math.abs(dragPosition - slot) < .42f) {
                        lastFeedbackSlot = slot
                        if (Build.VERSION.SDK_INT >= 27) {
                            performHapticFeedback(android.view.HapticFeedbackConstants.CLOCK_TICK)
                        }
                    }
                    return true
                }
            }
            MotionEvent.ACTION_UP -> {
                lensPressed = false
                if (dragging) {
                    dragPosition = (logicalPosition(event.x) - fingerOffset).coerceIn(0f, lastSlot.toFloat())
                    finishDrag(commit = true)
                    return true
                }
                dragCandidate = false
            }
            MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_POINTER_DOWN -> {
                lensPressed = false
                val consumed = dragging
                if (dragging) finishDrag(commit = false)
                dragCandidate = false
                if (consumed) return true
            }
        }
        return if (dragging) true else super.dispatchTouchEvent(event)
    }

    private fun finishDrag(commit: Boolean) {
        val nearest = dragPosition.roundToInt().coerceIn(0, lastSlot)
        dragging = false
        dragCandidate = false
        parent?.requestDisallowInterceptTouchEvent(false)
        if (commit && tabs[nearest].id != selectedItemId) {
            selectedItemId = tabs[nearest].id
            updateTarget()
        }
        pendingLandingEpoch = if (commit && tabs[nearest].id == selectedItemId) touchEpoch else -1
        // Same-tab releases still settle and rebound. Cancellation only settles.
        settleRevision++
    }

    internal fun syncTab(destinationId: Int) {
        menu.findItem(destinationId)?.isChecked = true
        updateTarget()
    }

    private fun updateTarget() {
        val id = selectedItemId
        val previous = selectedIndex
        if (tabs.getOrNull(previous)?.id == id) return
        val next = tabs.indexOfFirst { it.id == id }
        if (next < 0) return
        selectedIndex = next
        lensTarget = next
        if (previous in tabs.indices) tabs[previous].refreshStyle(menu.getItem(previous))
        tabs[next].refreshStyle(menu.getItem(next))
    }

    private fun visualTab(index: Int): TabView =
        tabs[if (layoutDirection == View.LAYOUT_DIRECTION_RTL) lastSlot - index else index]

    override fun dispatchDraw(canvas: Canvas) {
        // NavController drives the menu's checked ID. Observe it without rebuilding foreground state.
        updateTarget()
        super.dispatchDraw(canvas)
    }

    private fun drawGlass(canvas: Canvas) {
        drawGlassSurface(canvas, capsule, clip)

    }

    private fun drawGlassSurface(canvas: Canvas, bounds: RectF, shape: Path) {
        if (bounds.isEmpty) return
        val radius = bounds.height() / 2f
        canvas.save()
        canvas.clipPath(shape)
        paint.color = 0xCC161618.toInt()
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

    @RequiresApi(33)
    private class DockPrism {
        private val program = RuntimeShader(
            """
            uniform shader ink;
            uniform float4 lens;
            half4 main(float2 xy) {
                half a = ink.eval(xy).a;
                float2 p = (xy - lens.xy) / max(lens.zw, float2(1.0));
                // Bow the bands vertically so they sweep across the icon like a curved lens.
                float t = clamp(0.5 + 0.72 * p.x + 0.19 * p.y + 0.18 * p.y * p.y, 0.0, 1.0);
                half3 color = mix(half3(0.12, 0.88, 1.0), half3(0.37, 0.49, 1.0),
                    half(smoothstep(0.08, 0.30, t)));
                color = mix(color, half3(0.64, 0.36, 1.0), half(smoothstep(0.30, 0.49, t)));
                color = mix(color, half3(1.0, 0.77, 0.28), half(smoothstep(0.49, 0.72, t)));
                color = mix(color, half3(1.0, 0.42, 0.66), half(smoothstep(0.72, 0.96, t)));
                a *= half(0.94);
                return half4(color * a, a);
            }
            """.trimIndent(),
        )

        fun shader(mask: BitmapShader, bounds: RectF): Shader {
            program.setInputShader("ink", mask)
            program.setFloatUniform("lens", bounds.centerX(), bounds.centerY(), bounds.width() / 2, bounds.height() / 2)
            return program
        }
    }

    private inner class IconRaster(val bitmap: Bitmap, tint: Int) {
        val basePaint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = PorterDuffColorFilter(tint, PorterDuff.Mode.SRC_IN)
        }
        val mask = BitmapShader(bitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
        private val placement = Matrix()
        private var x = Float.NaN
        private var y = Float.NaN
        val ripple = ComposeShader(mask, rippleGradient, PorterDuff.Mode.SRC_IN)

        fun place(left: Float, top: Float) {
            if (x == left && y == top) return
            x = left
            y = top
            placement.setTranslate(left, top)
            mask.setLocalMatrix(placement)
        }
    }

    private inner class TabView(context: Context) : View(context) {
        private val iconSize = (20 * density).roundToInt()
        private val caption = Paint(Paint.ANTI_ALIAS_FLAG).apply {
            textAlign = Paint.Align.CENTER
            typeface = android.graphics.Typeface.create("sans-serif-medium", android.graphics.Typeface.NORMAL)
        }
        private var title = ""
        private var sourceIcon: Drawable? = null
        private var icon: Drawable? = null
        private var tintTarget = 0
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

        private val iconBoundsInDock = RectF()
        private var outlineRaster: IconRaster? = null
        private var selectedRaster: IconRaster? = null

        private fun buildRaster(source: Drawable, selected: Boolean): IconRaster {
            val bitmap = Bitmap.createBitmap(iconSize + 2, iconSize + 2, Bitmap.Config.ARGB_8888)
            bitmap.density = Bitmap.DENSITY_NONE
            source.state = if (selected) intArrayOf(android.R.attr.state_checked) else EMPTY_STATE_SET
            source.setTint(Color.WHITE)
            source.setBounds(1, 1, 1 + iconSize, 1 + iconSize)
            source.draw(Canvas(bitmap))
            return IconRaster(bitmap, if (selected) Color.WHITE else 0xFFA9A8AC.toInt())
        }

        fun bind(item: android.view.MenuItem) {
            id = item.itemId
            refreshStyle(item)
        }

        fun refreshStyle(item: android.view.MenuItem) {
            contentDescription = item.contentDescription ?: item.title
            val selected = item.isChecked
            val tint = if (selected) Color.WHITE else 0xFFA9A8AC.toInt()
            caption.color = tint
            title = item.title?.toString().orEmpty()
            if (sourceIcon !== item.icon) {
                sourceIcon = item.icon
                icon = sourceIcon?.let { drawable ->
                    (drawable.constantState?.newDrawable(resources, context.theme) ?: drawable).mutate()
                }
                outlineRaster = icon?.let { buildRaster(it, false) }
                selectedRaster = icon?.let { buildRaster(it, true) }
                updateIconBounds()
                tintTarget = 0
            }
            if (tint != tintTarget || selected != previousSelected) {
                tintTarget = tint
                previousSelected = selected
                isSelected = selected
                icon?.state = if (selected) intArrayOf(android.R.attr.state_checked) else EMPTY_STATE_SET
                applyTint(tint)
            }
            isEnabled = item.isEnabled
        }

        private fun applyTint(color: Int) {
            icon?.setTint(color)
            iconRevision++
            invalidate()
        }

        fun place(left: Int, top: Int, right: Int, bottom: Int) {
            measure(MeasureSpec.makeMeasureSpec(right - left, MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(bottom - top, MeasureSpec.EXACTLY))
            layout(left, top, right, bottom)
            updateIconBounds()
        }

        private fun updateIconBounds() {
            val left = (width - iconSize) / 2
            val top = (height * .30f - iconSize / 2f).roundToInt()
            caption.textSize = minOf(10f * resources.displayMetrics.scaledDensity, height * .19f)
            val available = (width - 6 * density).coerceAtLeast(1f)
            val natural = caption.measureText(title)
            if (natural > available) caption.textSize *= available / natural
            icon?.setBounds(left, top, left + iconSize, top + iconSize)
            val x = (this.left + left - 1).toFloat()
            val y = (this.top + top - 1).toFloat()
            iconBoundsInDock.set(x, y, x + iconSize + 2, y + iconSize + 2)
            outlineRaster?.place(x, y)
            selectedRaster?.place(x, y)
        }

        fun drawDockIcon(canvas: Canvas, moving: Boolean) {
            val raster = if (previousSelected) selectedRaster else outlineRaster
            raster ?: return
            canvas.drawText(title, left + width / 2f,
                top + height * .74f - (caption.ascent() + caption.descent()) / 2, caption)
            canvas.drawBitmap(raster.bitmap, iconBoundsInDock.left, iconBoundsInDock.top, raster.basePaint)
            if (moving && RectF.intersects(lensBounds, iconBoundsInDock)) {
                // The cached bitmap has a transparent border. As a clamped alpha mask it
                // clips the moving gradient to the icon without a per-frame offscreen layer.
                ripplePaint.shader = if (Build.VERSION.SDK_INT >= 33 && canvas.isHardwareAccelerated) {
                    prism?.shader(raster.mask, lensBounds) ?: raster.ripple
                } else raster.ripple
                canvas.drawRoundRect(lensBounds, lensRadius, lensRadius, ripplePaint)
            }
        }

        override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
            super.onInitializeAccessibilityNodeInfo(info)
            info.className = "android.widget.Button"
            info.isSelected = isSelected
        }
    }

}
