package com.nova.browser

import android.content.*
import android.os.Build
import android.webkit.*
import androidx.activity.ComponentActivity
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.text.*
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.graphics.Color
import androidx.activity.SystemBarStyle
import androidx.compose.ui.unit.dp

// هوية Nova: حبر ليلي هادئ + بنفسجي نيلي كلون تمييز وحيد. أسطح مسطّحة (بلا ظلال ولا ضبابية) فتبقى سلسة على الأجهزة الضعيفة.
private val LightColors = lightColorScheme(
    primary = Color(0xFF12141C), onPrimary = Color(0xFFF5F6FA),
    primaryContainer = Color(0xFFE3E1FF), onPrimaryContainer = Color(0xFF1B1550),
    secondary = Color(0xFF3A3F4F), onSecondary = Color(0xFFF5F6FA),
    secondaryContainer = Color(0xFFE4E6EF), onSecondaryContainer = Color(0xFF12141C),
    tertiary = Color(0xFF5B4DF0), onTertiary = Color.White,
    background = Color(0xFFF5F6FA), onBackground = Color(0xFF12141C),
    surface = Color(0xFFF5F6FA), onSurface = Color(0xFF12141C), onSurfaceVariant = Color(0xFF626878),
    outline = Color(0xFFA3A8B8), outlineVariant = Color(0xFFDDE0EA),
    surfaceContainer = Color(0xFFECEEF4), surfaceContainerHigh = Color(0xFFE4E7EF), surfaceContainerHighest = Color(0xFFD9DDE8)
)
private val DarkColors = darkColorScheme(
    primary = Color(0xFFF2F3F8), onPrimary = Color(0xFF0E1016),
    primaryContainer = Color(0xFF2A2766), onPrimaryContainer = Color(0xFFD9D5FF),
    secondary = Color(0xFFA7ACBD), onSecondary = Color(0xFF0E1016),
    secondaryContainer = Color(0xFF2A2F3C), onSecondaryContainer = Color(0xFFF2F3F8),
    tertiary = Color(0xFFA29BFF), onTertiary = Color(0xFF15103F),
    background = Color(0xFF0E1016), onBackground = Color(0xFFF2F3F8),
    surface = Color(0xFF0E1016), onSurface = Color(0xFFF2F3F8), onSurfaceVariant = Color(0xFFA7ACBD),
    outline = Color(0xFF6B7185), outlineVariant = Color(0xFF2A2E3A),
    surfaceContainer = Color(0xFF171A23), surfaceContainerHigh = Color(0xFF1F232E), surfaceContainerHighest = Color(0xFF2A2F3C)
)
// خط النظام الافتراضي (Roboto/Noto) بدل Serif: أوضح على الشاشات الصغيرة والقديمة، وأخف في التحميل
private val Base = Typography()
private val NovaTypography = Typography(
    headlineMedium = Base.headlineMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
    headlineSmall = Base.headlineSmall.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.Bold),
    titleLarge = Base.titleLarge.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
    titleMedium = Base.titleMedium.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold),
    labelLarge = Base.labelLarge.copy(fontWeight = androidx.compose.ui.text.font.FontWeight.SemiBold)
)
private val NovaShapes = androidx.compose.material3.Shapes(
    extraSmall = androidx.compose.foundation.shape.RoundedCornerShape(8.dp),
    small = androidx.compose.foundation.shape.RoundedCornerShape(12.dp),
    medium = androidx.compose.foundation.shape.RoundedCornerShape(18.dp),
    large = androidx.compose.foundation.shape.RoundedCornerShape(24.dp),
    extraLarge = androidx.compose.foundation.shape.RoundedCornerShape(32.dp)
)

/** سمة التطبيق المشتركة بين نافذة المتصفح ونافذة اللوحات (ألوان، خط، اتجاه RTL/LTR، ألوان أشرطة النظام). */
@Composable
fun NovaTheme(activity: ComponentActivity, content: @Composable () -> Unit) {
    val dark = when (Prefs.theme) { 1 -> false; 2 -> true; else -> isSystemInDarkTheme() }
    SideEffect {
        activity.enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { dark },
            // قبل أندرويد 8 لا توجد أيقونات تنقّل داكنة: شريط أسود ثابت يضمن ظهور الأزرار على أي خلفية
            navigationBarStyle = if (android.os.Build.VERSION.SDK_INT < 26) SystemBarStyle.dark(android.graphics.Color.BLACK)
                else SystemBarStyle.auto(android.graphics.Color.TRANSPARENT, android.graphics.Color.TRANSPARENT) { dark }
        )
    }
    MaterialTheme(colorScheme = if (dark) DarkColors else LightColors, typography = NovaTypography, shapes = NovaShapes) {
        // اتجاه الواجهة يتبع لغة التطبيق (العربية RTL، الإنجليزية LTR)
        CompositionLocalProvider(androidx.compose.ui.platform.LocalLayoutDirection provides
            if (I18n.isEnglish()) androidx.compose.ui.unit.LayoutDirection.Ltr else androidx.compose.ui.unit.LayoutDirection.Rtl) {
            content()
        }
    }
}
