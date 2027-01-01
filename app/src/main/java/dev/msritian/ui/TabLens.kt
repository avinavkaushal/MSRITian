package dev.msritian.ui

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView

// The capsule spans the row's full height, so the lens field is a stadium.
// Distances are measured from its edge in dp. The bevel band is 12 dp wide on
// both sides, samples pull up to 1.7 dp toward the rim and split by 0.45 dp for
// dispersion. Keeping the profile inside the shader avoids extra uniforms.
private const val TAB_LENS_SHADER = """
    uniform shader content;
    uniform float2 size;
    uniform float3 capsule;
    uniform float lift;
    uniform float dp;

    half4 main(float2 xy) {
        if (size.x < 1.0 || size.y < 1.0 || capsule.y < 1.0) return content.eval(xy);

        // Signed distance to the stadium edge: positive under the glass.
        float h = size.y;
        float2 center = float2(capsule.x, h * 0.5);
        float2 halfSize = float2(capsule.y * 0.5, capsule.z * 0.5);
        float r = min(halfSize.x, halfSize.y);
        float2 spine = halfSize - float2(r);
        float2 v = xy - center;
        float2 q = v - clamp(v, -spine, spine);
        float len = length(q);
        float sd = (r - len) / dp;

        // Lifting drifts content outward a touch; the rim stays continuous.
        float under = smoothstep(-1.5, 4.0, sd);
        float2 p = center + (xy - center) / (1.0 + 0.04 * lift * under);

        // The bevel peaks at the rim and fades on both sides of it.
        float band = 1.0 - smoothstep(0.0, 12.0, abs(sd));
        float bend = band * band;
        float2 n = q / max(len, 1e-3);
        float2 limit = size - float2(1.0);

        // Samples converge on the rim: glyphs stretch just inside the glass and
        // compress just outside, so labels bend as the capsule travels past.
        float2 at = clamp(p + n * (1.7 * dp * bend), float2(0.0), limit);

        // Dispersion takes one channel from each side of the normal. Alpha stays
        // with the undisplaced sample and every channel is capped by it, so the
        // layer remains premultiplied and transparent gaps never pick up a halo.
        float split = 0.45 * dp * bend;
        half4 base = content.eval(at);
        half4 warm = content.eval(clamp(at - n * split, float2(0.0), limit));
        half4 cool = content.eval(clamp(at + n * split, float2(0.0), limit));
        half a = base.a;
        return half4(min(half3(warm.r, base.g, cool.b), half3(a)), a);
    }
"""

@androidx.annotation.RequiresApi(33)
private class TabLensEffect(density: Float) {
    private val shader = RuntimeShader(TAB_LENS_SHADER)
    private var lastEffect: androidx.compose.ui.graphics.RenderEffect? = null
    private val last = FloatArray(6)
    init { shader.setFloatUniform("dp", density) }

    fun update(width: Float, height: Float, centerX: Float, capsuleWidth: Float, capsuleHeight: Float, lift: Float): androidx.compose.ui.graphics.RenderEffect {
        lastEffect?.let {
            if (last[0] == width && last[1] == height && last[2] == centerX &&
                last[3] == capsuleWidth && last[4] == capsuleHeight && last[5] == lift) return it
        }
        shader.setFloatUniform("size", width, height)
        shader.setFloatUniform("capsule", centerX, capsuleWidth, capsuleHeight)
        shader.setFloatUniform("lift", lift)
        // Android snapshots the uniforms when creating the effect.
        return RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect().also { effect ->
            last[0] = width
            last[1] = height
            last[2] = centerX
            last[3] = capsuleWidth
            last[4] = capsuleHeight
            last[5] = lift
            lastEffect = effect
        }
    }
}

/**
 * Refracts the tab icons and labels around the capsule drawn behind them.
 *
 * [centerX] and [widthPx] describe the moving capsule in the row's local pixels;
 * the height includes the lifted rim. [lift] runs from 0 at rest to 1 while the capsule
 * is picked up and adds a slight magnification. Only the bevel band is displaced,
 * so text away from the rim stays sharp.
 *
 * The compiled shader is cached; moving uniforms are written from the layer's
 * update block, which keeps a drag off the recomposition path. Without hardware
 * acceleration or AGSL support the modifier is returned unchanged, leaving the
 * labels fully readable.
 */
@Composable
internal fun Modifier.tabLens(
    centerX: () -> Float,
    widthPx: () -> Float,
    heightScale: () -> Float,
    lift: () -> Float,
    onlyWhenLifted: Boolean = false,
): Modifier {
    if (android.os.Build.VERSION.SDK_INT < 33) return this
    val density = LocalDensity.current.density
    val hardware = LocalView.current.isHardwareAccelerated
    val lens = remember(density, hardware) {
        if (!hardware) return@remember null
        try {
            TabLensEffect(density)
        } catch (_: RuntimeException) {
            // A rejected shader leaves plain labels rather than a blank row.
            null
        }
    } ?: return this
    return graphicsLayer {
        if (size.width > 0f && size.height > 0f) {
            val width = widthPx().takeIf { it.isFinite() }?.coerceAtLeast(1f) ?: 1f
            val center = centerX().takeIf { it.isFinite() } ?: (size.width * 0.5f)
            val raised = lift().takeIf { it.isFinite() }?.coerceIn(0f, 1f) ?: 0f
            renderEffect = if (onlyWhenLifted && raised == 0f) null else lens.update(size.width, size.height, center, width, size.height * heightScale(), raised)
        }
    }
}
