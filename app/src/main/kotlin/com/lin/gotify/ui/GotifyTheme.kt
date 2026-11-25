package com.lin.gotify.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.os.Build
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import com.lin.gotify.model.PriorityTier

/**
 * 扩展语义色：连接状态与四档优先级在深浅色模式下的高对比度配色。
 * 独立于 Material 3 动态取色，保证绿/琥珀/红/蓝等状态语义始终清晰可辨。
 */
@Immutable
data class GotifyColors(
    val statusConnected: Color,
    val statusConnectedContainer: Color,
    val statusReconnecting: Color,
    val statusReconnectingContainer: Color,
    val statusOnReconnectingContainer: Color,
    val priorityCritical: Color,
    val priorityCriticalContainer: Color,
    val priorityCriticalText: Color,
    val priorityHigh: Color,
    val priorityHighContainer: Color,
    val priorityHighText: Color,
    val priorityNormal: Color,
    val priorityNormalContainer: Color,
    val priorityNormalText: Color,
    val priorityLow: Color,
    val priorityLowContainer: Color,
    val priorityLowText: Color
)

private val LightGotifyColors = GotifyColors(
    statusConnected = Color(0xFF15803D),
    statusConnectedContainer = Color(0xFFE7F6EC),
    statusReconnecting = Color(0xFFB45309),
    statusReconnectingContainer = Color(0xFFFEF3C7),
    statusOnReconnectingContainer = Color(0xFF78350F),
    priorityCritical = Color(0xFFC62828),
    priorityCriticalContainer = Color(0xFFFDECEC),
    priorityCriticalText = Color(0xFF991B1B),
    priorityHigh = Color(0xFFD96B00),
    priorityHighContainer = Color(0xFFFFF3E0),
    priorityHighText = Color(0xFF9A4A00),
    priorityNormal = Color(0xFF1D63B8),
    priorityNormalContainer = Color(0xFFE8F1FC),
    priorityNormalText = Color(0xFF1D569E),
    priorityLow = Color(0xFF75808E),
    priorityLowContainer = Color(0xFFF1F3F6),
    priorityLowText = Color(0xFF4B5563)
)

private val DarkGotifyColors = GotifyColors(
    statusConnected = Color(0xFF4ADE80),
    statusConnectedContainer = Color(0xFF132E1E),
    statusReconnecting = Color(0xFFFBBF24),
    statusReconnectingContainer = Color(0xFF33240C),
    statusOnReconnectingContainer = Color(0xFFFDE68A),
    priorityCritical = Color(0xFFF87171),
    priorityCriticalContainer = Color(0xFF3B181A),
    priorityCriticalText = Color(0xFFFCA5A5),
    priorityHigh = Color(0xFFFB923C),
    priorityHighContainer = Color(0xFF38220D),
    priorityHighText = Color(0xFFFDBA74),
    priorityNormal = Color(0xFF60A5FA),
    priorityNormalContainer = Color(0xFF16273E),
    priorityNormalText = Color(0xFF93C5FD),
    priorityLow = Color(0xFF9CA3AF),
    priorityLowContainer = Color(0xFF252A32),
    priorityLowText = Color(0xFFD1D5DB)
)

/** 与应用图标主色（#2A6BB0）协调的静谧蓝灰默认配色，供 Android 12 以下或关闭动态取色时使用 */
private val FallbackLightColorScheme = lightColorScheme(
    primary = Color(0xFF2563A8),
    onPrimary = Color(0xFFFFFFFF),
    primaryContainer = Color(0xFFD8E7FB),
    onPrimaryContainer = Color(0xFF0A2B52),
    secondary = Color(0xFF4E5E73),
    onSecondary = Color(0xFFFFFFFF),
    secondaryContainer = Color(0xFFE3EAF3),
    onSecondaryContainer = Color(0xFF1A2838),
    background = Color(0xFFF8FAFC),
    onBackground = Color(0xFF14181F),
    surface = Color(0xFFF8FAFC),
    onSurface = Color(0xFF14181F),
    surfaceVariant = Color(0xFFE7ECF3),
    onSurfaceVariant = Color(0xFF4A5568),
    surfaceContainerLowest = Color(0xFFFFFFFF),
    surfaceContainerLow = Color(0xFFF1F5F9),
    surfaceContainer = Color(0xFFEBEEF5),
    surfaceContainerHigh = Color(0xFFE4E9F1),
    surfaceContainerHighest = Color(0xFFDCE2EC),
    outline = Color(0xFF7B8798),
    outlineVariant = Color(0xFFD6DDE6),
    error = Color(0xFFC62828),
    onError = Color(0xFFFFFFFF),
    errorContainer = Color(0xFFFDECEC),
    onErrorContainer = Color(0xFF6E1414)
)

private val FallbackDarkColorScheme = darkColorScheme(
    primary = Color(0xFF7BB5F8),
    onPrimary = Color(0xFF062547),
    primaryContainer = Color(0xFF183C66),
    onPrimaryContainer = Color(0xFFD8E7FB),
    secondary = Color(0xFFB5C4D8),
    onSecondary = Color(0xFF202F40),
    secondaryContainer = Color(0xFF2B3A4D),
    onSecondaryContainer = Color(0xFFDDE7F4),
    background = Color(0xFF101318),
    onBackground = Color(0xFFE8ECF2),
    surface = Color(0xFF101318),
    onSurface = Color(0xFFE8ECF2),
    surfaceVariant = Color(0xFF232934),
    onSurfaceVariant = Color(0xFFA0AEC0),
    surfaceContainerLowest = Color(0xFF0B0E12),
    surfaceContainerLow = Color(0xFF161B22),
    surfaceContainer = Color(0xFF1C222B),
    surfaceContainerHigh = Color(0xFF232A35),
    surfaceContainerHighest = Color(0xFF2C3442),
    outline = Color(0xFF6B778A),
    outlineVariant = Color(0xFF2E3644),
    error = Color(0xFFF87171),
    onError = Color(0xFF4F0E0E),
    errorContainer = Color(0xFF3F1719),
    onErrorContainer = Color(0xFFFECACA)
)

/** 面向中文与信息扫描优化的字阶与行高 */
private val GotifyTypography = Typography(
    headlineSmall = TextStyle(
        fontSize = 21.sp,
        lineHeight = 29.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.2).sp
    ),
    titleLarge = TextStyle(
        fontSize = 19.sp,
        lineHeight = 26.sp,
        fontWeight = FontWeight.SemiBold,
        letterSpacing = (-0.1).sp
    ),
    titleMedium = TextStyle(
        fontSize = 16.sp,
        lineHeight = 23.sp,
        fontWeight = FontWeight.Medium
    ),
    bodyLarge = TextStyle(
        fontSize = 15.5.sp,
        lineHeight = 25.sp,
        fontWeight = FontWeight.Normal
    ),
    bodyMedium = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Normal
    ),
    bodySmall = TextStyle(
        fontSize = 12.5.sp,
        lineHeight = 18.sp,
        fontWeight = FontWeight.Normal
    ),
    labelLarge = TextStyle(
        fontSize = 14.sp,
        lineHeight = 20.sp,
        fontWeight = FontWeight.Medium
    ),
    labelMedium = TextStyle(
        fontSize = 12.5.sp,
        lineHeight = 17.sp,
        fontWeight = FontWeight.Medium
    ),
    labelSmall = TextStyle(
        fontSize = 11.5.sp,
        lineHeight = 16.sp,
        fontWeight = FontWeight.Medium
    )
)

val LocalGotifyColors = staticCompositionLocalOf { LightGotifyColors }

object GotifyThemeTokens {
    val colors: GotifyColors
        @Composable get() = LocalGotifyColors.current
}

@Composable
fun GotifyTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    dynamicColor: Boolean = true,
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = when {
        // Android 12+ 跟随系统壁纸动态取色，保留原生 Material 3 质感
        dynamicColor && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> FallbackDarkColorScheme
        else -> FallbackLightColorScheme
    }
    val gotifyColors = if (darkTheme) DarkGotifyColors else LightGotifyColors

    // 同步系统状态栏与导航栏图标明暗，避免浅色模式下白色状态栏图标不可见
    val view = LocalView.current
    if (!view.isInEditMode) {
        SideEffect {
            val window = view.context.findActivity()?.window ?: return@SideEffect
            WindowCompat.getInsetsController(window, view).apply {
                isAppearanceLightStatusBars = !darkTheme
                isAppearanceLightNavigationBars = !darkTheme
            }
        }
    }

    CompositionLocalProvider(LocalGotifyColors provides gotifyColors) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = GotifyTypography,
            content = content
        )
    }
}

private tailrec fun Context.findActivity(): Activity? = when (this) {
    is Activity -> this
    is ContextWrapper -> baseContext.findActivity()
    else -> null
}

/** 优先级分档默认色（兼容保留），与 mac 版一致：>=8 红、4-7 橙、1-3 蓝、0 灰 */
val PriorityTier.color: Color
    get() = when (this) {
        PriorityTier.CRITICAL -> LightGotifyColors.priorityCritical
        PriorityTier.HIGH -> LightGotifyColors.priorityHigh
        PriorityTier.NORMAL -> LightGotifyColors.priorityNormal
        PriorityTier.LOW -> LightGotifyColors.priorityLow
    }

/** 随深浅色主题适配的优先级指示色 */
fun PriorityTier.accentColor(colors: GotifyColors): Color = when (this) {
    PriorityTier.CRITICAL -> colors.priorityCritical
    PriorityTier.HIGH -> colors.priorityHigh
    PriorityTier.NORMAL -> colors.priorityNormal
    PriorityTier.LOW -> colors.priorityLow
}

/** 优先级徽章底色 */
fun PriorityTier.containerColor(colors: GotifyColors): Color = when (this) {
    PriorityTier.CRITICAL -> colors.priorityCriticalContainer
    PriorityTier.HIGH -> colors.priorityHighContainer
    PriorityTier.NORMAL -> colors.priorityNormalContainer
    PriorityTier.LOW -> colors.priorityLowContainer
}

/** 优先级徽章前景色 */
fun PriorityTier.textColor(colors: GotifyColors): Color = when (this) {
    PriorityTier.CRITICAL -> colors.priorityCriticalText
    PriorityTier.HIGH -> colors.priorityHighText
    PriorityTier.NORMAL -> colors.priorityNormalText
    PriorityTier.LOW -> colors.priorityLowText
}
