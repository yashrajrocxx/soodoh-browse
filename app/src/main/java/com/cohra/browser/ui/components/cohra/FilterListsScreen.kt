package com.cohra.browser.ui.components.cohra

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import com.cohra.browser.engine.AdBlockFilterList
import com.cohra.browser.engine.AdBlockFilterManager
import com.cohra.browser.ui.components.CohraIcon
import com.cohra.browser.ui.icons.PixelIcons
import com.cohra.browser.ui.motion.CohraMotion
import com.cohra.browser.ui.theme.Cohra
import com.cohra.browser.ui.theme.CohraMetrics
import com.cohra.browser.ui.theme.CohraType
import kotlinx.coroutines.delay

/**
 * Full-screen configurable Filter Lists & Rules screen powered by native `adblock-rust` engine.
 */
@Composable
fun FilterListsScreen(
    visible: Boolean,
    onDismiss: () -> Unit,
) {
    val colors = Cohra.colors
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

    CohraBottomSheet(
        visible = visible,
        onDismiss = onDismiss,
        modifier = Modifier.imePadding(),
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .fillMaxHeight(0.90f)
                .testTag("filter_lists_screen"),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            // Sticky top bar aligned identically to Settings sub-pages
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
                    icon = PixelIcons.ArrowLeft,
                    contentDescription = "Back",
                    variant = TactileButtonVariant.Soft,
                    onClick = onDismiss,
                    iconSize = 15.dp,
                    visualSize = 34.dp,
                )
                BasicText(
                    text = "Filter lists",
                    style = CohraType.Heading.copy(color = colors.textDefault),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f),
                )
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
                    .height(CohraMetrics.HairlineThin)
                    .background(colors.borderDefault),
            )

            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .widthIn(max = 640.dp)
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 4.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(20.dp),
            ) {
                // ENGINE STATUS CARD
                val cardShape = remember { RoundedCornerShape(14.dp) }
                Column(
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(cardShape)
                        .background(colors.bgCard)
                        .border(CohraMetrics.HairlineThin, colors.borderDefault, cardShape)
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
                                .border(CohraMetrics.HairlineThin, colors.borderDefault, RoundedCornerShape(8.dp)),
                            contentAlignment = Alignment.Center,
                        ) {
                            CohraIcon(
                                imageVector = PixelIcons.Shield,
                                contentDescription = null,
                                tint = if (status.nativeLoaded) colors.brand500 else colors.textMuted,
                                modifier = Modifier.size(16.dp),
                            )
                        }
                        Column(modifier = Modifier.weight(1f)) {
                            BasicText(
                                text = "adblock-rust ${status.engineVersion}",
                                style = CohraType.Body.copy(
                                    color = colors.textDefault,
                                    fontWeight = FontWeight.SemiBold,
                                ),
                            )
                            BasicText(
                                text = status.statusText,
                                style = CohraType.Caption.copy(color = colors.textMuted),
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
                                style = CohraType.Caption.copy(
                                    color = colors.textMuted,
                                    fontWeight = FontWeight.Medium,
                                ),
                            )
                            CohraInputField(
                                value = customTitle,
                                placeholder = "Name (optional)",
                                onValueChange = { customTitle = it },
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                CohraInputField(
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
                                    style = CohraType.Caption.copy(color = colors.danger),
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
                                style = CohraType.Caption.copy(color = colors.textMuted),
                            )
                            val editorShape = remember { RoundedCornerShape(10.dp) }
                            Box(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .heightIn(min = 96.dp)
                                    .clip(editorShape)
                                    .background(colors.bgInputSoft)
                                    .border(CohraMetrics.HairlineThin, colors.borderDefault, editorShape)
                                    .padding(10.dp),
                            ) {
                                if (rulesDraft.isEmpty()) {
                                    BasicText(
                                        text = "||tracker.example.com^\nexample.com##.promo-bar",
                                        style = CohraType.Caption.copy(
                                            color = colors.textMuted.copy(alpha = 0.65f),
                                            lineHeight = 18.sp,
                                        ),
                                    )
                                }
                                BasicTextField(
                                    value = rulesDraft,
                                    onValueChange = { rulesDraft = it },
                                    textStyle = CohraType.Caption.copy(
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
    val colors = Cohra.colors
    val shape = remember { RoundedCornerShape(10.dp) }
    Column(
        modifier = modifier
            .clip(shape)
            .background(colors.bgInputSoft)
            .border(CohraMetrics.HairlineThin, colors.borderDefault, shape)
            .padding(horizontal = 10.dp, vertical = 8.dp),
        verticalArrangement = Arrangement.spacedBy(2.dp),
    ) {
        BasicText(
            text = label,
            style = CohraType.Caption.copy(color = colors.textMuted),
            maxLines = 1,
        )
        BasicText(
            text = value,
            style = CohraType.Tabular.copy(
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
private fun FilterCard(content: @Composable () -> Unit) {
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
private fun FilterDivider() {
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
                CohraIcon(
                    imageVector = PixelIcons.Trash,
                    contentDescription = "Remove list",
                    tint = Cohra.colors.textMuted,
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
    val colors = Cohra.colors
    val haptics = LocalHapticFeedback.current
    val travelPx = with(LocalDensity.current) { 16.dp.toPx() }
    val progressState = animateFloatAsState(
        targetValue = if (checked) 1f else 0f,
        animationSpec = CohraMotion.snappySpring(),
        label = "filter_switch",
    )
    val trackColor by animateColorAsState(
        targetValue = if (checked) colors.switchOn else colors.basicGrayAlpha8,
        animationSpec = CohraMotion.snappySpring(),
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
                style = CohraType.Body.copy(
                    color = colors.textDefault,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            BasicText(
                text = subtitle,
                style = CohraType.Caption.copy(color = colors.textMuted),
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
