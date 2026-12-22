package dev.watchlink.app

import androidx.compose.runtime.Composable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.unit.dp

/** Visual mode follows EchoPods' iOS-inspired / Material appearance choice. */
internal enum class WatchLinkDesignMode(val title: String) {
    Ios("iOS"),
    Android("Android"),
}

internal val LocalWatchLinkDesignMode = staticCompositionLocalOf { WatchLinkDesignMode.Ios }

/** Shared layout values used by WatchLink's EchoPods-family Compose components. */
internal object WatchLinkDesignTokens {
    val ScreenHorizontalPadding = 16.dp
    val HeaderHeight = 64.dp
    val HeaderButtonSize = 48.dp
    val GroupCornerRadius = 26.dp
    val ControlCornerRadius = 28.dp
    val ControlMinimumHeight = 48.dp
    val GroupHorizontalPadding = 16.dp
    val GroupVerticalPadding = 6.dp
    val GroupRowMinimumHeight = 58.dp
    val SliderTrackHeight = 6.dp
    val SliderThumbWidth = 40.dp
    val SliderThumbHeight = 24.dp
    val SectionGap = 16.dp
    val RowTitleToDescriptionGap = 4.dp
    val ControlColumnGap = 12.dp
}

@Composable
internal fun isIosWatchLinkAppearance(): Boolean = LocalWatchLinkDesignMode.current == WatchLinkDesignMode.Ios
