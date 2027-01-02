package com.cohra.browser.ui.components.cohra

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandHorizontally
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.shrinkHorizontally
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.WindowInsetsSides
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.only
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.zIndex
import com.cohra.browser.ui.components.SiteFavicon
import com.cohra.browser.ui.components.CohraIcon
import com.cohra.browser.ui.icons.PixelIcons
import com.cohra.browser.ui.motion.CohraMotion
import com.cohra.browser.ui.motion.cohraPress
import com.cohra.browser.ui.theme.Cohra
import com.cohra.browser.ui.theme.CohraMetrics
import com.cohra.browser.ui.theme.CohraType
import kotlinx.coroutines.launch
import kotlin.math.abs
import kotlin.math.tanh

/**
 * Fluid 3-piece Cohra floating bottom cluster:
 *      [ Home ]   [ (f) example.com | Home 1/3 ]   [ ⋮ ]
 *
 * Magnetic horizontal gesture mechanics:
 *  - Smooth rubber-band `tanh` resistance so dragging feels weighty and responsive (never rigid).
 *  - `VelocityTracker` fling detection so a quick flick switches tabs or Speed Dial folders even
 *    on a short swipe.
 *  - Crisp haptic commit tick the moment your thumb crosses the switch threshold, with coupled
 *    subtle parallax on the flanking Home / More squircles and directional content crossfade.
 */
@Composable
fun FloatingBottomBar(
    isNewTab: Boolean,
    centerLabel: String,
    isSecure: Boolean,
    isPrivate: Boolean,
    isMinimized: Boolean = false,
    onHomeClick: () -> Unit,
    onCenterClick: () -> Unit,
    onSiteInfoClick: (() -> Unit)? = null,
    onExpandClick: () -> Unit,
    onSwipeLeft: () -> Unit,
    onSwipeRight: () -> Unit,
    onMoreClick: () -> Unit,
    domainOrUrl: String = centerLabel,
    folderPageLabel: String? = null,
    pageIndex: Int = 0,
    downloadActive: Boolean = false,
    downloadProgress: Float = 0f,
    downloadIndeterminate: Boolean = false,
    downloadCompleteFlash: Boolean = false,
    onDownloadClick: () -> Unit = {},
    centerFocusRequester: FocusRequester? = null,
    modifier: Modifier = Modifier,
) {
    val colors = Cohra.colors
    val reducedMotion = Cohra.reducedMotion
    val haptics = LocalHapticFeedback.current
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()

    val swipeThresholdPx = with(density) { 26.dp.toPx() }
    val maxRubberPx = with(density) { 22.dp.toPx() }
    val flingVelocityPx = with(density) { 320.dp.toPx() }
    val gutterRevealPx = with(density) { 10.dp.toPx() }

    val dragSettle = remember { Animatable(0f) }
    var isSwiping by remember { mutableStateOf(false) }
    var rawDragX by remember { mutableFloatStateOf(0f) }
    var armedDir by remember { mutableIntStateOf(0) } // -1 right, +1 left, 0 neutral
    var lastSwipeDir by remember { mutableIntStateOf(1) }
    var prevPageIndex by remember { mutableIntStateOf(pageIndex) }
    val computedDir = when {
        pageIndex > prevPageIndex -> 1
        pageIndex < prevPageIndex -> -1
        else -> lastSwipeDir
    }
    SideEffect {
        if (pageIndex != prevPageIndex) {
            lastSwipeDir = if (pageIndex > prevPageIndex) 1 else -1
            prevPageIndex = pageIndex
        }
    }

    val settleSpring = remember {
        spring<Float>(dampingRatio = 0.88f, stiffness = 560f)
    }

    val rubberDragX = when {
        reducedMotion -> 0f
        isSwiping -> (tanh((rawDragX / maxRubberPx).toDouble()).toFloat()) * maxRubberPx
        else -> dragSettle.value
    }
    val dragProgress = if (reducedMotion) 0f else (abs(rubberDragX) / (maxRubberPx * 0.85f)).coerceIn(0f, 1f)
    val pullingLeft = rubberDragX < -1f
    val pullingRight = rubberDragX > 1f
    val cueAlpha = ((dragProgress - 0.16f) / 0.50f).coerceIn(0f, 0.92f)

    val sideShape = remember { RoundedCornerShape(14.dp) }
    val centerShape = remember { RoundedCornerShape(14.dp) }
    val sideBorderColor = if (colors.isLight) colors.borderDefault.copy(alpha = 0.92f) else colors.borderDarker

    val cleanDisplayLabel = remember(centerLabel, isNewTab, isPrivate) {
        when {
            isNewTab && isPrivate -> "Private"
            isNewTab -> centerLabel
            else -> centerLabel.removePrefix("www.")
        }
    }
    val fallbackChar = remember(cleanDisplayLabel) {
        cleanDisplayLabel.firstOrNull()?.uppercase() ?: "•"
    }

    val isCompactHeight = LocalConfiguration.current.screenHeightDp < 500
    val barSafeInsets = WindowInsets.navigationBars
        .union(WindowInsets.displayCutout.only(WindowInsetsSides.Horizontal))

    Box(
        modifier = modifier
            .windowInsetsPadding(barSafeInsets)
            .padding(bottom = if (isCompactHeight) 8.dp else 12.dp)
            .height(50.dp)
            .testTag("floating_bottom_bar"),
        contentAlignment = Alignment.BottomCenter,
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            // LEFT: Home squircle nudges outward cleanly to reveal left chevron in open gutter
            FloatingSideButton(
                icon = PixelIcons.Home,
                contentDescription = "Home",
                iconTint = if (isNewTab) colors.textDefault else colors.textSubtle,
                isActive = isNewTab,
                borderColor = sideBorderColor,
                shape = sideShape,
                onClick = onHomeClick,
                modifier = Modifier
                    .width(44.dp)
                    .height(50.dp)
                    .graphicsLayer {
                        translationX = when {
                            pullingRight -> -gutterRevealPx * dragProgress
                            pullingLeft -> rubberDragX * 0.10f
                            else -> 0f
                        }
                        val s = 1f - dragProgress * 0.03f
                        scaleX = s
                        scaleY = s
                    }
                    .testTag("bottom_bar_home"),
            )

            // CENTER: Magnetic address / Speed Dial folder capsule with flanking outside chevrons
            val centerInteraction = remember { MutableInteractionSource() }
            val centerPressed by centerInteraction.collectIsPressedAsState()
            val centerBg by animateColorAsState(
                targetValue = if (centerPressed) colors.bgInputSoft else colors.bgCard.copy(alpha = 0.96f),
                animationSpec = CohraMotion.snappySpring(),
                label = "bar3_center_bg",
            )
            val centerElevState = animateDpAsState(
                targetValue = when {
                    centerPressed -> 2.dp
                    isSwiping && !reducedMotion -> 10.dp
                    else -> 8.dp
                },
                animationSpec = CohraMotion.snappySpring(),
                label = "bar3_center_elev",
            )
            val swipeScaleState = animateFloatAsState(
                targetValue = if (isSwiping && !reducedMotion) 1.02f else 1f,
                animationSpec = CohraMotion.snappySpring(),
                label = "bar3_swipe_scale",
            )

            Box(
                modifier = Modifier
                    .zIndex(2f)
                    .width(198.dp)
                    .height(50.dp),
                contentAlignment = Alignment.Center,
            ) {
                // Dedicated outside left/right directional chevrons - never overlap pill text/icons
                if (pullingRight && cueAlpha > 0.02f) {
                    CohraIcon(
                        imageVector = PixelIcons.ChevronLeft,
                        contentDescription = null,
                        tint = if (armedDir < 0) colors.brand500 else colors.textMuted,
                        modifier = Modifier
                            .align(Alignment.CenterStart)
                            .graphicsLayer {
                                translationX = (-14.dp.toPx() * (0.45f + 0.55f * dragProgress)) + (rubberDragX * 0.22f)
                                alpha = cueAlpha
                                val s = 0.8f + 0.25f * dragProgress
                                scaleX = s
                                scaleY = s
                            }
                            .size(12.dp),
                    )
                }
                if (pullingLeft && cueAlpha > 0.02f) {
                    CohraIcon(
                        imageVector = PixelIcons.ChevronRight,
                        contentDescription = null,
                        tint = if (armedDir > 0) colors.brand500 else colors.textMuted,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .graphicsLayer {
                                translationX = (14.dp.toPx() * (0.45f + 0.55f * dragProgress)) + (rubberDragX * 0.22f)
                                alpha = cueAlpha
                                val s = 0.8f + 0.25f * dragProgress
                                scaleX = s
                                scaleY = s
                            }
                            .size(12.dp),
                    )
                }

                Box(
                    modifier = Modifier
                        .width(198.dp)
                        .height(50.dp)
                        .then(
                            if (centerFocusRequester != null) {
                                Modifier.focusRequester(centerFocusRequester)
                            } else {
                                Modifier
                            },
                        )
                        .focusable(interactionSource = centerInteraction)
                        .onPreviewKeyEvent { event ->
                            if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                            when (event.key) {
                                Key.DirectionLeft -> {
                                    lastSwipeDir = -1
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSwipeRight()
                                    true
                                }
                                Key.DirectionRight -> {
                                    lastSwipeDir = 1
                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    onSwipeLeft()
                                    true
                                }
                                Key.Enter, Key.NumPadEnter, Key.Spacebar -> {
                                    if (isMinimized) onExpandClick() else onCenterClick()
                                    true
                                }
                                else -> false
                            }
                        }
                        .graphicsLayer {
                            translationX = rubberDragX * 0.48f
                            val s = swipeScaleState.value
                            scaleX = s
                            scaleY = s
                        }
                        .pointerInput(isNewTab, isMinimized, reducedMotion) {
                            val vt = VelocityTracker()
                            var totalDx = 0f
                            detectHorizontalDragGestures(
                                onDragStart = {
                                    vt.resetTracking()
                                    totalDx = 0f
                                    rawDragX = 0f
                                    armedDir = 0
                                    isSwiping = true
                                },
                                onDragEnd = {
                                    val vx = vt.calculateVelocity().x
                                    val dx = totalDx
                                    val rubberSnapshot = if (reducedMotion) {
                                        0f
                                    } else {
                                        (tanh((rawDragX / maxRubberPx).toDouble()).toFloat()) * maxRubberPx
                                    }
                                    isSwiping = false
                                    armedDir = 0
                                    rawDragX = 0f
                                    scope.launch {
                                        dragSettle.snapTo(rubberSnapshot)
                                        if (reducedMotion) {
                                            dragSettle.snapTo(0f)
                                        } else {
                                            dragSettle.animateTo(0f, settleSpring)
                                        }
                                    }

                                    val shouldLeft = dx <= -swipeThresholdPx || (vx <= -flingVelocityPx && dx < -12f)
                                    val shouldRight = dx >= swipeThresholdPx || (vx >= flingVelocityPx && dx > 12f)
                                    if (shouldLeft) {
                                        lastSwipeDir = 1
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSwipeLeft()
                                    } else if (shouldRight) {
                                        lastSwipeDir = -1
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                        onSwipeRight()
                                    }
                                },
                                onDragCancel = {
                                    val rubberSnapshot = if (reducedMotion) {
                                        0f
                                    } else {
                                        (tanh((rawDragX / maxRubberPx).toDouble()).toFloat()) * maxRubberPx
                                    }
                                    isSwiping = false
                                    armedDir = 0
                                    rawDragX = 0f
                                    scope.launch {
                                        dragSettle.snapTo(rubberSnapshot)
                                        if (reducedMotion) {
                                            dragSettle.snapTo(0f)
                                        } else {
                                            dragSettle.animateTo(0f, settleSpring)
                                        }
                                    }
                                },
                                onHorizontalDrag = { change, amount ->
                                    change.consume()
                                    vt.addPosition(change.uptimeMillis, change.position)
                                    totalDx += amount
                                    rawDragX = totalDx
                                    val nextArmed = when {
                                        totalDx <= -swipeThresholdPx -> 1
                                        totalDx >= swipeThresholdPx -> -1
                                        else -> 0
                                    }
                                    if (nextArmed != 0 && nextArmed != armedDir) {
                                        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                    }
                                    armedDir = nextArmed
                                },
                            )
                        }
                        .clickable(
                            interactionSource = centerInteraction,
                            indication = null,
                            onClick = { if (isMinimized) onExpandClick() else onCenterClick() },
                        )
                        .semantics {
                            contentDescription = if (isNewTab) {
                                "Speed dial folder $cleanDisplayLabel. Tap to enter URL or swipe to switch folder."
                            } else {
                                "Address $cleanDisplayLabel. Tap to enter URL or swipe to switch tab."
                            }
                            customActions = listOf(
                                CustomAccessibilityAction(
                                    label = if (isNewTab) "Previous folder" else "Previous tab",
                                ) {
                                    lastSwipeDir = -1
                                    onSwipeRight()
                                    true
                                },
                                CustomAccessibilityAction(
                                    label = if (isNewTab) "Next folder" else "Next tab",
                                ) {
                                    lastSwipeDir = 1
                                    onSwipeLeft()
                                    true
                                },
                            )
                        }
                        .testTag("bottom_bar_center"),
                    contentAlignment = Alignment.Center,
                ) {
                    Box(
                        modifier = Modifier
                            .width(198.dp)
                            .height(44.dp)
                            .cohraPress(centerInteraction, targetScale = 0.95f)
                            .graphicsLayer {
                                shadowElevation = centerElevState.value.toPx()
                                shape = centerShape
                                clip = false
                                ambientShadowColor = colors.shadowAmbient
                                spotShadowColor = colors.shadowSpot
                            }
                            .clip(centerShape)
                            .background(centerBg)
                            .border(
                                width = CohraMetrics.Hairline,
                                color = colors.borderDarker,
                                shape = centerShape,
                            )
                            .padding(horizontal = 12.dp)
                            .clipToBounds(),
                        contentAlignment = Alignment.Center,
                    ) {
                        Row(
                            modifier = Modifier.fillMaxSize(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = if (isNewTab && folderPageLabel != null) {
                                Arrangement.SpaceBetween
                            } else {
                                Arrangement.Center
                            },
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(6.dp),
                                modifier = Modifier.weight(1f, fill = false),
                            ) {
                                // Tappable security / site-info badge on web pages
                                if (!isNewTab && onSiteInfoClick != null) {
                                    val lockInteraction = remember { MutableInteractionSource() }
                                    Box(
                                        modifier = Modifier
                                            .size(24.dp)
                                            .cohraPress(lockInteraction, targetScale = 0.88f)
                                            .clip(CircleShape)
                                            .clickable(
                                                interactionSource = lockInteraction,
                                                indication = null,
                                                onClick = {
                                                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                                                    onSiteInfoClick()
                                                },
                                            )
                                            .semantics {
                                                contentDescription = if (isSecure) {
                                                    "Site info, connection secure"
                                                } else {
                                                    "Site info, connection not secure"
                                                }
                                            }
                                            .testTag("bottom_bar_site_info"),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        CohraIcon(
                                            imageVector = if (isPrivate) {
                                                PixelIcons.Shield
                                            } else if (isSecure) {
                                                PixelIcons.Lock
                                            } else {
                                                PixelIcons.Shield
                                            },
                                            contentDescription = null,
                                            tint = if (isSecure) colors.textMuted else colors.brand500,
                                            modifier = Modifier.size(13.dp),
                                        )
                                    }
                                } else if (isPrivate) {
                                    CohraIcon(
                                        imageVector = PixelIcons.Shield,
                                        contentDescription = null,
                                        tint = colors.textSubtle,
                                        modifier = Modifier.size(15.dp),
                                    )
                                } else if (!isNewTab) {
                                    SiteFavicon(
                                        domainOrUrl = domainOrUrl,
                                        fallbackLabel = fallbackChar,
                                        size = 18.dp,
                                        cornerRadius = 5.dp,
                                    )
                                } else if (folderPageLabel != null) {
                                    CohraIcon(
                                        imageVector = PixelIcons.Search,
                                        contentDescription = null,
                                        tint = colors.textSubtle,
                                        modifier = Modifier.size(14.dp),
                                    )
                                }

                                // Animate ONLY the label text cleanly along the real swipe/pager direction
                                AnimatedContent(
                                    targetState = cleanDisplayLabel,
                                    transitionSpec = {
                                        if (reducedMotion) {
                                            fadeIn(androidx.compose.animation.core.snap()) togetherWith
                                                fadeOut(androidx.compose.animation.core.snap())
                                        } else {
                                            val dir = if (computedDir >= 0) 1 else -1
                                            val travelPx = with(density) { 12.dp.toPx().toInt() }
                                            (fadeIn(com.cohra.browser.ui.motion.MotionTokens.fadeInSpec(150)) +
                                                slideInHorizontally(com.cohra.browser.ui.motion.MotionTokens.pushPopSpring()) { dir * travelPx })
                                                .togetherWith(
                                                    fadeOut(com.cohra.browser.ui.motion.MotionTokens.fadeOutSpec(120)) +
                                                        slideOutHorizontally(com.cohra.browser.ui.motion.MotionTokens.pushPopSpring()) { -dir * travelPx },
                                                )
                                        }
                                    },
                                    label = "bar3_label_swap",
                                ) { label ->
                                    BasicText(
                                        text = label,
                                        style = CohraType.Label.copy(
                                            fontSize = 13.sp,
                                            fontWeight = FontWeight.Medium,
                                            letterSpacing = (-0.15).sp,
                                            color = colors.textDefault,
                                        ),
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                }
                            }

                            AnimatedVisibility(
                                visible = downloadActive || downloadCompleteFlash,
                                enter = fadeIn(com.cohra.browser.ui.motion.MotionTokens.fadeInSpec(150)) +
                                    expandHorizontally(com.cohra.browser.ui.motion.MotionTokens.pushPopSpring()),
                                exit = fadeOut(com.cohra.browser.ui.motion.MotionTokens.fadeOutSpec(120)) +
                                    shrinkHorizontally(com.cohra.browser.ui.motion.MotionTokens.sheetDismissSpring()),
                            ) {
                                DownloadProgressRingIcon(
                                    progress = if (downloadCompleteFlash && !downloadActive) 1f else downloadProgress,
                                    isComplete = downloadCompleteFlash && !downloadActive,
                                    isIndeterminate = downloadActive && downloadIndeterminate,
                                    onClick = onDownloadClick,
                                    modifier = Modifier.padding(start = 6.dp),
                                )
                            }
                            if (!(downloadActive || downloadCompleteFlash) && isNewTab && folderPageLabel != null) {
                                AnimatedContent(
                                    targetState = folderPageLabel,
                                    transitionSpec = {
                                        fadeIn(tween(140)) togetherWith fadeOut(tween(90))
                                    },
                                    label = "bar3_page_num",
                                ) { pageText ->
                                    BasicText(
                                        text = pageText,
                                        style = CohraType.Tabular.copy(
                                            fontSize = 10.5.sp,
                                            color = colors.textMuted,
                                        ),
                                        maxLines = 1,
                                        modifier = Modifier.padding(start = 6.dp),
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // RIGHT: More squircle nudges outward cleanly to reveal right chevron in open gutter
            FloatingSideButton(
                icon = PixelIcons.MoreVertical,
                contentDescription = "More options",
                iconTint = colors.textDefault.copy(alpha = 0.85f),
                isActive = false,
                borderColor = sideBorderColor,
                shape = sideShape,
                onClick = onMoreClick,
                modifier = Modifier
                    .width(44.dp)
                    .height(50.dp)
                    .graphicsLayer {
                        translationX = when {
                            pullingLeft -> gutterRevealPx * dragProgress
                            pullingRight -> rubberDragX * 0.10f
                            else -> 0f
                        }
                        val s = 1f - dragProgress * 0.03f
                        scaleX = s
                        scaleY = s
                    }
                    .testTag("bottom_bar_more"),
            )
        }
    }
}

@Composable
private fun FloatingSideButton(
    icon: ImageVector,
    contentDescription: String,
    iconTint: Color,
    isActive: Boolean,
    borderColor: Color,
    shape: RoundedCornerShape,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Cohra.colors
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val bg by animateColorAsState(
        targetValue = when {
            pressed -> colors.bgInputSoft
            isActive -> colors.bgCard
            else -> colors.bgCard.copy(alpha = 0.96f)
        },
        animationSpec = CohraMotion.snappySpring(),
        label = "bar3_side_bg",
    )
    val elevState = animateDpAsState(
        targetValue = if (pressed) 2.dp else 7.dp,
        animationSpec = CohraMotion.snappySpring(),
        label = "bar3_side_elev",
    )

    Box(
        modifier = modifier
            .semantics { this.contentDescription = contentDescription }
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            ),
        contentAlignment = Alignment.Center,
    ) {
        Box(
            modifier = Modifier
                .size(44.dp)
                .cohraPress(interaction, targetScale = 0.91f)
                .graphicsLayer {
                    shadowElevation = elevState.value.toPx()
                    this.shape = shape
                    clip = false
                    ambientShadowColor = colors.shadowAmbient
                    spotShadowColor = colors.shadowSpot
                }
                .clip(shape)
                .background(bg)
                .border(
                    width = CohraMetrics.Hairline,
                    color = borderColor,
                    shape = shape,
                ),
            contentAlignment = Alignment.Center,
        ) {
            CohraIcon(
                imageVector = icon,
                contentDescription = null,
                tint = iconTint,
                modifier = Modifier.size(19.dp),
            )
        }
    }
}

/**
 * Compact download icon inside a circular filling progress ring.
 * Reused inside FloatingBottomBar and LinkViewerActivity's top toolbar.
 *
 * Uses smooth linear-damped sweep interpolation for deterministic downloads, a gentle
 * continuous orbital sweep when total size is unknown (indeterminate), and a tactile
 * completion pop + icon crossfade when finished.
 */
@Composable
fun DownloadProgressRingIcon(
    progress: Float,
    isComplete: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    isIndeterminate: Boolean = false,
    inkColor: Color? = null,
) {
    val colors = Cohra.colors
    val reducedMotion = Cohra.reducedMotion
    val resolvedInk = inkColor ?: colors.textDefault
    val trackColor = if (inkColor != null) inkColor.copy(alpha = 0.14f) else colors.basicGrayAlpha8
    val ringColor = colors.brand500

    val animatedSweep by animateFloatAsState(
        targetValue = (if (isComplete) 1f else progress.coerceIn(0.06f, 0.99f)) * 360f,
        animationSpec = tween(durationMillis = 260, easing = FastOutSlowInEasing),
        label = "dl_ring_sweep",
    )

    val orbitAngle = if (isIndeterminate && !isComplete && !reducedMotion) {
        val infinite = rememberInfiniteTransition(label = "dl_indeterminate_orbit")
        infinite.animateFloat(
            initialValue = 0f,
            targetValue = 360f,
            animationSpec = infiniteRepeatable(
                animation = tween(durationMillis = 920, easing = LinearEasing),
                repeatMode = RepeatMode.Restart,
            ),
            label = "dl_orbit_deg",
        ).value
    } else {
        0f
    }

    val completePopScale = remember { Animatable(1f) }
    LaunchedEffect(isComplete) {
        if (isComplete && !reducedMotion) {
            completePopScale.snapTo(0.86f)
            completePopScale.animateTo(
                targetValue = 1.12f,
                animationSpec = tween(durationMillis = 140, easing = FastOutSlowInEasing),
            )
            completePopScale.animateTo(
                targetValue = 1f,
                animationSpec = spring(dampingRatio = 0.62f, stiffness = Spring.StiffnessMedium),
            )
        } else {
            completePopScale.snapTo(1f)
        }
    }

    val interaction = remember { MutableInteractionSource() }

    Box(
        modifier = modifier
            .size(28.dp)
            .graphicsLayer {
                val s = completePopScale.value
                scaleX = s
                scaleY = s
            }
            .clip(CircleShape)
            .cohraPress(interaction, targetScale = 0.88f)
            .clickable(
                interactionSource = interaction,
                indication = null,
                onClick = onClick,
            )
            .semantics {
                contentDescription = if (isComplete) "Download complete. Open downloads." else "Downloading. Open downloads."
            }
            .testTag("download_progress_ring"),
        contentAlignment = Alignment.Center,
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val strokePx = 2.dp.toPx()
            drawArc(
                color = trackColor,
                startAngle = 0f,
                sweepAngle = 360f,
                useCenter = false,
                style = Stroke(width = strokePx, cap = StrokeCap.Round),
            )
            if (isIndeterminate && !isComplete) {
                drawArc(
                    color = ringColor,
                    startAngle = -90f + orbitAngle,
                    sweepAngle = 112f,
                    useCenter = false,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
            } else {
                drawArc(
                    color = ringColor,
                    startAngle = -90f,
                    sweepAngle = animatedSweep,
                    useCenter = false,
                    style = Stroke(width = strokePx, cap = StrokeCap.Round),
                )
            }
        }
        AnimatedContent(
            targetState = isComplete,
            transitionSpec = {
                (fadeIn(com.cohra.browser.ui.motion.MotionTokens.fadeInSpec(150)) +
                    scaleIn(com.cohra.browser.ui.motion.MotionTokens.pressScaleSpring(), initialScale = 0.72f)) togetherWith
                    (fadeOut(com.cohra.browser.ui.motion.MotionTokens.fadeOutSpec(120)) +
                        scaleOut(com.cohra.browser.ui.motion.MotionTokens.sheetDismissSpring(), targetScale = 0.72f))
            },
            label = "dl_ring_glyph",
        ) { done ->
            CohraIcon(
                imageVector = if (done) PixelIcons.Check else PixelIcons.Download,
                contentDescription = null,
                tint = if (done) colors.brand500 else resolvedInk,
                modifier = Modifier.size(12.dp),
            )
        }
    }
}

private val DownloadFlyEasing = CubicBezierEasing(0.22f, 1f, 0.36f, 1f)

/**
 * Fluid curved-arc droplet gliding smoothly into the URL bar (bottom bar in MainActivity,
 * or top toolbar in LinkViewerActivity when [flyUp] is true) when a download starts.
 * Uses pure graphicsLayer transforms (zero layout/recomposition jitter) for native 120 FPS motion.
 */
@Composable
fun DownloadFlyIntoBarEffect(
    triggerNonce: Int,
    modifier: Modifier = Modifier,
    flyUp: Boolean = false,
) {
    if (triggerNonce <= 0 || Cohra.reducedMotion) return
    val colors = Cohra.colors
    val density = LocalDensity.current
    val progress = remember(triggerNonce) { Animatable(0f) }

    LaunchedEffect(triggerNonce) {
        progress.snapTo(0f)
        progress.animateTo(
            targetValue = 1f,
            animationSpec = tween(durationMillis = 620, easing = DownloadFlyEasing),
        )
    }

    val p = progress.value
    if (p >= 0.995f) return

    val travelPx = with(density) { 188.dp.toPx() }
    val swayPx = with(density) { 20.dp.toPx() }
    val arcLiftPx = with(density) { 14.dp.toPx() }
    val direction = if (flyUp) 1f else -1f
    val yOffset = direction * travelPx * (1f - p) - kotlin.math.sin(p * Math.PI).toFloat() * arcLiftPx
    val xOffset = kotlin.math.sin(p * Math.PI).toFloat() * swayPx * (if (flyUp) -1f else 1f)
    val alpha = when {
        p < 0.14f -> p / 0.14f
        p > 0.74f -> (1f - p) / 0.26f
        else -> 1f
    }.coerceIn(0f, 1f)
    val scale = when {
        p < 0.20f -> 0.72f + (p / 0.20f) * 0.36f
        else -> 1.08f - ((p - 0.20f) / 0.80f) * 0.58f
    }.coerceIn(0.48f, 1.08f)

    Box(
        modifier = modifier
            .graphicsLayer {
                translationX = xOffset
                translationY = yOffset
                this.alpha = alpha
                scaleX = scale
                scaleY = scale
            }
            .size(34.dp)
            .shadow(12.dp, CircleShape, ambientColor = colors.brand500.copy(alpha = 0.45f), spotColor = colors.brand500.copy(alpha = 0.55f))
            .clip(CircleShape)
            .background(colors.brand500)
            .border(1.5.dp, colors.onBrand.copy(alpha = 0.25f), CircleShape),
        contentAlignment = Alignment.Center,
    ) {
        CohraIcon(
            imageVector = PixelIcons.Download,
            contentDescription = null,
            tint = colors.onBrand,
            modifier = Modifier.size(15.dp),
        )
    }
}
