package com.lin.gotify.ui

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.dynamicDarkColorScheme
import androidx.compose.material3.dynamicLightColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import android.os.Build
import com.lin.gotify.model.PriorityTier

@Composable
fun GotifyTheme(
    darkTheme: Boolean = isSystemInDarkTheme(),
    content: @Composable () -> Unit
) {
    val context = LocalContext.current
    val colorScheme = when {
        // Android 12+ 跟随系统取色，省掉自定义配色的维护
        Build.VERSION.SDK_INT >= Build.VERSION_CODES.S ->
            if (darkTheme) dynamicDarkColorScheme(context) else dynamicLightColorScheme(context)
        darkTheme -> darkColorScheme()
        else -> lightColorScheme()
    }
    MaterialTheme(colorScheme = colorScheme, content = content)
}

/** 优先级分档配色，与 mac 版一致：>=8 红、4-7 橙、1-3 蓝、0 灰 */
val PriorityTier.color: Color
    get() = when (this) {
        PriorityTier.CRITICAL -> Color(0xFFD32F2F)
        PriorityTier.HIGH -> Color(0xFFF57C00)
        PriorityTier.NORMAL -> Color(0xFF1976D2)
        PriorityTier.LOW -> Color(0xFF9E9E9E)
    }
