package com.soodoh.browse.ui.theme

import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.soodoh.browse.R

/**
 * Exact Kotlin Compose port of the soodoh-ui@0.3.1 CSS custom property system.
 * Every UI surface, border, text color, and accent state reads from this token object -
 * zero hardcoded hex literals inside Composables.
 *
 * Brand orange (`brand500` / `#FA500F`) is strictly reserved for:
 *  1. Brand mark (SoodohLogo)
 *  2. Primary action in the address bar / omnibox search button
 *  3. Active tab indicator
 *  4. Text caret and text selection highlight
 */
@Immutable
data class SoodohColors(
    val isLight: Boolean,
    // Surfaces
    val bgSidebar: Color,
    val bgSidebarSubtle: Color,
    val bgSubtle: Color,
    val bgDefault: Color,
    val bgCard: Color,
    val bgMenu: Color,
    val bgInput: Color,
    val bgInputSoft: Color,
    val bgUserBubble: Color,
    // Borders
    val borderDefault: Color,
    val borderDarker: Color,
    val basicGrayAlpha4: Color,
    val basicGrayAlpha8: Color,
    // Text
    val textDefault: Color,
    val textInverted: Color,
    val textSubtle: Color,
    val textMuted: Color,
    val textHint: Color,
    // Accent & interactive states
    val brand500: Color,
    val onBrand: Color,
    val statePrimary: Color,
    val stateSoft: Color,
    val stateGhostHover: Color,
    val switchOn: Color,
    // Semantic restrained helpers (derived for dialogs/danger buttons/shadows)
    val danger: Color,
    val dangerSoft: Color,
    val backdropScrim: Color,
    val shadowAmbient: Color,
    val shadowSpot: Color,
) {
    // Compatibility aliases so existing non-UI/engine code continues cleanly
    val isDark: Boolean get() = !isLight
    val canvas: Color get() = bgSubtle
    val surface: Color get() = bgCard
    val surfaceContainerHigh: Color get() = bgInputSoft
    val sheetSurface: Color get() = bgMenu
    val glassFill: Color get() = bgMenu.copy(alpha = if (isLight) 0.94f else 0.92f)
    val glassFillSolid: Color get() = bgMenu
    val glassRimTop: Color get() = borderDefault
    val glassRimBottom: Color get() = borderDarker
    val glassShadowAmbient: Color get() = shadowAmbient
    val glassShadowSpot: Color get() = shadowSpot
    val glassSheenTop: Color get() = Color.Transparent
    val inkPrimary: Color get() = textDefault
    val inkSecondary: Color get() = textSubtle
    val inkMuted: Color get() = textMuted
    val hairlineDivider: Color get() = borderDefault
    val toggleActive: Color get() = switchOn
    val toggleInactive: Color get() = basicGrayAlpha8
    val destructive: Color get() = danger
    val siteChipBg: Color get() = statePrimary
    val siteChipFg: Color get() = textInverted
    val subtleHover: Color get() = stateGhostHover
    val pinTileFill: Color get() = bgInputSoft
    val ink: Color get() = textDefault
    val mutedInk: Color get() = textSubtle
    val placeholderInk: Color get() = textHint
    val pillSurface: Color get() = bgInput
    val pillBorder: Color get() = borderDefault
    val pillShadowAmbient: Color get() = shadowAmbient
    val pillShadowSpot: Color get() = shadowSpot
    val carouselWashTop: Color get() = bgSubtle
    val carouselWashBottom: Color get() = bgSidebarSubtle
    val clearCircleBg: Color get() = basicGrayAlpha8
}

/**
 * Light theme - crisp warm-neutral alabaster surfaces with hairline borders.
 */
val LightSoodohColors = SoodohColors(
    isLight = true,
    // Surfaces
    bgSidebar = Color(0xFFF1F1EE),
    bgSidebarSubtle = Color(0xFFEAEAE6),
    bgSubtle = Color(0xFFF9F9F8),
    bgDefault = Color(0xFFFFFFFF),
    bgCard = Color(0xFFFFFFFF),
    bgMenu = Color(0xFFFFFFFF),
    bgInput = Color(0xFFFFFFFF),
    bgInputSoft = Color(0xFFF2F2F0),
    bgUserBubble = Color(0xFFEBEBE8),
    // Borders
    borderDefault = Color(0xFFE4E4E1),
    borderDarker = Color(0xFFD0D0CC),
    basicGrayAlpha4 = Color(0x0A000000),
    basicGrayAlpha8 = Color(0x14000000),
    // Text
    textDefault = Color(0xFF141413),
    textInverted = Color(0xFFFFFFFF),
    textSubtle = Color(0xFF5C5C58),
    textMuted = Color(0xFF7D7D78),
    textHint = Color(0xFF9C9C96),
    // Accent & states
    brand500 = Color(0xFFFA500F),
    onBrand = Color(0xFFFFFFFF),
    statePrimary = Color(0xFF141413),
    stateSoft = Color(0xFFF0F0EE),
    stateGhostHover = Color(0x0B000000),
    switchOn = Color(0xFF141413),
    // Semantic
    danger = Color(0xFFD12F2F),
    dangerSoft = Color(0x1AD12F2F),
    backdropScrim = Color(0x4D0D0D0C),
    shadowAmbient = Color(0x14000000),
    shadowSpot = Color(0x1A000000),
)

/**
 * Dark theme - deep charcoal surfaces with balanced subtle alpha borders.
 */
val DarkSoodohColors = SoodohColors(
    isLight = false,
    // Surfaces
    bgSidebar = Color(0xFF0C0C0B),
    bgSidebarSubtle = Color(0xFF171716),
    bgSubtle = Color(0xFF121211),
    bgDefault = Color(0xFF161615),
    bgCard = Color(0xFF1C1C1B),
    bgMenu = Color(0xFF20201F),
    bgInput = Color(0xFF1D1D1C),
    bgInputSoft = Color(0xFF262624),
    bgUserBubble = Color(0xFF2A2A28),
    // Borders
    borderDefault = Color(0xFF2C2C2A),
    borderDarker = Color(0xFF3E3E3B),
    basicGrayAlpha4 = Color(0x0AFFFFFF),
    basicGrayAlpha8 = Color(0x14FFFFFF),
    // Text
    textDefault = Color(0xFFF4F4F2),
    textInverted = Color(0xFF141413),
    textSubtle = Color(0xFFAEAEA8),
    textMuted = Color(0xFF888882),
    textHint = Color(0xFF6B6B65),
    // Accent & states
    brand500 = Color(0xFFFA500F),
    onBrand = Color(0xFFFFFFFF),
    statePrimary = Color(0xFFF4F4F2),
    stateSoft = Color(0xFF262624),
    stateGhostHover = Color(0x12FFFFFF),
    switchOn = Color(0xFFF4F4F2),
    // Semantic
    danger = Color(0xFFFF6161),
    dangerSoft = Color(0x26FF6161),
    backdropScrim = Color(0x80050504),
    shadowAmbient = Color(0x52000000),
    shadowSpot = Color(0x66000000),
)

/**
 * Radii from soodoh-ui design system.
 */
object SoodohRadii {
    val Button = 8.dp
    val Chip = 8.dp
    val NavRow = 8.dp
    val Card = 10.dp
    val Input = 10.dp
    val Menu = 10.dp
    val Modal = 14.dp
    val SheetTop = 18.dp
    val Favicon = 6.dp
    val OmniboxPill = 999.dp
}

/**
 * Spacing & layout dimensions matching soodoh-ui.
 */
object SoodohMetrics {
    val HairlineThin = 0.5.dp
    val Hairline = 1.dp
    val TouchTarget = 48.dp
    val TopBarHeight = 56.dp
    val BookmarksBarHeight = 44.dp
    val SidebarWidth = 244.dp
    val ButtonHeight = 36.dp
    val ButtonHeightCompact = 30.dp
    val ButtonHeightLarge = 42.dp
    val OmniboxHeight = 38.dp
    val ProgressBarHeight = 1.5.dp

    val Space4 = 4.dp
    val Space8 = 8.dp
    val Space12 = 12.dp
    val Space16 = 16.dp
    val Space20 = 20.dp
    val Space24 = 24.dp
    val Space32 = 32.dp

    // Legacy compat aliases used inside BrowserEngineSeam
    val PillHairline = HairlineThin
    val GlassRimWidth = Hairline
    val IslandShadowElevation = 8.dp
    val MenuCardCorner = SoodohRadii.Menu
    val SettingsCardCorner = SoodohRadii.Card
    val ListRowHeight = 48.dp
    val ListFaviconSize = 20.dp
    val SearchSheetCorner = SoodohRadii.Modal
    val SearchInputHeight = 46.dp
    val PinTileHeight = 56.dp
    val PinTileCorner = SoodohRadii.Card
    val SuggestionRowHeight = 48.dp
    val CarouselCardCorner = 14.dp
    val CarouselHorizontalPeekPadding = 32.dp
    val CarouselPageSpacing = 12.dp
    val IslandHeight = 40.dp
    val IslandCircleSize = 40.dp
    val IslandCenterWidth = 120.dp
    val IslandGap = 8.dp
    val IslandBottomMargin = 12.dp
    val MicroPillHeight = 28.dp
}

val SoodohFont = FontFamily(
    Font(R.font.inter, FontWeight.Light),
    Font(R.font.inter, FontWeight.Normal),
    Font(R.font.inter, FontWeight.Medium),
    Font(R.font.inter, FontWeight.SemiBold),
    Font(R.font.inter, FontWeight.Bold),
)

/**
 * Restrained, editorial typography - one sans family, tight tracking on headings,
 * NO all-caps labels.
 */
object SoodohType {
    val Display = TextStyle(
        fontFamily = SoodohFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 26.sp,
        lineHeight = 30.sp,
        letterSpacing = (-0.8).sp,
    )
    val Heading = TextStyle(
        fontFamily = SoodohFont,
        fontWeight = FontWeight.SemiBold,
        fontSize = 18.sp,
        lineHeight = 22.sp,
        letterSpacing = (-0.45).sp,
    )
    val Title = TextStyle(
        fontFamily = SoodohFont,
        fontWeight = FontWeight.Medium,
        fontSize = 15.sp,
        lineHeight = 20.sp,
        letterSpacing = (-0.25).sp,
    )
    val Body = TextStyle(
        fontFamily = SoodohFont,
        fontWeight = FontWeight.Normal,
        fontSize = 14.sp,
        lineHeight = 19.sp,
        letterSpacing = (-0.15).sp,
    )
    val Label = TextStyle(
        fontFamily = SoodohFont,
        fontWeight = FontWeight.Medium,
        fontSize = 13.sp,
        lineHeight = 17.sp,
        letterSpacing = (-0.1).sp,
    )
    val Subtitle = TextStyle(
        fontFamily = SoodohFont,
        fontWeight = FontWeight.Normal,
        fontSize = 12.sp,
        lineHeight = 16.sp,
        letterSpacing = (-0.05).sp,
    )
    val Caption = TextStyle(
        fontFamily = SoodohFont,
        fontWeight = FontWeight.Normal,
        fontSize = 11.5.sp,
        lineHeight = 15.sp,
        letterSpacing = 0.sp,
    )
    val Tabular = TextStyle(
        fontFamily = SoodohFont,
        fontWeight = FontWeight.Medium,
        fontSize = 12.sp,
        lineHeight = 14.sp,
        letterSpacing = (-0.1).sp,
        fontFeatureSettings = "tnum",
    )

    // Compat aliases
    val Input: TextStyle get() = Body
    val RowTitle: TextStyle get() = Title.copy(fontSize = 14.sp)
    val RowSubtitle: TextStyle get() = Subtitle
    val SectionLabel: TextStyle get() = Label.copy(fontSize = 12.5.sp, letterSpacing = (-0.1).sp)
    val LargeTitle: TextStyle get() = Display
    val MicroPill: TextStyle get() = Label.copy(fontSize = 12.sp)
    val ChipLabel: TextStyle get() = Label
    val CarouselTitle: TextStyle get() = Title
    val TabularMeta: TextStyle get() = Tabular
}
