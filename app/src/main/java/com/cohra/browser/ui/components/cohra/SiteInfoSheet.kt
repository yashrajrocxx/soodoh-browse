package com.cohra.browser.ui.components.cohra

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.cohra.browser.engine.CohraSitePermissions
import com.cohra.browser.engine.PermissionDecision
import com.cohra.browser.engine.SitePermissionType
import com.cohra.browser.engine.extractCleanHost
import com.cohra.browser.ui.components.CohraIcon
import com.cohra.browser.ui.components.SiteFavicon
import com.cohra.browser.ui.icons.PixelIcons
import com.cohra.browser.ui.motion.CohraMotion
import com.cohra.browser.ui.motion.cohraPress
import com.cohra.browser.ui.theme.Cohra
import com.cohra.browser.ui.theme.CohraMetrics
import com.cohra.browser.ui.theme.CohraRadii
import com.cohra.browser.ui.theme.CohraType
import kotlinx.coroutines.delay

/**
 * Lock-icon Per-Site Info & Permissions sheet built on the unified [GestureBottomSheet].
 *
 * - Zero `X` close buttons (dismiss via 36.dp × 4.dp drag handle, scrim tap, or back).
 * - Shows connection security status, live per-origin permissions (Camera, Microphone,
 *   Location, Notifications), Reset permissions, inline Reload-to-apply pill, and 1-tap
 *   Clear site data.
 */
@Composable
fun SiteInfoSheet(
    visible: Boolean,
    url: String,
    isSecure: Boolean,
    isPrivate: Boolean,
    onPermissionChange: (SitePermissionType, PermissionDecision) -> Unit,
    onResetPermissions: () -> Unit,
    onClearSiteData: () -> Unit,
    onReloadPage: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Cohra.colors
    val context = LocalContext.current
    val haptics = LocalHapticFeedback.current
    val permRevision by CohraSitePermissions.revision.collectAsStateWithLifecycle()

    val origin = remember(url) { CohraSitePermissions.normalizeOrigin(url) }
    val host = remember(url, origin) {
        extractCleanHost(url).ifBlank { origin.removePrefix("https://").removePrefix("http://") }
    }
    val isHttpsScheme = remember(url) { url.trim().startsWith("https://", ignoreCase = true) }

    val permissionsMap = remember(origin, isPrivate, permRevision) {
        CohraSitePermissions.getOriginPermissions(origin, isPrivate)
    }
    val hasAnyOverride = remember(origin, isPrivate, permRevision) {
        CohraSitePermissions.hasAnyOverride(origin, isPrivate)
    }

    var dirtyForReload by remember(visible, origin) { mutableStateOf(false) }
    var clearedFeedback by remember(visible, origin) { mutableStateOf(false) }

    LaunchedEffect(clearedFeedback) {
        if (clearedFeedback) {
            delay(1400L)
            clearedFeedback = false
        }
    }

    GestureBottomSheet(
        visible = visible,
        onDismiss = onDismiss,
        scrollable = true,
        contentPaddingHorizontal = 14.dp,
        contentPaddingBottom = 16.dp,
        modifier = modifier.testTag("site_info_sheet"),
    ) {
        // Header: favicon + host/origin + connection security badge
        val cardShape = remember { RoundedCornerShape(CohraRadii.Card) }
        val secureTint = if (colors.isDark) Color(0xFF56C271) else Color(0xFF1F7A3E)
        val secureBg = secureTint.copy(alpha = if (colors.isDark) 0.14f else 0.10f)
        val insecureTint = colors.brand500
        val insecureBg = insecureTint.copy(alpha = if (colors.isDark) 0.16f else 0.11f)

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(colors.bgCard)
                .border(CohraMetrics.Hairline, colors.borderDefault, cardShape)
                .padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                Box(
                    modifier = Modifier
                        .size(34.dp)
                        .clip(RoundedCornerShape(9.dp))
                        .background(colors.bgInputSoft)
                        .border(CohraMetrics.HairlineThin, colors.borderDefault, RoundedCornerShape(9.dp)),
                    contentAlignment = Alignment.Center,
                ) {
                    SiteFavicon(
                        domainOrUrl = host,
                        fallbackLabel = host.firstOrNull()?.uppercase(),
                        size = 20.dp,
                        cornerRadius = 5.dp,
                    )
                }
                Column(modifier = Modifier.weight(1f)) {
                    BasicText(
                        text = host.ifBlank { "Current site" },
                        style = CohraType.Title.copy(
                            color = colors.textDefault,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis,
                    )
                    if (origin.isNotBlank()) {
                        BasicText(
                            text = if (isPrivate) "$origin · Private" else origin,
                            style = CohraType.Caption.copy(color = colors.textMuted),
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                        )
                    }
                }
            }

            // Connection security pill
            val badgeShape = remember { RoundedCornerShape(10.dp) }
            val badgeTint = if (isSecure) secureTint else insecureTint
            val badgeBg = if (isSecure) secureBg else insecureBg
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(badgeShape)
                    .background(badgeBg)
                    .border(CohraMetrics.HairlineThin, badgeTint.copy(alpha = 0.25f), badgeShape)
                    .padding(horizontal = 10.dp, vertical = 8.dp)
                    .testTag("site_info_security_badge"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                CohraIcon(
                    imageVector = if (isSecure) PixelIcons.Lock else PixelIcons.Shield,
                    contentDescription = null,
                    tint = badgeTint,
                    modifier = Modifier.size(14.dp),
                )
                Column(modifier = Modifier.weight(1f)) {
                    BasicText(
                        text = if (isSecure) "Connection is secure" else "Connection is not secure",
                        style = CohraType.Label.copy(
                            color = badgeTint,
                            fontWeight = FontWeight.SemiBold,
                        ),
                        maxLines = 1,
                    )
                    BasicText(
                        text = when {
                            isSecure -> "HTTPS · TLS encrypted"
                            isHttpsScheme -> "Certificate verification bypassed"
                            else -> "HTTP · Unencrypted traffic"
                        },
                        style = CohraType.Caption.copy(color = colors.textSubtle),
                        maxLines = 1,
                    )
                }
            }
        }

        Spacer(Modifier.height(12.dp))

        // Permissions section
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 4.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            BasicText(
                text = "Permissions",
                style = CohraType.Caption.copy(
                    color = colors.textMuted,
                    fontWeight = FontWeight.SemiBold,
                ),
            )
            if (hasAnyOverride) {
                val resetInteraction = remember { MutableInteractionSource() }
                BasicText(
                    text = "Reset permissions",
                    style = CohraType.Caption.copy(
                        color = colors.brand500,
                        fontWeight = FontWeight.Medium,
                    ),
                    modifier = Modifier
                        .cohraPress(resetInteraction, targetScale = 0.94f)
                        .clip(RoundedCornerShape(6.dp))
                        .clickable(
                            interactionSource = resetInteraction,
                            indication = null,
                            onClick = {
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                onResetPermissions()
                                dirtyForReload = true
                            },
                        )
                        .padding(horizontal = 6.dp, vertical = 2.dp)
                        .testTag("site_info_reset_permissions"),
                )
            }
        }

        Column(
            modifier = Modifier
                .fillMaxWidth()
                .clip(cardShape)
                .background(colors.bgCard)
                .border(CohraMetrics.Hairline, colors.borderDefault, cardShape),
        ) {
            SitePermissionType.entries.forEachIndexed { index, type ->
                val currentDecision = permissionsMap[type] ?: PermissionDecision.ASK
                val osGranted = remember(type, currentDecision, visible) {
                    isOsPermissionGranted(context, type)
                }
                SitePermissionRow(
                    type = type,
                    decision = currentDecision,
                    osPermissionMissing = currentDecision == PermissionDecision.ALLOW && !osGranted,
                    onSelect = { next ->
                        if (next != currentDecision) {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            onPermissionChange(type, next)
                            dirtyForReload = true
                        }
                    },
                )
                if (index < SitePermissionType.entries.lastIndex) {
                    Box(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 14.dp)
                            .height(CohraMetrics.HairlineThin)
                            .background(colors.borderDefault),
                    )
                }
            }
        }

        // Inline reload prompt when permissions changed while on this page
        AnimatedVisibility(
            visible = dirtyForReload,
            enter = fadeIn(CohraMotion.snappySpring()),
            exit = fadeOut(CohraMotion.snappySpring()),
        ) {
            val reloadInteraction = remember { MutableInteractionSource() }
            val pillShape = remember { RoundedCornerShape(10.dp) }
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 10.dp)
                    .cohraPress(reloadInteraction, targetScale = 0.97f)
                    .clip(pillShape)
                    .background(colors.brand500.copy(alpha = if (colors.isDark) 0.16f else 0.10f))
                    .border(CohraMetrics.Hairline, colors.brand500.copy(alpha = 0.35f), pillShape)
                    .clickable(
                        interactionSource = reloadInteraction,
                        indication = null,
                        onClick = {
                            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            dirtyForReload = false
                            onReloadPage()
                            onDismiss()
                        },
                    )
                    .padding(horizontal = 12.dp, vertical = 10.dp)
                    .testTag("site_info_reload_pill"),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.Center,
            ) {
                CohraIcon(
                    imageVector = PixelIcons.Reload,
                    contentDescription = null,
                    tint = colors.brand500,
                    modifier = Modifier.size(14.dp),
                )
                Spacer(Modifier.size(8.dp))
                BasicText(
                    text = "Reload to apply changes",
                    style = CohraType.Label.copy(
                        color = colors.brand500,
                        fontWeight = FontWeight.SemiBold,
                    ),
                )
            }
        }

        Spacer(Modifier.height(12.dp))

        // 1-tap Clear site data action
        val clearInteraction = remember { MutableInteractionSource() }
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .cohraPress(clearInteraction, targetScale = 0.98f)
                .clip(cardShape)
                .background(colors.bgCard)
                .border(CohraMetrics.Hairline, colors.borderDefault, cardShape)
                .clickable(
                    interactionSource = clearInteraction,
                    indication = null,
                    onClick = {
                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                        clearedFeedback = true
                        onClearSiteData()
                    },
                )
                .padding(horizontal = 14.dp, vertical = 12.dp)
                .testTag("site_info_clear_data"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            CohraIcon(
                imageVector = if (clearedFeedback) PixelIcons.Check else PixelIcons.Trash,
                contentDescription = null,
                tint = if (clearedFeedback) secureTint else colors.danger,
                modifier = Modifier.size(17.dp),
            )
            Column(modifier = Modifier.weight(1f)) {
                BasicText(
                    text = if (clearedFeedback) "Site data cleared" else "Clear site data",
                    style = CohraType.Body.copy(
                        color = if (clearedFeedback) secureTint else colors.danger,
                        fontWeight = FontWeight.Medium,
                    ),
                    maxLines = 1,
                )
                BasicText(
                    text = "Cookies, cache & storage",
                    style = CohraType.Caption.copy(color = colors.textMuted),
                    maxLines = 1,
                )
            }
        }
    }
}

@Composable
private fun SitePermissionRow(
    type: SitePermissionType,
    decision: PermissionDecision,
    osPermissionMissing: Boolean,
    onSelect: (PermissionDecision) -> Unit,
) {
    val colors = Cohra.colors
    val icon: ImageVector = when (type) {
        SitePermissionType.CAMERA -> PixelIcons.Camera
        SitePermissionType.MICROPHONE -> PixelIcons.Mic
        SitePermissionType.LOCATION -> PixelIcons.MapPin
        SitePermissionType.NOTIFICATIONS -> PixelIcons.Bell
    }

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 14.dp, vertical = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        CohraIcon(
            imageVector = icon,
            contentDescription = null,
            tint = colors.textSubtle,
            modifier = Modifier.size(16.dp),
        )
        Column(modifier = Modifier.weight(1f)) {
            BasicText(
                text = type.label,
                style = CohraType.Body.copy(
                    color = colors.textDefault,
                    fontWeight = FontWeight.Medium,
                ),
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            if (osPermissionMissing) {
                BasicText(
                    text = "Android permission required",
                    style = CohraType.Caption.copy(color = colors.brand500, fontSize = 10.5.sp),
                    maxLines = 1,
                )
            }
        }

        // Compact 3-state selector: Ask | Allow | Block
        val trackShape = remember { RoundedCornerShape(8.dp) }
        Row(
            modifier = Modifier
                .clip(trackShape)
                .background(colors.bgInputSoft)
                .border(CohraMetrics.HairlineThin, colors.borderDefault, trackShape)
                .padding(2.dp),
            horizontalArrangement = Arrangement.spacedBy(2.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            PermissionDecision.entries.forEach { option ->
                val isSelected = option == decision
                val segShape = remember { RoundedCornerShape(6.dp) }
                val segBg by animateColorAsState(
                    targetValue = when {
                        !isSelected -> Color.Transparent
                        option == PermissionDecision.BLOCK -> colors.danger.copy(alpha = if (colors.isDark) 0.22f else 0.14f)
                        option == PermissionDecision.ALLOW -> colors.brand500
                        else -> colors.bgCard
                    },
                    animationSpec = CohraMotion.snappySpring(),
                    label = "perm_seg_bg_${type.key}_${option.name}",
                )
                val segFg = when {
                    !isSelected -> colors.textMuted
                    option == PermissionDecision.BLOCK -> colors.danger
                    option == PermissionDecision.ALLOW -> colors.onBrand
                    else -> colors.textDefault
                }
                Box(
                    modifier = Modifier
                        .clip(segShape)
                        .background(segBg)
                        .clickable { onSelect(option) }
                        .padding(horizontal = 8.dp, vertical = 5.dp)
                        .semantics {
                            selected = isSelected
                            contentDescription = "${type.label}: ${option.label}"
                        }
                        .testTag("site_perm_${type.key}_${option.name.lowercase()}"),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(
                        text = option.label,
                        style = CohraType.Caption.copy(
                            color = segFg,
                            fontSize = 11.sp,
                            fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium,
                        ),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}

private fun isOsPermissionGranted(context: android.content.Context, type: SitePermissionType): Boolean {
    return when (type) {
        SitePermissionType.CAMERA ->
            ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
        SitePermissionType.MICROPHONE ->
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED
        SitePermissionType.LOCATION ->
            ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_FINE_LOCATION) == PackageManager.PERMISSION_GRANTED ||
                ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_COARSE_LOCATION) == PackageManager.PERMISSION_GRANTED
        SitePermissionType.NOTIFICATIONS ->
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
            } else {
                true
            }
    }
}
