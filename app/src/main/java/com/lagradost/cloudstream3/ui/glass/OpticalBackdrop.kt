package com.lagradost.cloudstream3.ui.glass

import android.content.Context
import android.graphics.Canvas
import android.graphics.RectF
import android.graphics.RenderEffect
import android.graphics.RenderNode
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.os.Build
import android.view.View
import androidx.annotation.RequiresApi

/** Samples the dock-sized region of the content's hardware display list. */
@RequiresApi(31)
internal class OpticalBackdrop(context: Context) {
    private val density = context.resources.displayMetrics.density
    private val node = RenderNode("StreamX dock backdrop")
    private val sourceLocation = IntArray(2)
    private val dockLocation = IntArray(2)
    private val reduced = context.getSystemService(android.app.ActivityManager::class.java)
        ?.isLowRamDevice == true
    private val blur = RenderEffect.createBlurEffect(4 * density, 4 * density, Shader.TileMode.CLAMP)
    private val refraction = if (Build.VERSION.SDK_INT >= 33 && !reduced) GlassRefraction(blur) else null
    private var lastSample = Long.MIN_VALUE
    private var failed = false

    init {
        node.setRenderEffect(refraction?.effect ?: blur)
    }

    fun draw(canvas: Canvas, source: View, dock: View, bounds: RectF, lens: RectF, time: Long, velocity: Float): Boolean {
        if (failed || !source.isShown || source.width <= 0 || source.height <= 0) return false
        try {
            val hasDisplayList = node.hasDisplayList()
            if (!hasDisplayList || (time != lastSample && (lastSample == Long.MIN_VALUE || time - lastSample >= 32_000_000L))) {
                dock.getLocationInWindow(dockLocation)
                source.getLocationInWindow(sourceLocation)
                val xOffset = sourceLocation[0] - dockLocation[0]
                val yOffset = sourceLocation[1] - dockLocation[1]
                if (yOffset + source.height <= bounds.top) return false
                val width = dock.width.coerceAtLeast(1)
                val height = dock.height.coerceAtLeast(1)
                node.setPosition(0, 0, width, height)
                val recording = node.beginRecording(width, height)
                try {
                    recording.translate(xOffset.toFloat(), yOffset.toFloat())
                    source.draw(recording)
                } finally {
                    node.endRecording()
                }
                lastSample = time
            }
            if (Build.VERSION.SDK_INT >= 33) refraction?.update(bounds, lens, velocity)
            canvas.drawRenderNode(node)
            return true
        } catch (_: RuntimeException) {
            failed = true
            discard()
            return false
        }
    }

    fun discard() {
        node.discardDisplayList()
        lastSample = Long.MIN_VALUE
    }
}

@RequiresApi(33)
internal class GlassRefraction(blur: RenderEffect) {
    private val shader = RuntimeShader(
        """
        uniform shader content;
        uniform float4 capsule;
        uniform float flow;
        uniform float4 lens;
        half4 main(float2 xy) {
            float2 center = capsule.xy;
            float2 size = max(capsule.zw, float2(1.0));
            float2 p = (xy - center) / size;
            float edge = smoothstep(0.35, 1.05, length(p));
            float2 offset = (center - xy) * (0.035 + edge * 0.075);
            offset.x += flow * (1.0 - abs(clamp(p.y, -1.0, 1.0))) * edge;
            float2 local = (xy - lens.xy) / max(lens.zw, float2(1.0));
            float focus = 1.0 - smoothstep(0.48, 1.15, length(local));
            offset += (lens.xy - xy) * focus * 0.14;
            float band = edge * 0.8 + focus * 0.25;
            half4 color = content.eval(xy + offset);
            half red = content.eval(xy + offset + float2(band, 0)).r;
            half blue = content.eval(xy + offset - float2(band, 0)).b;
            return half4(red, color.g, blue, color.a);
        }
        """.trimIndent()
    )
    val effect = RenderEffect.createChainEffect(RenderEffect.createRuntimeShaderEffect(shader, "content"), blur)

    fun update(bounds: RectF, lens: RectF, velocity: Float) {
        shader.setFloatUniform("capsule", bounds.centerX(), bounds.centerY(), bounds.width() / 2, bounds.height() / 2)
        shader.setFloatUniform("lens", lens.centerX(), lens.centerY(), lens.width() / 2, lens.height() / 2)
        shader.setFloatUniform("flow", (velocity * .45f).coerceIn(-5f, 5f))
    }
}
