package com.soodoh.browse.ui.components.soodoh

import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soodoh.browse.R
import com.soodoh.browse.ui.theme.Soodoh
import com.soodoh.browse.ui.theme.SoodohFont

/**
 * Official Soodoh brand mark rendered from vector drawable in the app accent color
 * (#FA500F), optionally paired with the lowercase "soodoh" wordmark.
 */
@Composable
fun SoodohLogo(
    modifier: Modifier = Modifier,
    markSize: Dp = 20.dp,
    tint: Color = Soodoh.colors.brand500,
    showWordmark: Boolean = true,
) {
    val colors = Soodoh.colors
    Row(
        modifier = modifier,
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Image(
            painter = painterResource(id = R.drawable.soodoh_logo_mark),
            contentDescription = "Soodoh",
            colorFilter = ColorFilter.tint(tint),
            modifier = Modifier.size(markSize),
        )
        if (showWordmark) {
            BasicText(
                text = "soodoh",
                style = TextStyle(
                    fontFamily = SoodohFont,
                    fontWeight = FontWeight.SemiBold,
                    fontSize = (markSize.value * 0.85f).coerceIn(14f, 24f).sp,
                    letterSpacing = (-0.5).sp,
                    color = colors.textDefault,
                ),
            )
        }
    }
}
