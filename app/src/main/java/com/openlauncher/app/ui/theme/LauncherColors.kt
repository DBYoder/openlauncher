package com.openlauncher.app.ui.theme

import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.openlauncher.app.data.ColorRole

/**
 * The launcher's colour roles. Widgets and screens ask for a role ("secondary text", "border") instead of writing a
 * colour, so a theme or a per-role override (the Color Engine) changes every place that role is used.
 *
 * Night roles are the user's text colour at fixed strengths, which is what the widgets already did; day roles are the
 * greys the day palette used most. Read them with [LauncherTheme.colors] inside [OpenLauncherTheme].
 */
@Immutable
data class LauncherColors(
    /** Main text, numbers, clock hands. */
    val content: Color,
    /** Supporting text: units, conditions, sublabels. */
    val contentSecondary: Color,
    /** Small printed labels and captions (e.g. "TRIP", "ALT"). */
    val label: Color,
    /** Status, control and inactive icons; minor clock ticks. */
    val icon: Color,
    /** Outlines: rings, buttons, input fields. */
    val border: Color,
    /** Hairline separators between rows and sections. */
    val divider: Color,
    /** Empty part of bars and gauges. */
    val track: Color,
    /** Dialogs, menus and tiles. */
    val surface: Color,
    /** Inactive chips and toggles, secondary panels. */
    val surfaceVariant: Color,
    /** Controls that cannot be used right now. */
    val disabled: Color,
    /** Destructive or alarming things: reset, stopped, errors. */
    val danger: Color,
) {
    operator fun get(role: ColorRole): Color = when (role) {
        ColorRole.CONTENT -> content
        ColorRole.CONTENT_SECONDARY -> contentSecondary
        ColorRole.LABEL -> label
        ColorRole.ICON -> icon
        ColorRole.BORDER -> border
        ColorRole.DIVIDER -> divider
        ColorRole.TRACK -> track
        ColorRole.SURFACE -> surface
        ColorRole.SURFACE_VARIANT -> surfaceVariant
        ColorRole.DISABLED -> disabled
        ColorRole.DANGER -> danger
    }

    /** These roles with the user's Color Engine overrides (ARGB) applied. */
    fun withOverrides(overrides: Map<ColorRole, Int>): LauncherColors {
        if (overrides.isEmpty()) return this
        fun pick(role: ColorRole) = overrides[role]?.let { Color(it) } ?: this[role]
        return LauncherColors(
            content = pick(ColorRole.CONTENT),
            contentSecondary = pick(ColorRole.CONTENT_SECONDARY),
            label = pick(ColorRole.LABEL),
            icon = pick(ColorRole.ICON),
            border = pick(ColorRole.BORDER),
            divider = pick(ColorRole.DIVIDER),
            track = pick(ColorRole.TRACK),
            surface = pick(ColorRole.SURFACE),
            surfaceVariant = pick(ColorRole.SURFACE_VARIANT),
            disabled = pick(ColorRole.DISABLED),
            danger = pick(ColorRole.DANGER),
        )
    }

    companion object {
        fun night(text: Color) = LauncherColors(
            content = text,
            contentSecondary = text.copy(alpha = 0.50f),
            label = text.copy(alpha = 0.32f),
            icon = text.copy(alpha = 0.40f),
            border = text.copy(alpha = 0.15f),
            divider = text.copy(alpha = 0.10f),
            track = text.copy(alpha = 0.08f),
            surface = Color(0xFF0C0C0C),
            surfaceVariant = Color(0xFF1A1A1A),
            disabled = Color(0xFF333333),
            danger = Color(0xFFFF2D55),
        )

        fun day() = LauncherColors(
            content = Color(0xFF111111),
            contentSecondary = Color(0xFF888888),
            label = Color(0xFF777777),
            icon = Color(0xFF666666),
            border = Color(0xFFCCCCCC),
            divider = Color(0xFFCCCCCC),
            track = Color(0xFFD6D6D6),
            surface = Color(0xFFFFFFFF),
            surfaceVariant = Color(0xFFE9ECEF),
            disabled = Color(0xFFCED4DA),
            danger = Color(0xFFE03131),
        )
    }
}

val LocalLauncherColors = staticCompositionLocalOf { LauncherColors.night(Color.White) }

object LauncherTheme {
    val colors: LauncherColors
        @Composable @ReadOnlyComposable get() = LocalLauncherColors.current
}
