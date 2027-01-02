package com.cohra.browser.ui.components

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cohra.browser.engine.FaviconCache
import com.cohra.browser.engine.extractCleanHost
import com.cohra.browser.ui.theme.Cohra
import com.cohra.browser.ui.theme.CohraType

private val InvertColorFilter = ColorFilter.colorMatrix(
    ColorMatrix(
        floatArrayOf(
            -1f, 0f, 0f, 0f, 255f,
            0f, -1f, 0f, 0f, 255f,
            0f, 0f, -1f, 0f, 255f,
            0f, 0f, 0f, 1f, 0f,
        ),
    ),
)

/**
 * Detects monochrome transparent logos (like GitHub's white octocat on transparent PNG)
 * that would otherwise vanish against a matching light/dark tile surface.
 *
 * Requires meaningful background transparency AND near-uniform opaque ink so rounded-corner
 * icons that already carry internal contrast (e.g., Wikipedia's black serif W on white) are
 * never inverted.
 */
private fun shouldInvertForSurface(bitmap: Bitmap, isLightSurface: Boolean): Boolean {
    if (bitmap.isRecycled || bitmap.width < 4 || bitmap.height < 4) return false
    var transparentCount = 0
    var opaqueCount = 0
    var darkOpaqueCount = 0
    var brightOpaqueCount = 0
    var lumSum = 0f
    var chromaSum = 0f
    val stepX = (bitmap.width / 16).coerceAtLeast(1)
    val stepY = (bitmap.height / 16).coerceAtLeast(1)
    var y = stepY / 2
    while (y < bitmap.height) {
        var x = stepX / 2
        while (x < bitmap.width) {
            val px = bitmap.getPixel(x, y)
            val a = (px ushr 24) and 0xFF
            if (a < 40) {
                transparentCount++
            } else {
                val r = ((px ushr 16) and 0xFF) / 255f
                val g = ((px ushr 8) and 0xFF) / 255f
                val b = (px and 0xFF) / 255f
                val lum = 0.2126f * r + 0.7152f * g + 0.0722f * b
                lumSum += lum
                if (lum < 0.45f) darkOpaqueCount++
                if (lum > 0.55f) brightOpaqueCount++
                val mx = maxOf(r, g, b)
                val mn = minOf(r, g, b)
                chromaSum += mx - mn
                opaqueCount++
            }
            x += stepX
        }
        y += stepY
    }
    val totalSamples = transparentCount + opaqueCount
    if (opaqueCount == 0 || totalSamples == 0) return false
    val transparentRatio = transparentCount.toFloat() / totalSamples
    if (transparentRatio < 0.12f) return false
    val avgLum = lumSum / opaqueCount
    val avgChroma = chromaSum / opaqueCount
    // Only invert genuinely monochrome transparent icons with near-zero internal contrast.
    if (avgChroma > 0.14f) return false
    return if (isLightSurface) {
        val darkRatio = darkOpaqueCount.toFloat() / opaqueCount
        avgLum > 0.80f && darkRatio < 0.04f
    } else {
        val brightRatio = brightOpaqueCount.toFloat() / opaqueCount
        avgLum < 0.20f && brightRatio < 0.04f
    }
}

/**
 * Displays a real cached website favicon (RAM LRU → disk PNG → S2 network fallback) with a
 * refined monochrome initial monogram while loading, and automatic contrast inversion for
 * transparent monochrome logos (e.g., GitHub) in both light and dark themes.
 */
@Composable
fun SiteFavicon(
    domainOrUrl: String,
    fallbackLabel: String? = null,
    size: Dp = 20.dp,
    cornerRadius: Dp = 5.dp,
    modifier: Modifier = Modifier,
) {
    val tokens = Cohra.tokens
    val cleanHost = remember(domainOrUrl) { extractCleanHost(domainOrUrl) }
    var bitmap by remember(cleanHost) { mutableStateOf<Bitmap?>(FaviconCache.get(cleanHost)) }

    // Only observe global FaviconCache.version while this icon is unresolved — avoids O(N)
    // cascading recompositions across SpeedDial, TopTabBar, Bookmarks, and History.
    if (bitmap == null || bitmap?.isRecycled == true) {
        val cacheVersion by FaviconCache.version.collectAsStateWithLifecycle()
        LaunchedEffect(cleanHost, cacheVersion) {
            val cached = FaviconCache.get(cleanHost)
            if (cached != null) {
                bitmap = cached
            } else if (cleanHost.contains(".")) {
                val fetched = FaviconCache.fetchIfMissing(cleanHost)
                if (fetched != null) bitmap = fetched
            }
        }
    }

    val shape = remember(cornerRadius) { RoundedCornerShape(cornerRadius) }
    val bmp = bitmap
    if (bmp != null && !bmp.isRecycled) {
        val imageBitmap = remember(bmp) { bmp.asImageBitmap() }
        val colorFilter = remember(bmp, tokens.isLight) {
            if (shouldInvertForSurface(bmp, tokens.isLight)) InvertColorFilter else null
        }
        Image(
            bitmap = imageBitmap,
            contentDescription = null,
            contentScale = ContentScale.Crop,
            colorFilter = colorFilter,
            modifier = modifier
                .size(size)
                .clip(shape),
        )
    } else {
        val label = remember(fallbackLabel, cleanHost) {
            (fallbackLabel ?: cleanHost.firstOrNull()?.uppercase() ?: "·").take(1)
        }
        Box(
            modifier = modifier
                .size(size)
                .clip(shape)
                .background(tokens.pinTileFill),
            contentAlignment = Alignment.Center,
        ) {
            BasicText(
                text = label,
                style = CohraType.Caption.copy(
                    fontSize = (size.value * 0.52f).coerceIn(9f, 15f).sp,
                    fontWeight = FontWeight.SemiBold,
                    color = tokens.ink.copy(alpha = 0.78f),
                ),
            )
        }
    }
}
