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
internal class OpticalBackdrop(context: Context, quality: GlassQuality) {
    private val density = context.resources.displayMetrics.density
    private val node = RenderNode("StreamX dock backdrop")
    private val sourceLocation = IntArray(2)
    private val dockLocation = IntArray(2)
    private val scale = quality.sampleScale
    private val blurRadius = 9 * density * scale
    private val blur = RenderEffect.createBlurEffect(blurRadius, blurRadius, Shader.TileMode.CLAMP)
    private val refraction = if (Build.VERSION.SDK_INT >= 33 && quality == GlassQuality.FLAGSHIP) GlassRefraction(blur) else null
    private val shaderBounds = RectF()
    private val noLens = RectF()
    private var failed = false

    init {
        node.setRenderEffect(refraction?.effect ?: blur)
    }

    fun sample(source: View, dock: View, bounds: RectF): Boolean {
        if (failed || !source.isShown || source.width <= 0 || source.height <= 0 || bounds.isEmpty) return false
        return try {
            dock.getLocationInWindow(dockLocation)
            source.getLocationInWindow(sourceLocation)
            val x = sourceLocation[0] - dockLocation[0] - bounds.left
            val y = sourceLocation[1] - dockLocation[1] - bounds.top
            // A partial capture would create a visible seam through the frosted surface.
            if (y > 1f || y + source.height < bounds.height() - 1f) {
                val hadSample = node.hasDisplayList()
                discard()
                return hadSample
            }
            val width = kotlin.math.ceil(bounds.width() * scale).toInt().coerceAtLeast(1)
            val height = kotlin.math.ceil(bounds.height() * scale).toInt().coerceAtLeast(1)
            node.setPosition(0, 0, width, height)
            val recording = node.beginRecording(width, height)
            try {
                recording.clipRect(0f, 0f, width.toFloat(), height.toFloat())
                recording.scale(scale, scale)
                recording.translate(x, y)
                source.draw(recording)
            } finally {
                node.endRecording()
            }
            shaderBounds.set(0f, 0f, width.toFloat(), height.toFloat())
            if (Build.VERSION.SDK_INT >= 33) refraction?.update(shaderBounds, noLens, 0f)
            true
        } catch (_: RuntimeException) {
            failed = true
            discard()
            false
        }
    }

    fun draw(canvas: Canvas, bounds: RectF): Boolean {
        if (!canvas.isHardwareAccelerated || !node.hasDisplayList()) return false
        canvas.save()
        canvas.translate(bounds.left, bounds.top)
        canvas.scale(bounds.width() / node.width, bounds.height() / node.height)
        canvas.drawRenderNode(node)
        canvas.restore()
        return true
    }

    fun discard() {
        node.discardDisplayList()
    }

}

@RequiresApi(33)
internal class GlassRefraction(private val blur: RenderEffect?, lensOnly: Boolean = false) {
    private val shader = RuntimeShader(
        """
        uniform shader content;
        uniform float4 capsule;
        uniform float flow;
        uniform float4 lens;
        uniform float lensOnly;
        half4 main(float2 xy) {
            float2 offset;
            float band;
            float coverage = 1.0;
            if (lensOnly > 0.5) {
                // The RenderNode and lens uniforms both use dock-local pixels.
                float2 delta = xy - lens.xy;
                float radius = min(lens.z, lens.w);
                float2 q = abs(delta) - (lens.zw - radius);
                float distance = length(max(q, float2(0.0))) + min(max(q.x, q.y), 0.0) - radius;
                float rim = smoothstep(-0.42, 0.0, distance / max(radius, 1.0));
                coverage = smoothstep(0.03, 0.55, rim);
                if (coverage < 0.01) return half4(0.0);
                offset = -delta * (0.19 * rim);
                band = rim * 1.8;
            } else {
                float2 center = capsule.xy;
                float2 size = max(capsule.zw, float2(1.0));
                float2 p = (xy - center) / size;
                float edge = smoothstep(0.35, 1.05, length(p));
                offset = (center - xy) * (0.035 + edge * 0.075);
                offset.x += flow * (1.0 - abs(clamp(p.y, -1.0, 1.0))) * edge;
                float2 local = (xy - lens.xy) / max(lens.zw, float2(1.0));
                float focus = 1.0 - smoothstep(0.48, 1.15, length(local));
                offset += (lens.xy - xy) * focus * 0.14;
                band = edge * 0.8 + focus * 0.25;
            }
            half4 color = content.eval(xy + offset);
            if (band < 0.01) return color;
            half red = content.eval(xy + offset + float2(band, 0)).r;
            half blue = content.eval(xy + offset - float2(band, 0)).b;
            return half4(red, color.g, blue, color.a) * half(coverage);
        }
        """.trimIndent()
    )
    init {
        shader.setFloatUniform("lensOnly", if (lensOnly) 1f else 0f)
    }

    val effect: RenderEffect get() = RenderEffect.createRuntimeShaderEffect(shader, "content").let { refraction ->
        if (blur == null) refraction else RenderEffect.createChainEffect(refraction, blur)
    }

    fun update(bounds: RectF, lens: RectF, velocity: Float) {
        shader.setFloatUniform("capsule", bounds.centerX(), bounds.centerY(), bounds.width() / 2, bounds.height() / 2)
        shader.setFloatUniform("lens", lens.centerX(), lens.centerY(), lens.width() / 2, lens.height() / 2)
        shader.setFloatUniform("flow", (velocity * .45f).coerceIn(-5f, 5f))
    }
}

/** Replays the dock display list only inside the moving lens. */
@RequiresApi(33)
internal class DockLensOptics {
    private val node = RenderNode("StreamX selection optics")
    private val clip = android.graphics.Path()
    private val shader = GlassRefraction(
        blur = null,
        lensOnly = true,
    )

    private val appliedLens = RectF()

    fun record(width: Int, height: Int, draw: (Canvas) -> Unit) {
        node.setPosition(0, 0, width, height)
        val canvas = node.beginRecording(width, height)
        try {
            draw(canvas)
        } finally {
            node.endRecording()
        }
    }

    fun draw(canvas: Canvas, capsule: RectF, lens: RectF, opacity: Float) {
        if (!canvas.isHardwareAccelerated || !node.hasDisplayList()) return
        node.alpha = opacity
        if (appliedLens != lens) {
            shader.update(capsule, lens, 0f)
            node.setRenderEffect(shader.effect)
            appliedLens.set(lens)
        }
        clip.rewind()
        val radius = minOf(lens.height(), lens.width()) / 2f
        clip.addRoundRect(lens, radius, radius, android.graphics.Path.Direction.CW)
        val save = canvas.save()
        canvas.clipPath(clip)
        canvas.drawRenderNode(node)
        canvas.restoreToCount(save)
    }
}
