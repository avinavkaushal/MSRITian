package dev.msritian.ui

import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.IntSize

// Distance from the rounded rectangle's inner spine gives a continuous normal
// around both ends. Keep the page nearly its own size so it does not visibly
// stretch under the dock; only the rim bends a little inward.
private const val GLASS = """
    uniform shader page;
    uniform float2 bounds;
    uniform float dp;
    uniform float night;
    uniform float frost;
    uniform float3 surfaceColor;

    half4 main(float2 xy) {
        float2 center = bounds * 0.5;
        float2 p = xy - center;
        float r = min(30.0 * dp, center.y);
        float2 spine = center - float2(r);
        float2 v = p - clamp(p, -spine, spine);
        float len = length(v);
        float2 n = v / max(len, 0.001);
        float depth = max(0.0, r - len) / dp;
        float bevel = 1.0 - smoothstep(0.0, 19.0, depth);
        float2 sampleAt = center + p * float2(0.998, 0.985) - n * (bevel * 4.0 * dp);
        half3 scene = page.eval(sampleAt).rgb;

        // Keep the bevel clear. Frost the center underneath the controls.
        float tint = frost * mix(0.46, 0.15, bevel);
        half3 glass = mix(scene, half3(surfaceColor), tint);
        float light = dot(n, float2(-0.48, -0.877));
        float shine = pow(abs(light), 4.0) * (1.0 - smoothstep(0.0, 2.2, depth));
        glass = mix(glass, half3(1.0), shine * mix(0.78, 0.38, night));
        return half4(glass, 1.0);
    }
"""

@androidx.annotation.RequiresApi(33)
private fun navigationLens(lens: RuntimeShader, size: IntSize, density: Float, dark: Boolean, frost: Float, blurRadiusDp: Float): RenderEffect {
    lens.apply {
        setFloatUniform("bounds", size.width.toFloat(), size.height.toFloat())
        setFloatUniform("dp", density)
        setFloatUniform("night", if (dark) 1f else 0f)
        setFloatUniform("frost", frost)
        val surface = if (dark) msritianDarkColors().surface else msritianLightColors().surface
        setFloatUniform("surfaceColor", surface.red, surface.green, surface.blue)
    }
    val blur = blurRadiusDp * density * frost
    return RenderEffect.createChainEffect(
        RenderEffect.createRuntimeShaderEffect(lens, "page"),
        RenderEffect.createBlurEffect(blur, blur, Shader.TileMode.CLAMP),
    )
}

@Composable
internal fun BoxScope.NavigationGlass(backdrop: GraphicsLayer?, dark: Boolean, frost: Float = 1f, blurRadiusDp: Float = 1.65f) {
    if (android.os.Build.VERSION.SDK_INT < 33) {
        Box(Modifier.matchParentSize().background(MaterialTheme.colorScheme.surface))
        return
    }
    ShaderGlass(backdrop, dark, frost, blurRadiusDp)
}

@androidx.annotation.RequiresApi(33)
@Composable
private fun BoxScope.ShaderGlass(backdrop: GraphicsLayer?, dark: Boolean, frost: Float, blurRadiusDp: Float) {
    val colors = MaterialTheme.colorScheme
    var origin by remember { mutableStateOf(Offset.Zero) }
    var bounds by remember { mutableStateOf(IntSize.Zero) }
    val density = LocalDensity.current.density
    val hardware = LocalView.current.isHardwareAccelerated
    // Animated widths update layer properties without recompiling the lens or recomposing.
    val shader = remember(hardware) {
        if (hardware) runCatching { RuntimeShader(GLASS) }.getOrNull() else null
    }
    // Fade the composited lens. Its shader and blur stay constant while scrolling.
    val effect by remember(shader, density, dark, frost, blurRadiusDp) {
        derivedStateOf {
            if (bounds == IntSize.Zero || shader == null) null else try {
                navigationLens(shader, bounds, density, dark, frost, blurRadiusDp).asComposeRenderEffect()
            } catch (_: IllegalArgumentException) {
                null
            }
        }
    }
    Canvas(
        Modifier.matchParentSize()
            .onGloballyPositioned {
                origin = it.positionInRoot()
                bounds = it.size
            }
            .graphicsLayer { renderEffect = effect },
    ) {
        drawRect(if (effect == null) colors.surface.copy(alpha = 0.88f) else colors.background)
        if (effect != null && backdrop != null) translate(-origin.x, -origin.y) { drawLayer(backdrop) }
    }
}

@Composable
internal fun glassActionBorder(): BorderStroke {
    val colors = MsritianTheme.colors
    return BorderStroke(1.dp, Brush.linearGradient(listOf(
        GlassWhite.copy(alpha = if (colors.isDark) .42f else .98f),
        colors.text.copy(alpha = if (colors.isDark) .10f else .14f),
        GlassWhite.copy(alpha = if (colors.isDark) .24f else .88f),
    )))
}

@Composable
internal fun Modifier.glassActionShape(): Modifier =
    shadow(5.dp, CircleShape).border(glassActionBorder(), CircleShape)

@Composable
internal fun BoxScope.GlassActionFill(backdrop: GraphicsLayer? = null, tint: Color = MsritianTheme.colors.accentContainer) {
    // Header controls are inside the recorded page. Sampling that layer here would recurse.
    NavigationGlass(backdrop, MsritianTheme.colors.isDark)
    Box(Modifier.matchParentSize().padding(3.dp).background(tint.copy(alpha = .56f), CircleShape))
}
