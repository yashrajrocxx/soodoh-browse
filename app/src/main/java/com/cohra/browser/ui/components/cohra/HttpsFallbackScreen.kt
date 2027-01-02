package com.cohra.browser.ui.components.cohra

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.cohra.browser.ui.components.CohraIcon
import com.cohra.browser.ui.icons.PixelIcons
import com.cohra.browser.ui.theme.Cohra
import com.cohra.browser.ui.theme.CohraMetrics
import com.cohra.browser.ui.theme.CohraType

/**
 * Calm bypassable interstitial shown when HTTPS-Only mode fails to connect to an upgraded `https://`
 * origin. Covers the hidden `SurfaceView` cleanly.
 */
@Composable
fun HttpsFallbackScreen(
    host: String,
    onGoBack: () -> Unit,
    onContinueToHttp: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val colors = Cohra.colors
    Column(
        modifier = modifier
            .fillMaxSize()
            .background(colors.bgDefault)
            .clickable(
                interactionSource = remember { MutableInteractionSource() },
                indication = null,
                onClick = {},
            )
            .padding(horizontal = 32.dp)
            .testTag("https_fallback_screen"),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Box(
            modifier = Modifier
                .size(56.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(colors.brand500.copy(alpha = 0.12f))
                .border(CohraMetrics.Hairline, colors.brand500.copy(alpha = 0.28f), RoundedCornerShape(16.dp)),
            contentAlignment = Alignment.Center,
        ) {
            CohraIcon(
                imageVector = PixelIcons.Shield,
                contentDescription = null,
                tint = colors.brand500,
                modifier = Modifier.size(24.dp),
            )
        }
        Spacer(Modifier.height(18.dp))
        BasicText(
            text = "Secure connection unavailable",
            style = CohraType.Heading.copy(
                color = colors.textDefault,
                fontWeight = FontWeight.SemiBold,
                textAlign = TextAlign.Center,
            ),
        )
        Spacer(Modifier.height(8.dp))
        BasicText(
            text = "$host doesn't support HTTPS. Your connection won't be encrypted if you continue.",
            style = CohraType.Body.copy(
                color = colors.textSubtle,
                textAlign = TextAlign.Center,
            ),
        )
        Spacer(Modifier.height(26.dp))
        TactileLabelButton(
            label = "Go back",
            variant = TactileButtonVariant.Accent,
            size = TactileButtonSize.Large,
            onClick = onGoBack,
            modifier = Modifier.testTag("https_fallback_go_back"),
        )
        Spacer(Modifier.height(12.dp))
        TactileLabelButton(
            label = "Continue to HTTP",
            variant = TactileButtonVariant.Ghost,
            size = TactileButtonSize.Compact,
            onClick = onContinueToHttp,
            modifier = Modifier.testTag("https_fallback_continue_http"),
        )
    }
}
