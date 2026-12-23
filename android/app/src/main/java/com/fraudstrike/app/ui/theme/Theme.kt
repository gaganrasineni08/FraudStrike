package com.fraudstrike.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.GppBad
import androidx.compose.material.icons.rounded.GppGood
import androidx.compose.material.icons.rounded.GppMaybe
import androidx.compose.material.icons.rounded.ReportProblem
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.fraudstrike.app.data.Decision

private val Light = lightColorScheme(
    primary = Color(0xFF1E3A8A),
    onPrimary = Color.White,
    primaryContainer = Color(0xFFDDE4FF),
    onPrimaryContainer = Color(0xFF0B1B4D),
    secondary = Color(0xFF0F766E),
    secondaryContainer = Color(0xFFD3F2EE),
    onSecondaryContainer = Color(0xFF053B37),
    tertiary = Color(0xFF7C3AED),
    tertiaryContainer = Color(0xFFEDE4FF),
    onTertiaryContainer = Color(0xFF2E1065),
    background = Color(0xFFF7F8FC),
    onBackground = Color(0xFF151A2D),
    surface = Color(0xFFF7F8FC),
    onSurface = Color(0xFF151A2D),
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = Color(0xFFF1F3FA),
    surfaceContainer = Color(0xFFEBEEF7),
    surfaceContainerHigh = Color(0xFFE4E8F3),
    onSurfaceVariant = Color(0xFF4A5068),
    outline = Color(0xFF7A8099),
    outlineVariant = Color(0xFFD5D9E6),
    error = Color(0xFFB3261E),
)

private val Dark = darkColorScheme(
    primary = Color(0xFFB4C3FF),
    onPrimary = Color(0xFF0B1B4D),
    primaryContainer = Color(0xFF233B85),
    onPrimaryContainer = Color(0xFFDDE4FF),
    secondary = Color(0xFF7DD8CC),
    secondaryContainer = Color(0xFF0E4A45),
    onSecondaryContainer = Color(0xFFD3F2EE),
    tertiary = Color(0xFFC9B3FF),
    tertiaryContainer = Color(0xFF4A2A93),
    onTertiaryContainer = Color(0xFFEDE4FF),
    background = Color(0xFF0F1320),
    onBackground = Color(0xFFE3E6F2),
    surface = Color(0xFF0F1320),
    onSurface = Color(0xFFE3E6F2),
    surfaceContainerLowest = Color(0xFF0A0D17),
    surfaceContainerLow = Color(0xFF161B2B),
    surfaceContainer = Color(0xFF1B2133),
    surfaceContainerHigh = Color(0xFF242B40),
    onSurfaceVariant = Color(0xFFB7BCD0),
    outline = Color(0xFF8A90A8),
    outlineVariant = Color(0xFF353C52),
    error = Color(0xFFFFB4AB),
)

/** Colours and wording for each decision, tuned for light and dark. */
@Immutable
data class DecisionStyle(
    val color: Color,
    val container: Color,
    val onContainer: Color,
    val icon: ImageVector,
    val title: String,
    val short: String,
)

@Immutable
data class DecisionPalette(val styles: Map<Decision, DecisionStyle>) {
    operator fun get(d: Decision) = styles.getValue(d)
}

private fun palette(dark: Boolean) = DecisionPalette(
    mapOf(
        Decision.ALLOW to DecisionStyle(
            color = if (dark) Color(0xFF6DD69B) else Color(0xFF15803D),
            container = if (dark) Color(0xFF0F3B24) else Color(0xFFDDF5E5),
            onContainer = if (dark) Color(0xFFCFF5DC) else Color(0xFF0A3A1D),
            icon = Icons.Rounded.GppGood, title = "Looks safe", short = "Safe",
        ),
        Decision.CAUTION to DecisionStyle(
            color = if (dark) Color(0xFFF5C451) else Color(0xFFA16207),
            container = if (dark) Color(0xFF3D2E07) else Color(0xFFFDF0CF),
            onContainer = if (dark) Color(0xFFFBE7B0) else Color(0xFF3F2A02),
            icon = Icons.Rounded.GppMaybe, title = "Be careful", short = "Caution",
        ),
        Decision.VERIFY to DecisionStyle(
            color = if (dark) Color(0xFFFFA06B) else Color(0xFFC2410C),
            container = if (dark) Color(0xFF45200C) else Color(0xFFFFE6D6),
            onContainer = if (dark) Color(0xFFFFDCC7) else Color(0xFF451503),
            icon = Icons.Rounded.ReportProblem, title = "Check before you continue", short = "Verify",
        ),
        Decision.BLOCK to DecisionStyle(
            color = if (dark) Color(0xFFFF8A80) else Color(0xFFB91C1C),
            container = if (dark) Color(0xFF4A1414) else Color(0xFFFDE0DE),
            onContainer = if (dark) Color(0xFFFFDAD6) else Color(0xFF450A0A),
            icon = Icons.Rounded.GppBad, title = "Stop — likely a scam", short = "Blocked",
        ),
    )
)

val LocalDecisions = staticCompositionLocalOf { palette(false) }

private val AppType = Typography().run {
    copy(
        headlineLarge = headlineLarge.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp),
        headlineMedium = headlineMedium.copy(fontWeight = FontWeight.Bold, letterSpacing = (-0.25).sp),
        headlineSmall = headlineSmall.copy(fontWeight = FontWeight.SemiBold),
        titleLarge = titleLarge.copy(fontWeight = FontWeight.SemiBold),
        titleMedium = titleMedium.copy(fontWeight = FontWeight.SemiBold),
        labelLarge = labelLarge.copy(fontWeight = FontWeight.SemiBold),
    )
}

val Overline = TextStyle(fontSize = 11.sp, fontWeight = FontWeight.Bold, letterSpacing = 1.2.sp)

private val AppShapes = Shapes(
    small = RoundedCornerShape(10.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(24.dp),
    extraLarge = RoundedCornerShape(32.dp),
)

@Composable
fun FraudStrikeTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    androidx.compose.runtime.CompositionLocalProvider(LocalDecisions provides palette(dark)) {
        MaterialTheme(
            colorScheme = if (dark) Dark else Light,
            typography = AppType,
            shapes = AppShapes,
            content = content,
        )
    }
}
