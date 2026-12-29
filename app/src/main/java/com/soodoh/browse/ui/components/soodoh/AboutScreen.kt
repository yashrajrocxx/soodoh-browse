package com.soodoh.browse.ui.components.soodoh

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soodoh.browse.BuildConfig
import com.soodoh.browse.engine.AdBlockFilterManager
import com.soodoh.browse.engine.SoodohEngine
import com.soodoh.browse.ui.motion.SoodohMotion
import com.soodoh.browse.ui.theme.Soodoh
import com.soodoh.browse.ui.theme.SoodohMetrics
import com.soodoh.browse.ui.theme.SoodohType

/**
 * Full-screen About page displaying soodoh-browse version, rendering engine,
 * content-blocking engine, and live runtime diagnostics.
 */
@Composable
fun AboutScreen(
    visible: Boolean,
    onDismiss: () -> Unit,
) {
    val colors = Soodoh.colors
    val shieldStatus by AdBlockFilterManager.status.collectAsStateWithLifecycle()
    val blockedTotal by AdBlockFilterManager.blockedTotal.collectAsStateWithLifecycle()
    val diag = remember(visible) { SoodohEngine.diagnostics() }

    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(tween(170, easing = SoodohMotion.SheetEasing)) +
            slideInHorizontally(SoodohMotion.smoothSpring()) { it / 8 },
        exit = fadeOut(tween(130, easing = SoodohMotion.SheetEasing)) +
            slideOutHorizontally(SoodohMotion.sheetEase(160)) { it / 8 },
        modifier = Modifier.fillMaxSize(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .background(colors.bgSubtle)
                .statusBarsPadding()
                .navigationBarsPadding()
                .testTag("about_screen"),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TactileIconButton(
                    icon = com.soodoh.browse.ui.icons.PixelIcons.ArrowLeft,
                    contentDescription = "Back",
                    variant = TactileButtonVariant.Soft,
                    onClick = onDismiss,
                    iconSize = 15.dp,
                    visualSize = 34.dp,
                )
                BasicText(
                    text = "About",
                    style = SoodohType.Heading.copy(color = colors.textDefault),
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(SoodohMetrics.HairlineThin)
                    .background(colors.borderDefault),
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 16.dp, vertical = 22.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                // Identity header card
                val cardShape = remember { RoundedCornerShape(14.dp) }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .background(colors.bgCard)
                        .border(SoodohMetrics.HairlineThin, colors.borderDefault, cardShape)
                        .padding(horizontal = 16.dp, vertical = 22.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    SoodohLogo(markSize = 44.dp, showWordmark = false)
                    BasicText(
                        text = "soodoh-browse",
                        style = SoodohType.Heading.copy(
                            color = colors.textDefault,
                            fontSize = 20.sp,
                            fontWeight = FontWeight.SemiBold,
                            letterSpacing = (-0.4).sp,
                        ),
                    )
                    val pillShape = remember { RoundedCornerShape(999.dp) }
                    Box(
                        modifier = Modifier
                            .clip(pillShape)
                            .background(colors.bgInputSoft)
                            .border(SoodohMetrics.HairlineThin, colors.borderDefault, pillShape)
                            .padding(horizontal = 10.dp, vertical = 4.dp),
                    ) {
                        BasicText(
                            text = "v${BuildConfig.VERSION_NAME}",
                            style = SoodohType.Tabular.copy(
                                color = colors.textSubtle,
                                fontSize = 11.5.sp,
                                fontWeight = FontWeight.Medium,
                            ),
                        )
                    }
                    BasicText(
                        text = "Fast, minimal browser built on Cefrium and Jetpack Compose.",
                        style = SoodohType.Caption.copy(color = colors.textMuted),
                    )
                }

                AboutSection("Engine") {
                    AboutCard {
                        AboutInfoRow("Browser", "soodoh-browse")
                        AboutDivider()
                        AboutInfoRow("Version", "v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})")
                        AboutDivider()
                        AboutInfoRow("Engine", "Chromium ${diag.chromiumVersion}")
                        AboutDivider()
                        AboutInfoRow("Runtime layer", "Cefrium ${diag.cefriumVersion}")
                        AboutDivider()
                        AboutInfoRow("Architecture", "arm64-v8a")
                    }
                }

                AboutSection("Shields") {
                    AboutCard {
                        AboutInfoRow("Content blocker", "adblock-rust ${shieldStatus.engineVersion}")
                        AboutDivider()
                        AboutInfoRow("Compiled rules", formatAboutCount(shieldStatus.totalRules.toLong()))
                        AboutDivider()
                        AboutInfoRow("Total blocked", formatAboutCount(blockedTotal))
                        AboutDivider()
                        AboutInfoRow("Filter cache", formatAboutBytes(shieldStatus.compiledSizeBytes))
                    }
                }

                AboutSection("Runtime") {
                    AboutCard {
                        AboutInfoRow("Engine status", if (diag.isInitialized) "Active" else "Standby")
                        AboutDivider()
                        AboutInfoRow("Live browsers", "${diag.liveBrowsers}")
                        AboutDivider()
                        AboutInfoRow("Active renderers", "${diag.activeRenderers}")
                        AboutDivider()
                        AboutInfoRow("Render frames", "${diag.totalRenderFrames}")
                        AboutDivider()
                        AboutInfoRow("Accept-Language", SoodohEngine.activeAcceptLanguages)
                        AboutDivider()
                        AboutInfoRow("Cache cap", "${SoodohEngine.config.diskCacheSizeBytes / (1024 * 1024)} MB / ${SoodohEngine.config.mediaCacheSizeBytes / (1024 * 1024)} MB")
                        AboutDivider()
                        val asyncDns = diag.prefStatus["async_dns.enabled"]
                        val preloadPref = diag.prefStatus["net.network_prediction_options"]
                        val sbPref = diag.prefStatus["safebrowsing.enabled"]
                        val swPref = diag.prefStatus["worker.service_worker_auto_preload_enabled"]
                        AboutInfoRow(
                            "Async DNS pref",
                            prefStatusLabel(asyncDns),
                        )
                        AboutDivider()
                        AboutInfoRow(
                            "Preload pref",
                            prefStatusLabel(preloadPref),
                        )
                        AboutDivider()
                        AboutInfoRow(
                            "SW preload pref",
                            prefStatusLabel(swPref),
                        )
                        AboutDivider()
                        AboutInfoRow(
                            "Safe Browsing pref",
                            prefStatusLabel(sbPref),
                        )
                        AboutDivider()
                        AboutInfoRow("Internal server", "soodoh://info")
                    }
                }

                Spacer(Modifier.height(12.dp))
            }
        }
    }
}

@Composable
private fun AboutSection(label: String, content: @Composable () -> Unit) {
    val colors = Soodoh.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BasicText(
            text = label,
            style = SoodohType.Label.copy(
                color = colors.textSubtle,
                fontWeight = FontWeight.SemiBold,
            ),
            modifier = Modifier.padding(horizontal = 4.dp),
        )
        content()
    }
}

@Composable
private fun AboutCard(content: @Composable () -> Unit) {
    val colors = Soodoh.colors
    val shape = remember { RoundedCornerShape(14.dp) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.bgCard)
            .border(SoodohMetrics.HairlineThin, colors.borderDefault, shape),
    ) {
        content()
    }
}

@Composable
private fun AboutDivider() {
    val colors = Soodoh.colors
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .height(SoodohMetrics.HairlineThin)
            .background(colors.borderDefault),
    )
}

@Composable
private fun AboutInfoRow(label: String, value: String) {
    val colors = Soodoh.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        BasicText(
            text = label,
            style = SoodohType.Body.copy(
                color = colors.textDefault,
                fontWeight = FontWeight.Medium,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.size(12.dp))
        BasicText(
            text = value,
            style = SoodohType.Tabular.copy(
                color = colors.textMuted,
                fontSize = 12.5.sp,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

private fun formatAboutCount(count: Long): String = when {
    count >= 1_000_000L -> "${count / 1_000_000L}.${(count % 1_000_000L) / 100_000L}M"
    count >= 1_000L -> "${count / 1_000L}k"
    else -> count.toString()
}

private fun formatAboutBytes(bytes: Int): String = when {
    bytes <= 0 -> "-"
    bytes >= 1024 * 1024 -> "${bytes / (1024 * 1024)}.${((bytes % (1024 * 1024)) * 10) / (1024 * 1024)} MB"
    bytes >= 1024 -> "${bytes / 1024} KB"
    else -> "$bytes B"
}

private fun prefStatusLabel(supported: Boolean?): String = when (supported) {
    true -> "Accepted"
    false -> "Ignored by runtime"
    null -> "Pending init"
}
