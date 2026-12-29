package com.soodoh.browse.ui.components.soodoh

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.soodoh.browse.engine.AdBlockFilterList
import com.soodoh.browse.engine.AdBlockFilterManager
import com.soodoh.browse.ui.components.SoodohIcon
import com.soodoh.browse.ui.icons.PixelIcons
import com.soodoh.browse.ui.motion.SoodohMotion
import com.soodoh.browse.ui.theme.Soodoh
import com.soodoh.browse.ui.theme.SoodohMetrics
import com.soodoh.browse.ui.theme.SoodohType
import kotlinx.coroutines.delay

/**
 * Full-screen configurable Filter Lists & Rules screen powered by native `adblock-rust` engine.
 */
@Composable
fun FilterListsScreen(
    visible: Boolean,
    onDismiss: () -> Unit,
) {
    val colors = Soodoh.colors
    val lists by AdBlockFilterManager.lists.collectAsStateWithLifecycle()
    val status by AdBlockFilterManager.status.collectAsStateWithLifecycle()
    val cosmeticEnabled by AdBlockFilterManager.cosmeticEnabled.collectAsStateWithLifecycle()
    val blockedTotal by AdBlockFilterManager.blockedTotal.collectAsStateWithLifecycle()
    val savedCustomRules by AdBlockFilterManager.customRules.collectAsStateWithLifecycle()

    var customUrl by remember { mutableStateOf("") }
    var customTitle by remember { mutableStateOf("") }
    var urlError by remember { mutableStateOf<String?>(null) }
    var rulesDraft by remember(savedCustomRules) { mutableStateOf(savedCustomRules) }
    var rulesSaved by remember { mutableStateOf(false) }

    LaunchedEffect(rulesSaved) {
        if (rulesSaved) {
            delay(1400L)
            rulesSaved = false
        }
    }

    val builtInLists = remember(lists) { lists.filter { it.isBuiltIn } }
    val customLists = remember(lists) { lists.filterNot { it.isBuiltIn } }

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
                .imePadding()
                .testTag("filter_lists_screen"),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Sticky top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .padding(horizontal = 16.dp, vertical = 12.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                TactileIconButton(
                    icon = PixelIcons.ArrowLeft,
                    contentDescription = "Back",
                    variant = TactileButtonVariant.Soft,
                    onClick = onDismiss,
                    iconSize = 15.dp,
                    visualSize = 34.dp,
                )
                Column(modifier = Modifier.weight(1f)) {
                    BasicText(
                        text = "Filter lists",
                        style = SoodohType.Heading.copy(color = colors.textDefault),
                    )
                }
                TactileLabelButton(
                    label = if (status.isUpdating) "Updating…" else "Update",
                    leadingIcon = PixelIcons.Reload,
                    variant = TactileButtonVariant.Soft,
                    size = TactileButtonSize.Compact,
                    enabled = !status.isUpdating && status.nativeLoaded,
                    onClick = { AdBlockFilterManager.refreshLists(forceDownload = true) },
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
                    .padding(horizontal = 16.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                // ENGINE STATUS CARD
                val cardShape = remember { RoundedCornerShape(14.dp) }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .background(colors.bgCard)
                        .border(SoodohMetrics.HairlineThin, colors.borderDefault, cardShape)
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        Box(
                            modifier = Modifier
                                .size(32.dp)
                                .clip(RoundedCornerShape(8.dp))
                                .background(colors.bgInputSoft)
                                .border(SoodohMetrics.HairlineThin, colors.borderDefault, RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            SoodohIcon(
                                imageVector = PixelIcons.Shield,
                                contentDescription = null,
                                tint = if (status.nativeLoaded) colors.brand500 else colors.textMuted,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            BasicText(
                                text = "adblock-rust ${status.engineVersion}",
                                style = SoodohType.Body.copy(
                                    color = colors.textDefault,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                            )
                            BasicText(
                                text = status.statusText,
                                style = SoodohType.Caption.copy(color = colors.textMuted),
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }

                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        ShieldMetricPill(
                            label = "Blocked",
                            value = formatCount(blockedTotal),
                            modifier = Modifier.weight(1f),
                        )
                        ShieldMetricPill(
                            label = "Rules",
                            value = formatCount(status.totalRules.toLong()),
                            modifier = Modifier.weight(1f),
                        )
                        ShieldMetricPill(
                            label = "Cache",
                            value = formatBytes(status.compiledSizeBytes),
                            modifier = Modifier.weight(1f),
                        )
                    }
                }

                // COSMETIC FILTERING
                FilterSection("Element hiding") {
                    FilterCard {
                        FilterToggleRow(
                            title = "Cosmetic filtering",
                            subtitle = "Hide ad slots, banners & placeholders via CSS",
                            checked = cosmeticEnabled,
                            onToggle = { AdBlockFilterManager.setCosmeticFilteringEnabled(!cosmeticEnabled) },
                        )
                    }
                }

                // BUILT-IN LISTS
                FilterSection("Built-in lists") {
                    FilterCard {
                        builtInLists.forEachIndexed { idx, list ->
                            if (idx > 0) FilterDivider()
                            FilterListRow(
                                list = list,
                                onToggle = { AdBlockFilterManager.toggleList(list.id) },
                                onDelete = null,
                            )
                        }
                    }
                }

                // CUSTOM LISTS
                FilterSection("Custom lists") {
                    FilterCard {
                        if (customLists.isNotEmpty()) {
                            customLists.forEachIndexed { idx, list ->
                                if (idx > 0) FilterDivider()
                                FilterListRow(
                                    list = list,
                                    onToggle = { AdBlockFilterManager.toggleList(list.id) },
                                    onDelete = { AdBlockFilterManager.removeCustomList(list.id) },
                                )
                            }
                            FilterDivider()
                        }

                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            BasicText(
                                text = "Add filter list URL (ABP / uBlock format)",
                                style = SoodohType.Caption.copy(
                                    color = colors.textMuted,
                                    fontWeight = FontWeight.Medium,
                                ),
                            )
                            SoodohInputField(
                                value = customTitle,
                                placeholder = "Name (optional)",
                                onValueChange = { customTitle = it },
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                SoodohInputField(
                                    value = customUrl,
                                    placeholder = "https://example.com/list.txt",
                                    onValueChange = {
                                        customUrl = it
                                        urlError = null
                                    },
                                    modifier = Modifier.weight(1f),
                                )
                                TactileLabelButton(
                                    label = "Add",
                                    leadingIcon = PixelIcons.Plus,
                                    variant = TactileButtonVariant.Primary,
                                    size = TactileButtonSize.Compact,
                                    onClick = {
                                        if (AdBlockFilterManager.addCustomList(customTitle, customUrl)) {
                                            customTitle = ""
                                            customUrl = ""
                                            urlError = null
                                        } else {
                                            urlError = "Enter a valid unique http(s) list URL"
                                        }
                                    },
                                )
                            }
                            if (urlError != null) {
                                BasicText(
                                    text = urlError.orEmpty(),
                                    style = SoodohType.Caption.copy(color = colors.danger),
                                )
                            }
                        }
                    }
                }

                // CUSTOM USER RULES
                FilterSection("Custom user rules") {
                    FilterCard {
                        Column(
                            modifier = Modifier.padding(14.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            BasicText(
                                text = "One ABP rule per line (e.g., ||ads.example.com^, example.com##.banner, @@||trusted.com^)",
                                style = SoodohType.Caption.copy(color = colors.textMuted),
                            )
                            val editorShape = remember { RoundedCornerShape(10.dp) }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 96.dp)
                                    .clip(editorShape)
                                    .background(colors.bgInputSoft)
                                    .border(SoodohMetrics.HairlineThin, colors.borderDefault, editorShape)
                                    .padding(10.dp),
                            ) {
                                if (rulesDraft.isEmpty()) {
                                    BasicText(
                                        text = "||tracker.example.com^\nexample.com##.promo-bar",
                                        style = SoodohType.Caption.copy(
                                            color = colors.textMuted.copy(alpha = 0.65f),
                                            lineHeight = 18.sp,
                                        ),
                                    )
                                }
                                BasicTextField(
                                    value = rulesDraft,
                                    onValueChange = { rulesDraft = it },
                                    textStyle = SoodohType.Caption.copy(
                                        color = colors.textDefault,
                                        lineHeight = 18.sp,
                                    ),
                                    cursorBrush = SolidColor(colors.textDefault),
                                    modifier = Modifier
                                        .fillMaxWidth()
                                        .heightIn(min = 76.dp),
                                )
                            }
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.End,
                            ) {
                                TactileLabelButton(
                                    label = if (rulesSaved) "Saved" else "Save rules",
                                    leadingIcon = if (rulesSaved) PixelIcons.Check else null,
                                    variant = TactileButtonVariant.Primary,
                                    size = TactileButtonSize.Compact,
                                    onClick = {
                                        AdBlockFilterManager.setCustomRules(rulesDraft)
                                        rulesSaved = true
                                    },
                                )
                            }
                        }
                    }
                }

                Spacer(Modifier.height(14.dp))
            }
        }
    }
}

@Composable
private fun ShieldMetricPill(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
) {
    val colors = Soodoh.colors
    val shape = remember { RoundedCornerShape(10.dp) }
    Column(
        modifier = modifier
            .clip(shape)
            .background(colors.bgInputSoft)
            .border(SoodohMetrics.HairlineThin, colors.borderDefault, shape)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        BasicText(
            text = label,
            style = SoodohType.Caption.copy(color = colors.textMuted),
            maxLines = 1,
        )
        BasicText(
            text = value,
            style = SoodohType.Tabular.copy(
                color = colors.textDefault,
                fontSize = 13.sp,
                fontWeight = FontWeight.SemiBold,
            ),
            maxLines = 1,
        )
    }
}

@Composable
private fun FilterSection(label: String, content: @Composable () -> Unit) {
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
private fun FilterCard(content: @Composable () -> Unit) {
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
private fun FilterDivider() {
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
private fun FilterListRow(
    list: AdBlockFilterList,
    onToggle: () -> Unit,
    onDelete: (() -> Unit)?,
) {
    val meta = buildString {
        if (list.ruleCount > 0) append("${formatCount(list.ruleCount.toLong())} rules")
        if (list.lastUpdatedMs > 0L) {
            if (isNotEmpty()) append(" · ")
            append(relativeAge(list.lastUpdatedMs))
        }
        if (isEmpty()) append(list.description)
    }
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(modifier = Modifier.weight(1f)) {
            FilterToggleRow(
                title = list.title,
                subtitle = meta,
                checked = list.enabled,
                onToggle = onToggle,
            )
        }
        if (onDelete != null) {
            Box(
                modifier = Modifier
                    .padding(end = 10.dp)
                    .size(32.dp)
                    .clip(RoundedCornerShape(8.dp))
                    .clickable(onClick = onDelete),
                contentAlignment = Alignment.Center,
            ) {
                SoodohIcon(
                    imageVector = PixelIcons.Trash,
                    contentDescription = "Remove list",
                    tint = Soodoh.colors.textMuted,
                    modifier = Modifier.size(14.dp),
                )
            }
        }
    }
}

@Composable
private fun FilterToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onToggle: () -> Unit,
) {
    val colors = Soodoh.colors
    val haptics = LocalHapticFeedback.current
    val travelPx = with(LocalDensity.current) { 16.dp.toPx() }
    val progressState = animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = SoodohMotion.snappySpring(),
        label = "filter_switch",
    )
    val trackColor by animateColorAsState(
        targetValue = if (checked) colors.switchOn else colors.basicGrayAlpha8,
        animationSpec = SoodohMotion.snappySpring(),
        label = "filter_switch_bg",
    )
    val thumbColor = if (checked) colors.textInverted else colors.onBrand

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clickable(
                role = Role.Switch,
                onClick = {
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    onToggle()
                },
            )
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = title,
                style = SoodohType.Body.copy(
                    color = colors.textDefault,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                text = subtitle,
                style = SoodohType.Caption.copy(color = colors.textMuted),
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
        }
        Box(
            modifier = Modifier
                .width(40.dp)
                .height(24.dp)
                .clip(CircleShape)
                .background(trackColor)
                .padding(3.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            Box(
                modifier = Modifier
                    .size(18.dp)
                    .graphicsLayer { translationX = travelPx * progressState.value }
                    .shadow(1.5.dp, CircleShape)
                    .clip(CircleShape)
                    .background(thumbColor),
            )
        }
    }
}

private fun formatCount(count: Long): String = when {
    count >= 1_000_000L -> "${count / 1_000_000L}.${(count % 1_000_000L) / 100_000L}M"
    count >= 1_000L -> "${count / 1_000L}k"
    else -> count.toString()
}

private fun formatBytes(bytes: Int): String = when {
    bytes <= 0 -> "-"
    bytes >= 1024 * 1024 -> "${bytes / (1024 * 1024)}.${((bytes % (1024 * 1024)) * 10) / (1024 * 1024)} MB"
    bytes >= 1024 -> "${bytes / 1024} KB"
    else -> "$bytes B"
}

private fun relativeAge(timestampMs: Long): String {
    val diffSec = ((System.currentTimeMillis() - timestampMs) / 1000L).coerceAtLeast(0L)
    return when {
        diffSec < 60L -> "just now"
        diffSec < 3600L -> "${diffSec / 60L}m ago"
        diffSec < 86400L -> "${diffSec / 3600L}h ago"
        else -> "${diffSec / 86400L}d ago"
    }
}
