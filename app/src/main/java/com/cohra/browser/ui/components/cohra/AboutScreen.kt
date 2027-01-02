package com.cohra.browser.ui.components.cohra

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cohra.browser.BuildConfig
import com.cohra.browser.R
import com.cohra.browser.engine.AdBlockFilterManager
import com.cohra.browser.engine.PrefApplyState
import com.cohra.browser.engine.CohraEngine
import com.cohra.browser.ui.theme.Cohra
import com.cohra.browser.ui.theme.CohraMetrics
import com.cohra.browser.ui.theme.CohraType

/**
 * Full-screen About page displaying cohra version, rendering engine,
 * content-blocking engine, and live runtime diagnostics.
 */
@Composable
fun AboutScreen(
    visible: Boolean,
    onDismiss: () -> Unit,
) {
    val colors = Cohra.colors
    val context = LocalContext.current
    val shieldStatus by AdBlockFilterManager.status.collectAsStateWithLifecycle()
    val blockedTotal by AdBlockFilterManager.blockedTotal.collectAsStateWithLifecycle()
    val prefStates by CohraEngine.prefStates.collectAsStateWithLifecycle()
    val diag = remember(visible) { CohraEngine.diagnostics() }
    var activeLicenseAsset by remember(visible) { mutableStateOf<Pair<String, String>?>(null) }

    val aboutScrollState = rememberScrollState()

    BackHandler(enabled = visible && activeLicenseAsset != null) {
        activeLicenseAsset = null
    }

    CohraBottomSheet(
        visible = visible,
        onDismiss = onDismiss,
        handleBack = activeLicenseAsset == null,
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.90f)
                .testTag("about_screen"),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .height(44.dp)
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TactileIconButton(
                    icon = com.cohra.browser.ui.icons.PixelIcons.ArrowLeft,
                    contentDescription = if (activeLicenseAsset != null) "Back to About" else "Back",
                    variant = TactileButtonVariant.Soft,
                    onClick = {
                        if (activeLicenseAsset != null) {
                            activeLicenseAsset = null
                        } else {
                            onDismiss()
                        }
                    },
                    iconSize = 15.dp,
                    visualSize = 34.dp,
                )
                BasicText(
                    text = activeLicenseAsset?.first ?: "About",
                    style = CohraType.Heading.copy(color = colors.textDefault),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                )
            }

            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(CohraMetrics.HairlineThin)
                    .background(colors.borderDefault),
            )

            AnimatedContent(
                targetState = activeLicenseAsset,
                transitionSpec = {
                    fadeIn(com.cohra.browser.ui.motion.MotionTokens.fadeInSpec(120)) togetherWith
                        fadeOut(com.cohra.browser.ui.motion.MotionTokens.fadeOutSpec(100))
                },
                modifier = Modifier.weight(1f),
                label = "about_license_nav",
            ) { openedLicense ->
                if (openedLicense != null) {
                    val licenseText = remember(openedLicense.second) {
                        runCatching {
                            context.assets.open("licenses/${openedLicense.second}")
                                .bufferedReader()
                                .use { it.readText() }
                        }.getOrElse { "License text unavailable." }
                    }
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 640.dp)
                            .verticalScroll(rememberScrollState())
                            .padding(horizontal = 6.dp, vertical = 14.dp),
                    ) {
                        BasicText(
                            text = licenseText,
                            style = CohraType.Caption.copy(
                                color = colors.textDefault,
                                fontFamily = FontFamily.Monospace,
                                fontSize = 11.5.sp,
                                lineHeight = 16.5.sp,
                            ),
                        )
                        Spacer(Modifier.height(20.dp))
                    }
                } else {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .widthIn(max = 640.dp)
                            .verticalScroll(aboutScrollState)
                            .padding(horizontal = 4.dp, vertical = 14.dp),
                        verticalArrangement = Arrangement.spacedBy(20.dp),
                    ) {
                // Open identity hero (no card container or duplicate version badge)
                val isDark = colors.isDark
                val logoGradient = remember(isDark) {
                    if (isDark) {
                        Brush.verticalGradient(
                            colors = listOf(Color(0xFFFEFEFE), Color(0xFF949494)),
                        )
                    } else {
                        Brush.verticalGradient(
                            colors = listOf(Color(0xFF161615), Color(0xFF5A5A57)),
                        )
                    }
                }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 12.dp, bottom = 6.dp, start = 16.dp, end = 16.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Image(
                        painter = painterResource(id = R.drawable.cohra_full_logo),
                        contentDescription = "Cohra",
                        contentScale = ContentScale.Fit,
                        modifier = Modifier
                            .width(196.dp)
                            .height(51.dp)
                            .graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen)
                            .drawWithContent {
                                drawContent()
                                drawRect(
                                    brush = logoGradient,
                                    blendMode = BlendMode.SrcIn,
                                )
                            },
                    )
                    BasicText(
                        text = "Fast, minimal browser built on Cefrium and Jetpack Compose.",
                        style = CohraType.Caption.copy(
                            color = colors.textMuted,
                            textAlign = TextAlign.Center,
                        ),
                    )
                }

                AboutSection("Engine") {
                    AboutCard {
                        AboutInfoRow("Browser", "Cohra")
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
                        AboutInfoRow("Accept-Language", CohraEngine.activeAcceptLanguages)
                        AboutDivider()
                        AboutInfoRow("Cache cap", "${CohraEngine.config.diskCacheSizeBytes / (1024 * 1024)} MB")
                        AboutDivider()
                        val asyncDns = prefStates["async_dns.enabled"]
                        val preloadPref = prefStates["net.network_prediction_options"]
                        val sbPref = prefStates["safebrowsing.enabled"]
                        val swPref = prefStates["worker.service_worker_auto_preload_enabled"]
                        AboutInfoRow(
                            "Async DNS pref",
                            prefStateLabel(asyncDns),
                        )
                        AboutDivider()
                        AboutInfoRow(
                            "Preload pref",
                            prefStateLabel(preloadPref),
                        )
                        AboutDivider()
                        AboutInfoRow(
                            "SW preload pref",
                            prefStateLabel(swPref),
                        )
                        AboutDivider()
                        AboutInfoRow(
                            "Safe Browsing pref",
                            prefStateLabel(sbPref),
                        )
                        AboutDivider()
                        AboutInfoRow("Internal server", "cohra://info")
                    }
                }

                AboutSection("Open source licenses") {
                    AboutCard {
                        AboutActionRow(
                            label = "Cefrium & Chromium Notice",
                            value = "LGPL-3.0 / BSD",
                            onClick = { activeLicenseAsset = "Cefrium & Chromium Notice" to "CEFRIUM_NOTICE.txt" },
                        )
                        AboutDivider()
                        AboutActionRow(
                            label = "GNU LGPL v3.0",
                            value = "View",
                            onClick = { activeLicenseAsset = "GNU LGPL v3.0" to "LGPL-3.0.txt" },
                        )
                        AboutDivider()
                        AboutActionRow(
                            label = "GNU GPL v3.0",
                            value = "View",
                            onClick = { activeLicenseAsset = "GNU GPL v3.0" to "GPL-3.0.txt" },
                        )
                    }
                }

                Spacer(Modifier.height(12.dp))
                    }
                }
            }
        }
    }
}

@Composable
private fun AboutSection(label: String, content: @Composable () -> Unit) {
    val colors = Cohra.colors
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        BasicText(
            text = label,
            style = CohraType.Label.copy(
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
    val colors = Cohra.colors
    val shape = remember { RoundedCornerShape(14.dp) }
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(shape)
            .background(colors.bgCard)
            .border(CohraMetrics.HairlineThin, colors.borderDefault, shape),
    ) {
        content()
    }
}

@Composable
private fun AboutDivider() {
    val colors = Cohra.colors
    Box(
        Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp)
            .height(CohraMetrics.HairlineThin)
            .background(colors.borderDefault),
    )
}

@Composable
private fun AboutInfoRow(label: String, value: String) {
    val colors = Cohra.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        BasicText(
            text = label,
            style = CohraType.Body.copy(
                color = colors.textDefault,
                fontWeight = FontWeight.Medium,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.size(12.dp))
        BasicText(
            text = value,
            style = CohraType.Tabular.copy(
                color = colors.textMuted,
                fontSize = 12.5.sp,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
private fun AboutActionRow(label: String, value: String, onClick: () -> Unit) {
    val colors = Cohra.colors
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        BasicText(
            text = label,
            style = CohraType.Body.copy(
                color = colors.textDefault,
                fontWeight = FontWeight.Medium,
            ),
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
        )
        Spacer(Modifier.size(12.dp))
        BasicText(
            text = value,
            style = CohraType.Tabular.copy(
                color = colors.brand500,
                fontSize = 12.5.sp,
                fontWeight = FontWeight.Medium,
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

private fun prefStateLabel(state: PrefApplyState?): String = when (state) {
    PrefApplyState.Applied -> "Applied"
    PrefApplyState.AppliesOnFirstTab -> "Applies on first tab"
    PrefApplyState.WaitingForProfile, null -> "Waiting for engine"
    is PrefApplyState.Failed -> "Ignored by runtime"
}
