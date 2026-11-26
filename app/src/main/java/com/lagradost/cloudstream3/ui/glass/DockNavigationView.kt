package com.lagradost.cloudstream3.ui.glass

import android.animation.ValueAnimator
import android.content.Context
import android.content.res.ColorStateList
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Path
import android.graphics.Rect
import android.util.AttributeSet
import android.view.Choreographer
import android.view.View
import android.view.ViewGroup
import android.widget.ImageView
import android.widget.TextView
import com.google.android.material.bottomnavigation.BottomNavigationView
import com.google.android.material.R as MaterialR
import com.lagradost.cloudstream3.R
import kotlin.math.abs
import android.os.Build

/**
 * A solid phone dock. Material supplies the item clicks, focus, and accessibility
 * semantics. The only independent animation is the short tab-selection marker.
 */
class DockNavigationView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null,
    defStyleAttr: Int = MaterialR.attr.bottomNavigationStyle,
) : BottomNavigationView(context, attrs, defStyleAttr) {
    private val density = resources.displayMetrics.density
    private val paint = Paint(Paint.ANTI_ALIAS_FLAG)
    private val dockPath = Path()
    private val bounds = Rect()
    private val spring = LiquidSpring()
    private val frame = Choreographer.FrameCallback(::onFrame)
    private val searchIconTint = ColorStateList.valueOf(0xFF142017.toInt())
    private var searchX = 0f
    private val searchY = 25f * density
    private var dockWidth = -1
    private var dockHeight = -1
    private var searchRadius = 0f
    private var selectionId = View.NO_ID
    private var target = Float.NaN
    private var moving = false
    private var previousFrame = 0L

    init {
        setItemActiveIndicatorEnabled(false)
        setItemHorizontalTranslationEnabled(false)
        itemRippleColor = null
        background = null
        elevation = 0f
    }

    override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
        allowWrappedLabels(this)
        super.onMeasure(widthMeasureSpec, heightMeasureSpec)
    }

    private fun allowWrappedLabels(parent: ViewGroup) {
        for (i in 0 until parent.childCount) {
            when (val child = parent.getChildAt(i)) {
                is TextView -> {
                    if (child.maxLines != 2) child.maxLines = 2
                    if (child.ellipsize != null) child.ellipsize = null
                }
                is ViewGroup -> allowWrappedLabels(child)
            }
        }
    }

    override fun onLayout(changed: Boolean, left: Int, top: Int, right: Int, bottom: Int) {
        super.onLayout(changed, left, top, right, bottom)
        val center = itemCenter(R.id.navigation_search) ?: width / 2f
        if (width != dockWidth || height != dockHeight || center != searchX) {
            dockWidth = width
            dockHeight = height
            searchX = center
            searchRadius = minOf(23f * density, width / (menu.size().coerceAtLeast(1) * 2f) - 2f * density)
                .coerceAtLeast(1f)
            buildDock()
        }
        for (index in 0 until menu.size()) {
            val id = menu.getItem(index).itemId
            val item = findViewById<View>(id) ?: continue
            if (id == R.id.navigation_search) {
                item.translationY = 0f
                val container = item.findViewById<View>(MaterialR.id.navigation_bar_item_icon_container)
                val icon = item.findViewById<ImageView>(MaterialR.id.navigation_bar_item_icon_view)
                if (container != null && icon != null) {
                    bounds.set(0, 0, icon.width, icon.height)
                    offsetDescendantRectToMyCoords(icon, bounds)
                    val adjustment = searchY - bounds.exactCenterY()
                    if (abs(container.translationY - adjustment) > 0.5f) container.translationY = adjustment
                    if (icon.imageTintList != searchIconTint) icon.imageTintList = searchIconTint
                }
                item.findViewById<View>(MaterialR.id.navigation_bar_item_labels_group)?.translationY = 8f * density
            } else {
                item.translationY = 8f * density
            }
        }
        updateSelection()
    }

    private fun buildDock() {
        val left = density
        val right = width - density
        val top = 27f * density
        val bottom = height - density
        if (bottom <= top || right <= left) {
            dockPath.rewind()
            return
        }
        val radius = minOf(21f * density, (bottom - top) * 0.48f)
        val notchBottom = minOf(searchY + searchRadius + 5f * density, bottom - 22f * density)
        val shoulder = searchRadius + 16f * density
        val bend = searchRadius * 0.92f
        dockPath.rewind()
        dockPath.moveTo(left + radius, top)
        dockPath.lineTo(searchX - shoulder, top)
        dockPath.cubicTo(searchX - bend, top, searchX - bend, notchBottom, searchX, notchBottom)
        dockPath.cubicTo(searchX + bend, notchBottom, searchX + bend, top, searchX + shoulder, top)
        dockPath.lineTo(right - radius, top)
        dockPath.quadTo(right, top, right, top + radius)
        dockPath.lineTo(right, bottom - radius)
        dockPath.quadTo(right, bottom, right - radius, bottom)
        dockPath.lineTo(left + radius, bottom)
        dockPath.quadTo(left, bottom, left, bottom - radius)
        dockPath.lineTo(left, top + radius)
        dockPath.quadTo(left, top, left + radius, top)
        dockPath.close()
    }

    private fun updateSelection() {
        selectionId = selectedItemId
        val center = itemCenter(selectionId) ?: return
        if (target != center) moveSelection(center)
    }

    override fun dispatchDraw(canvas: Canvas) {
        if (selectionId != selectedItemId) updateSelection()
        paint.color = 0xFF1B1F23.toInt()
        canvas.drawPath(dockPath, paint)
        paint.color = 0xFFC6EE92.toInt()
        canvas.drawCircle(searchX, searchY, searchRadius, paint)
        if (target.isFinite()) {
            val x = spring.position.coerceIn(12f * density, (width - 12f * density).coerceAtLeast(12f * density))
            val y = height - 7f * density
            canvas.drawRoundRect(x - 6f * density, y - density, x + 6f * density,
                y + density, density, density, paint)
        }
        super.dispatchDraw(canvas)
    }

    private fun itemCenter(id: Int): Float? {
        val item = findViewById<View>(id) ?: return null
        if (item.width <= 0) return null
        bounds.set(0, 0, item.width, item.height)
        offsetDescendantRectToMyCoords(item, bounds)
        return bounds.exactCenterX()
    }

    private fun moveSelection(next: Float) {
        val reduced = GlassMotion.reduced(context) ||
            (Build.VERSION.SDK_INT >= 26 && !ValueAnimator.areAnimatorsEnabled())
        if (!target.isFinite() || reduced) {
            stopFrames()
            spring.position = next
            spring.velocity = 0f
        } else if (target != next && !moving) {
            moving = true
            Choreographer.getInstance().postFrameCallback(frame)
        }
        target = next
    }

    private fun onFrame(time: Long) {
        if (!moving) return
        if (!isShown) {
            spring.position = target
            spring.velocity = 0f
            stopFrames()
            return
        }
        val seconds = if (previousFrame == 0L) 0f else (time - previousFrame) / 1_000_000_000f
        previousFrame = time
        spring.step(target, seconds)
        if (abs(spring.position - target) < 0.5f && abs(spring.velocity) < 9f) {
            spring.position = target
            spring.velocity = 0f
            stopFrames()
        } else {
            Choreographer.getInstance().postFrameCallback(frame)
        }
        invalidate()
    }

    private fun stopFrames() {
        if (moving) Choreographer.getInstance().removeFrameCallback(frame)
        moving = false
        previousFrame = 0L
    }

    override fun onDetachedFromWindow() {
        stopFrames()
        target = Float.NaN
        selectionId = View.NO_ID
        super.onDetachedFromWindow()
    }
}
