package com.soodoh.browse.ui.components.soodoh

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.BitmapShader
import android.graphics.ImageDecoder
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.annotation.RequiresApi
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import com.soodoh.browse.state.HomepageWallpaper
import com.soodoh.browse.ui.theme.Soodoh
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.isActive
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.random.Random

/**
 * Native Kotlin port of the monochromatic black and white shimmer wallpaper
 * from dmitthedazed/shimmer-tab (GradientShimmer shader), paired with a
 * downsampled app-private custom photo wallpaper loader.
 *
 * Uses an AGSL RuntimeShader on Android 13+ (API 33+) and a Compose Canvas
 * stripe gradient fallback on Android 10-12 (API 29-32).
 */
private object ShimmerSpec {
    const val GRAIN_SIZE = 180
    const val HASH_SCALE_X = 127.1
    const val HASH_SCALE_Y = 311.7
    const val HASH_OFFSET = 43758.5

    // Scaled cleanly for mobile portrait and tablet landscape widths
    const val STRIPE_MIN_DP = 44f
    const val STRIPE_TARGET_DP = 58f
    const val STRIPE_MAX_DP = 76f

    const val BAND_WIDTH = 0.48f
    const val MIN_STOP = 0.14f
    const val MAX_STOP = 0.96f

    // Intro reveal timing (adapted with a tighter mobile launch delay)
    const val INTRO_DELAY_MS = 160f
    const val INTRO_REVEAL_DURATION_MS = 840f
    const val INTRO_IDLE_BLEND_DURATION_MS = 500f
    const val INTRO_STAGGER_MS = 45f
    const val INTRO_START_CENTER = 0.96f
    const val INTRO_IDLE_CENTER = 0.50f

    // Continuous dual-sine wave parameters
    const val PRIMARY_SPEED = 0.42f
    const val PRIMARY_STRIPE_PHASE = 0.74f
    const val SECONDARY_SPEED = 0.26f
    const val SECONDARY_STRIPE_PHASE = 1.28f
    const val PRIMARY_AMPLITUDE = 0.19f
    const val SECONDARY_AMPLITUDE = 0.055f

    const val FULL_CIRCLE = (PI * 2.0).toFloat()
    const val EPSILON = 0.0001f

    // Exact monochromatic palettes from shimmer-tab themes.json (black / white)
    val darkStart = Color(0xFF000000)
    val darkEnd = Color(0xFF333333)
    const val DARK_ALPHA = 0.70f
    const val DARK_INTRO_ALPHA = 1.00f
    const val DARK_GRAIN_ALPHA = 0.15f
    const val DARK_GRAIN_LUMINANCE = 144f
    const val DARK_GRAIN_CONTRAST = 64f
    const val DARK_GRAIN_SATURATION = 32f

    val lightStart = Color(0xFFFBFBFB)
    val lightEnd = Color(0xFFBEBEBE)
    const val LIGHT_ALPHA = 0.68f
    const val LIGHT_INTRO_ALPHA = 0.90f
    const val LIGHT_GRAIN_ALPHA = 0.14f
    const val LIGHT_GRAIN_LUMINANCE = 192f
    const val LIGHT_GRAIN_CONTRAST = 52f
    const val LIGHT_GRAIN_SATURATION = 12f
}

private const val SHIMMER_AGSL = """
uniform float2 uSize;
uniform float uInverseDpr;
uniform float uStripeCount;
uniform float uStripeWidth;
uniform float uGradientTop;
uniform float uGradientVerticalSpan;
uniform float uInverseGradientDenominator;
uniform float uWavePhase;
uniform float uSecondaryWavePhase;
uniform float uIntroActive;
uniform float uIntroElapsed;
uniform float uAlpha;
uniform float uIntroAlpha;
uniform float3 uStartColor;
uniform float3 uHighlightDelta;
uniform float uGrainAlpha;
uniform float uGrainLuminance;
uniform float uGrainContrast;
uniform float uGrainSaturation;
uniform shader uGrainNoise;

float clamp01(float v) {
    return clamp(v, 0.0, 1.0);
}

float easeOutCubic(float v) {
    float inv = 1.0 - v;
    return 1.0 - inv * inv * inv;
}

float3 overlayBlend(float3 base, float3 blend) {
    float3 low = 2.0 * base * blend;
    float3 high = 1.0 - 2.0 * (1.0 - base) * (1.0 - blend);
    return mix(low, high, step(float3(0.5), base));
}

half4 main(float2 fragCoord) {
    float2 pos = fragCoord * uInverseDpr;
    float maxIndex = max(0.0, uStripeCount - 1.0);
    float stripeIndex = clamp(floor(pos.x / max(uStripeWidth, 0.001)), 0.0, maxIndex);
    float stripeStart = stripeIndex * uStripeWidth;

    float centerIndex = maxIndex * 0.5;
    float centerDistance = mod(uStripeCount, 2.0) < 0.5 ? 0.5 : 0.0;
    float revealDelay = max(0.0, abs(stripeIndex - centerIndex) - centerDistance) * 45.0;
    float delayedElapsed = uIntroElapsed - revealDelay;

    float revealProgress = uIntroActive < 0.5
        ? 1.0
        : easeOutCubic(clamp01(delayedElapsed / 840.0));
    float idleProgress = uIntroActive < 0.5
        ? 1.0
        : easeOutCubic(clamp01((delayedElapsed - 840.0) / 500.0));

    float alpha = mix(uIntroAlpha, uAlpha, idleProgress);
    float primaryWave = sin(uWavePhase - stripeIndex * 0.74);
    float secondaryWave = sin(uSecondaryWavePhase + stripeIndex * 1.28);
    float idleCenter = 0.5 + primaryWave * 0.19 + secondaryWave * 0.055;
    float introCenter = mix(0.96, 0.50, revealProgress);
    float center = mix(introCenter, idleCenter, idleProgress);

    float bandStart = clamp(center - 0.48, 0.14, 0.96);
    float bandEnd = clamp(center + 0.48, 0.14, 0.96);

    float gradientAlpha = clamp01(alpha) * revealProgress;
    float outAlpha = gradientAlpha + alpha * (1.0 - gradientAlpha);
    float highlightStrength = gradientAlpha / max(outAlpha, 0.0001);

    float2 gradOffset = float2(pos.x - stripeStart, pos.y - uGradientTop);
    float2 gradAxis = float2(uStripeWidth, uGradientVerticalSpan);
    float gradPos = clamp01(dot(gradOffset, gradAxis) * uInverseGradientDenominator);

    float amount = 0.0;
    if (gradPos < bandStart) {
        amount = 1.0 - clamp01(gradPos / max(bandStart, 0.0001));
    } else if (gradPos < center) {
        amount = clamp01((gradPos - bandStart) / max(center - bandStart, 0.0001));
    } else if (gradPos < bandEnd) {
        amount = 1.0 - clamp01((gradPos - center) / max(bandEnd - center, 0.0001));
    }

    float3 color = uStartColor + uHighlightDelta * (amount * highlightStrength);

    float2 grainPos = mod(pos, 180.0);
    float3 noise = float3(uGrainNoise.eval(grainPos).rgb) - 0.5;
    float lum = uGrainLuminance + noise.r * uGrainContrast;
    float3 shift = noise * uGrainSaturation;
    float3 grain = clamp((float3(lum) + shift) / 255.0, 0.0, 1.0);
    color = mix(color, overlayBlend(color, grain), uGrainAlpha);

    return half4(color * outAlpha, outAlpha);
}
"""

private object ShimmerGrainCache {
    @Volatile
    private var cachedBitmap: Bitmap? = null

    fun bitmap(): Bitmap {
        cachedBitmap?.takeIf { !it.isRecycled }?.let { return it }
        return synchronized(this) {
            cachedBitmap?.takeIf { !it.isRecycled } ?: createGrainBitmap().also {
                cachedBitmap = it
            }
        }
    }

    private fun createGrainBitmap(): Bitmap {
        val size = ShimmerSpec.GRAIN_SIZE
        val pixels = IntArray(size * size)
        var p = 0
        for (y in 0 until size) {
            for (x in 0 until size) {
                val r = hashByte(x, y, 0, 0)
                val g = hashByte(x, y, 17, 3)
                val b = hashByte(x, y, 7, 29)
                // Keep alpha opaque (255) so GPU premultiplication never distorts noise channels.
                pixels[p++] = (0xFF shl 24) or (r shl 16) or (g shl 8) or b
            }
        }
        return Bitmap.createBitmap(pixels, size, size, Bitmap.Config.ARGB_8888)
    }

    private fun hashByte(x: Int, y: Int, ox: Int, oy: Int): Int {
        val v = sin(
            (x + ox) * ShimmerSpec.HASH_SCALE_X + (y + oy) * ShimmerSpec.HASH_SCALE_Y,
        ) * ShimmerSpec.HASH_OFFSET
        val frac = v - floor(v)
        return (frac * 255.0).roundToInt().coerceIn(0, 255)
    }
}

private fun stripeCountForWidthDp(widthDp: Float): Int {
    val safeW = widthDp.coerceAtLeast(1f)
    val minCount = max(1, ceil(safeW / ShimmerSpec.STRIPE_MAX_DP).toInt())
    val maxCount = max(1, floor(safeW / ShimmerSpec.STRIPE_MIN_DP).toInt())
    val targetCount = max(1, (safeW / ShimmerSpec.STRIPE_TARGET_DP).roundToInt())
    return targetCount.coerceIn(minCount, maxCount)
}

private fun isReducedMotion(context: Context): Boolean = runCatching {
    Settings.Global.getFloat(
        context.contentResolver,
        Settings.Global.ANIMATOR_DURATION_SCALE,
        1f,
    ) == 0f
}.getOrDefault(false)

/**
 * Renders the active homepage wallpaper behind Speed Dial shortcuts.
 */
@Composable
fun HomepageWallpaperBackdrop(
    wallpaper: HomepageWallpaper,
    photoPath: String,
    isDark: Boolean,
    isActive: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val colors = Soodoh.colors
    when (wallpaper) {
        HomepageWallpaper.NONE -> {
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .background(colors.bgSubtle),
            )
        }
        HomepageWallpaper.SHIMMER -> {
            ShimmerWallpaper(
                isDark = isDark,
                isActive = isActive,
                modifier = modifier.fillMaxSize(),
            )
        }
        HomepageWallpaper.PHOTO -> {
            val bitmap = rememberLoadedWallpaper(photoPath)
            Box(
                modifier = modifier
                    .fillMaxSize()
                    .background(colors.bgSubtle),
            ) {
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap,
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    // Light scrim so Speed Dial icons and labels remain readable on busy photos
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                if (isDark) Color.Black.copy(alpha = 0.24f)
                                else Color.White.copy(alpha = 0.16f),
                            ),
                    )
                }
            }
        }
    }
}

@Stable
private class ShimmerAnimationState(
    initialPrimary: Float,
    initialSecondary: Float,
    initialIntroElapsedMs: Float,
    initialIntroActive: Boolean,
) {
    var wavePhase by mutableFloatStateOf(initialPrimary)
    var secondaryWavePhase by mutableFloatStateOf(initialSecondary)
    var introElapsedMs by mutableFloatStateOf(initialIntroElapsedMs)
    var introActive by mutableStateOf(initialIntroActive)
}

/**
 * Live monochromatic black or white shimmer animation ported natively from shimmer-tab.
 * Plays the staggered center-out intro reveal on launch and switches smoothly with theme mode.
 * Reads animation state strictly in the draw phase (zero per-frame recompositions) and pauses
 * automatically when covered by full-screen overlays or when the host lifecycle is paused.
 */
@Composable
fun ShimmerWallpaper(
    isDark: Boolean,
    isActive: Boolean = true,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val reducedMotion = remember(context) { isReducedMotion(context) }
    val baseColor = if (isDark) ShimmerSpec.darkStart else ShimmerSpec.lightStart

    var isResumed by remember(lifecycleOwner) {
        mutableStateOf(lifecycleOwner.lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED))
    }
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_RESUME -> isResumed = true
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> isResumed = false
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val animState = remember(reducedMotion) {
        ShimmerAnimationState(
            initialPrimary = Random.nextFloat() * ShimmerSpec.FULL_CIRCLE,
            initialSecondary = Random.nextFloat() * ShimmerSpec.FULL_CIRCLE,
            initialIntroElapsedMs = if (reducedMotion) 10_000f else -ShimmerSpec.INTRO_DELAY_MS,
            initialIntroActive = !reducedMotion,
        )
    }

    val shouldAnimate = !reducedMotion && isActive && isResumed
    LaunchedEffect(shouldAnimate, reducedMotion) {
        if (reducedMotion) {
            animState.introActive = false
            return@LaunchedEffect
        }
        if (!shouldAnimate) return@LaunchedEffect
        var lastNanos = 0L
        val maxIntroMs = ShimmerSpec.INTRO_DELAY_MS +
            ShimmerSpec.INTRO_REVEAL_DURATION_MS +
            ShimmerSpec.INTRO_IDLE_BLEND_DURATION_MS +
            ShimmerSpec.INTRO_STAGGER_MS * 16f
        // Full display refresh during intro reveal; sleep cleanly between frames (~40 fps)
        // afterward so Choreographer goes idle instead of polling every 120 Hz vsync.
        while (this.isActive) {
            withFrameNanos { frameNanos ->
                if (lastNanos == 0L) {
                    lastNanos = frameNanos
                    return@withFrameNanos
                }
                val dtSec = ((frameNanos - lastNanos) / 1_000_000_000f).coerceIn(0f, 0.1f)
                lastNanos = frameNanos
                animState.wavePhase =
                    (animState.wavePhase + dtSec * ShimmerSpec.PRIMARY_SPEED) % ShimmerSpec.FULL_CIRCLE
                animState.secondaryWavePhase =
                    (animState.secondaryWavePhase + dtSec * ShimmerSpec.SECONDARY_SPEED) % ShimmerSpec.FULL_CIRCLE
                if (animState.introActive) {
                    animState.introElapsedMs += dtSec * 1000f
                    if (animState.introElapsedMs >= maxIntroMs) {
                        animState.introActive = false
                    }
                }
            }
            if (!animState.introActive) {
                delay(20L)
            }
        }
    }

    Box(modifier = modifier.background(baseColor)) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            ShimmerAgslSurface(
                isDark = isDark,
                animState = animState,
                modifier = Modifier.fillMaxSize(),
            )
        } else {
            ShimmerCanvasSurface(
                isDark = isDark,
                animState = animState,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }
}

@RequiresApi(Build.VERSION_CODES.TIRAMISU)
@Composable
private fun ShimmerAgslSurface(
    isDark: Boolean,
    animState: ShimmerAnimationState,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current.density.coerceAtLeast(1f)
    val shaderHolder = remember {
        val shader = RuntimeShader(SHIMMER_AGSL)
        val grainShader = BitmapShader(
            ShimmerGrainCache.bitmap(),
            Shader.TileMode.REPEAT,
            Shader.TileMode.REPEAT,
        )
        shader.setInputShader("uGrainNoise", grainShader)
        shader to ShaderBrush(shader)
    }

    Canvas(modifier = modifier) {
        val wDp = size.width / density
        val hDp = size.height / density
        if (wDp <= 1f || hDp <= 1f) return@Canvas

        val stripeCount = stripeCountForWidthDp(wDp)
        val stripeWidth = wDp / stripeCount
        val gradTop = hDp * -0.35f
        val gradSpan = hDp * 1.7f
        val invGradDenom = 1f / max(stripeWidth * stripeWidth + gradSpan * gradSpan, ShimmerSpec.EPSILON)

        val start = if (isDark) ShimmerSpec.darkStart else ShimmerSpec.lightStart
        val end = if (isDark) ShimmerSpec.darkEnd else ShimmerSpec.lightEnd
        val shader = shaderHolder.first
        shader.setFloatUniform("uSize", wDp, hDp)
        shader.setFloatUniform("uInverseDpr", 1f / density)
        shader.setFloatUniform("uStripeCount", stripeCount.toFloat())
        shader.setFloatUniform("uStripeWidth", stripeWidth)
        shader.setFloatUniform("uGradientTop", gradTop)
        shader.setFloatUniform("uGradientVerticalSpan", gradSpan)
        shader.setFloatUniform("uInverseGradientDenominator", invGradDenom)
        shader.setFloatUniform("uWavePhase", animState.wavePhase)
        shader.setFloatUniform("uSecondaryWavePhase", animState.secondaryWavePhase)
        shader.setFloatUniform("uIntroActive", if (animState.introActive) 1f else 0f)
        shader.setFloatUniform("uIntroElapsed", animState.introElapsedMs)
        shader.setFloatUniform("uAlpha", if (isDark) ShimmerSpec.DARK_ALPHA else ShimmerSpec.LIGHT_ALPHA)
        shader.setFloatUniform("uIntroAlpha", if (isDark) ShimmerSpec.DARK_INTRO_ALPHA else ShimmerSpec.LIGHT_INTRO_ALPHA)
        shader.setFloatUniform("uStartColor", start.red, start.green, start.blue)
        shader.setFloatUniform(
            "uHighlightDelta",
            end.red - start.red,
            end.green - start.green,
            end.blue - start.blue,
        )
        shader.setFloatUniform("uGrainAlpha", if (isDark) ShimmerSpec.DARK_GRAIN_ALPHA else ShimmerSpec.LIGHT_GRAIN_ALPHA)
        shader.setFloatUniform("uGrainLuminance", if (isDark) ShimmerSpec.DARK_GRAIN_LUMINANCE else ShimmerSpec.LIGHT_GRAIN_LUMINANCE)
        shader.setFloatUniform("uGrainContrast", if (isDark) ShimmerSpec.DARK_GRAIN_CONTRAST else ShimmerSpec.LIGHT_GRAIN_CONTRAST)
        shader.setFloatUniform("uGrainSaturation", if (isDark) ShimmerSpec.DARK_GRAIN_SATURATION else ShimmerSpec.LIGHT_GRAIN_SATURATION)

        drawRect(brush = shaderHolder.second, size = size)
    }
}

@Composable
private fun ShimmerCanvasSurface(
    isDark: Boolean,
    animState: ShimmerAnimationState,
    modifier: Modifier = Modifier,
) {
    val density = LocalDensity.current.density.coerceAtLeast(1f)
    Canvas(modifier = modifier) {
        drawShimmerFallbackStripes(
            isDark = isDark,
            density = density,
            wavePhase = animState.wavePhase,
            secondaryWavePhase = animState.secondaryWavePhase,
            introActive = animState.introActive,
            introElapsedMs = animState.introElapsedMs,
        )
    }
}

private fun DrawScope.drawShimmerFallbackStripes(
    isDark: Boolean,
    density: Float,
    wavePhase: Float,
    secondaryWavePhase: Float,
    introActive: Boolean,
    introElapsedMs: Float,
) {
    val wDp = size.width / density
    if (wDp <= 1f || size.height <= 1f) return
    val stripeCount = stripeCountForWidthDp(wDp)
    val stripeWidthPx = size.width / stripeCount
    val start = if (isDark) ShimmerSpec.darkStart else ShimmerSpec.lightStart
    val end = if (isDark) ShimmerSpec.darkEnd else ShimmerSpec.lightEnd
    val baseAlpha = if (isDark) ShimmerSpec.DARK_ALPHA else ShimmerSpec.LIGHT_ALPHA
    val introAlpha = if (isDark) ShimmerSpec.DARK_INTRO_ALPHA else ShimmerSpec.LIGHT_INTRO_ALPHA

    val centerIndex = (stripeCount - 1) * 0.5f
    val centerDist = if (stripeCount % 2 == 0) 0.5f else 0f
    val gradTopY = size.height * -0.35f
    val gradBottomY = gradTopY + size.height * 1.7f

    for (i in 0 until stripeCount) {
        val delay = max(0f, abs(i - centerIndex) - centerDist) * ShimmerSpec.INTRO_STAGGER_MS
        val delayedElapsed = introElapsedMs - delay
        val revealProgress = if (!introActive) 1f else easeOutCubic((delayedElapsed / ShimmerSpec.INTRO_REVEAL_DURATION_MS).coerceIn(0f, 1f))
        val idleProgress = if (!introActive) 1f else easeOutCubic(((delayedElapsed - ShimmerSpec.INTRO_REVEAL_DURATION_MS) / ShimmerSpec.INTRO_IDLE_BLEND_DURATION_MS).coerceIn(0f, 1f))

        val alpha = introAlpha + (baseAlpha - introAlpha) * idleProgress
        val primary = sin(wavePhase - i * ShimmerSpec.PRIMARY_STRIPE_PHASE)
        val secondary = sin(secondaryWavePhase + i * ShimmerSpec.SECONDARY_STRIPE_PHASE)
        val idleCenter = 0.5f + primary * ShimmerSpec.PRIMARY_AMPLITUDE + secondary * ShimmerSpec.SECONDARY_AMPLITUDE
        val introCenter = ShimmerSpec.INTRO_START_CENTER + (ShimmerSpec.INTRO_IDLE_CENTER - ShimmerSpec.INTRO_START_CENTER) * revealProgress
        val center = introCenter + (idleCenter - introCenter) * idleProgress
        val bandStart = (center - ShimmerSpec.BAND_WIDTH).coerceIn(ShimmerSpec.MIN_STOP, ShimmerSpec.MAX_STOP)
        val bandEnd = (center + ShimmerSpec.BAND_WIDTH).coerceIn(ShimmerSpec.MIN_STOP, ShimmerSpec.MAX_STOP)
        val highlightStrength = alpha.coerceIn(0f, 1f) * revealProgress
        val peak = lerp(start, end, highlightStrength)
        val leftX = i * stripeWidthPx
        val drawWidth = if (i == stripeCount - 1) size.width - leftX else stripeWidthPx + 0.5f

        val brush = Brush.linearGradient(
            colorStops = arrayOf(
                0f to peak,
                bandStart to start,
                center to peak,
                bandEnd to start,
                1f to start,
            ),
            start = Offset(leftX, gradTopY),
            end = Offset(leftX + stripeWidthPx, gradBottomY),
        )
        drawRect(
            brush = brush,
            topLeft = Offset(leftX, 0f),
            size = Size(drawWidth, size.height),
        )
    }
}

private fun easeOutCubic(value: Float): Float {
    val inv = 1f - value
    return 1f - inv * inv * inv
}

/**
 * Static preview swatch for the Settings background picker (zero live frame loop).
 */
@Composable
fun ShimmerWallpaperPreview(
    isDark: Boolean,
    modifier: Modifier = Modifier,
) {
    val start = if (isDark) ShimmerSpec.darkStart else ShimmerSpec.lightStart
    val end = if (isDark) ShimmerSpec.darkEnd else ShimmerSpec.lightEnd
    val stripeColor = if (isDark) Color.White.copy(alpha = 0.08f) else Color.Black.copy(alpha = 0.07f)
    Canvas(modifier = modifier) {
        drawRect(
            brush = Brush.verticalGradient(listOf(start, lerp(start, end, 0.72f))),
            size = size,
        )
        val count = 7
        val w = size.width / count
        for (i in 0 until count) {
            if (i % 2 == 0) {
                drawRect(
                    color = stripeColor,
                    topLeft = Offset(i * w, 0f),
                    size = Size(w, size.height),
                )
            }
        }
    }
}

/**
 * Decodes and remembers a custom wallpaper photo off the main thread.
 */
@Composable
fun rememberLoadedWallpaper(path: String, maxDimensionPx: Int = 1600): ImageBitmap? {
    var bitmap by remember(path) { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(path) {
        if (path.isBlank()) {
            bitmap = null
            return@LaunchedEffect
        }
        bitmap = withContext(Dispatchers.IO) {
            decodeSampledBitmap(path, maxDimensionPx)?.asImageBitmap()
        }
    }
    return bitmap
}

/**
 * Copies and downsamples a user-picked image URI into app-private storage so the
 * wallpaper survives restarts and permission revocations with low RAM usage.
 */
suspend fun importWallpaperPhoto(
    context: Context,
    sourceUri: Uri,
    maxDimensionPx: Int = 1600,
): String? = withContext(Dispatchers.IO) {
    runCatching {
        val dir = File(context.filesDir, "wallpapers").apply { mkdirs() }
        val decoded = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) {
            val source = ImageDecoder.createSource(context.contentResolver, sourceUri)
            ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
                decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
                val longest = max(info.size.width, info.size.height)
                if (longest > maxDimensionPx) {
                    val scale = maxDimensionPx.toFloat() / longest.toFloat()
                    decoder.setTargetSize(
                        max(1, (info.size.width * scale).roundToInt()),
                        max(1, (info.size.height * scale).roundToInt()),
                    )
                }
            }
        } else {
            null
        } ?: return@runCatching null

        val dest = File(dir, "custom_home_${System.currentTimeMillis()}.jpg")
        FileOutputStream(dest).use { out ->
            decoded.compress(Bitmap.CompressFormat.JPEG, 88, out)
        }
        decoded.recycle()

        // Remove older saved wallpaper files so storage never accumulates
        dir.listFiles()?.forEach { old ->
            if (old.absolutePath != dest.absolutePath) {
                runCatching { old.delete() }
            }
        }
        dest.absolutePath
    }.getOrNull()
}

fun clearWallpaperPhoto(path: String) {
    if (path.isBlank()) return
    runCatching { File(path).delete() }
}

private fun decodeSampledBitmap(path: String, maxDim: Int): Bitmap? {
    val file = File(path)
    if (!file.isFile) return null
    val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
    BitmapFactory.decodeFile(path, bounds)
    if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
    val sample = computeInSampleSize(bounds.outWidth, bounds.outHeight, maxDim)
    val opts = BitmapFactory.Options().apply {
        inSampleSize = sample
        inPreferredConfig = Bitmap.Config.RGB_565
    }
    return BitmapFactory.decodeFile(path, opts)
}

private fun computeInSampleSize(width: Int, height: Int, maxDim: Int): Int {
    var sample = 1
    var w = width
    var h = height
    while (max(w, h) > maxDim) {
        sample *= 2
        w /= 2
        h /= 2
    }
    return max(1, sample)
}
