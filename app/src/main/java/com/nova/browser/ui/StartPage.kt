package com.nova.browser

import android.content.*
import android.webkit.*
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.grid.*
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.*
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowForward
import androidx.compose.material.icons.filled.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.animation.core.tween
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll

private class Site(val name: String, val host: String, val url: String, val glyph: String, val color: Long, val icon: ImageVector?)

/** عنوان وضع الذكاء الاصطناعي (AI Mode) في بحث جوجل. */
const val AI_MODE_URL = "https://www.google.com/search?udm=50"

@Composable
private fun SiteTile(st: Site, modifier: Modifier, onClick: () -> Unit) {
    val cs = MaterialTheme.colorScheme
    val src = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    Surface(onClick = onClick, interactionSource = src, shape = RoundedCornerShape(20.dp), color = cs.surfaceContainer, modifier = modifier.pressScale(src, 0.95f)) {
        Column(Modifier.fillMaxWidth().padding(vertical = 14.dp, horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
            IconCircle {
                if (st.icon != null) Icon(st.icon, null, Modifier.size(22.dp), tint = cs.onSurface)
                else Text(st.glyph, fontSize = 14.sp, fontWeight = FontWeight.Bold, color = cs.onSurface)
            }
            Spacer(Modifier.height(8.dp))
            Text(st.name, style = MaterialTheme.typography.labelLarge, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

@Composable
fun StartPage(
    tabsCount: Int, activeDl: Int, onSearchClick: () -> Unit, onAi: () -> Unit, onOpen: (String) -> Unit,
    onTabs: () -> Unit, onDownloads: () -> Unit
) {
    val cs = MaterialTheme.colorScheme
    var shown by remember { mutableStateOf(false) }
    LaunchedEffect(Unit) { shown = true }
    // حركة دخول واحدة تُنفَّذ في طبقة الرسم (بدون إعادة تركيب) لمنع التقطيع
    val appear by animateFloatAsState(if (shown) 1f else 0f, tween(Adaptive.ms(280)), label = "appear")
    // ظهور متتابع للأقسام (يعمل في طبقة الرسم فقط، ويمرّ عبر Adaptive.ms فيتوقف عند السخونة)
    val a2 by animateFloatAsState(if (shown) 1f else 0f, tween(Adaptive.ms(340), Adaptive.ms(80)), label = "appear2")
    val a3 by animateFloatAsState(if (shown) 1f else 0f, tween(Adaptive.ms(340), Adaptive.ms(160)), label = "appear3")
    val a4 by animateFloatAsState(if (shown) 1f else 0f, tween(Adaptive.ms(340), Adaptive.ms(240)), label = "appear4")
    val aiSrc = remember { androidx.compose.foundation.interaction.MutableInteractionSource() }
    val hour = remember { java.util.Calendar.getInstance().get(java.util.Calendar.HOUR_OF_DAY) }
    val greet = when { hour < 5 -> L("ليلة هادئة"); hour < 12 -> L("صباح الخير"); hour < 18 -> L("طاب يومك"); else -> L("مساء الخير") }
    val date = remember { java.text.SimpleDateFormat(L("EEEE، d MMMM"), java.util.Locale.forLanguageTag(I18n.code())).format(java.util.Date()) }
    val sites = remember {
        listOf(
            Site(L("الخرائط"), "maps.google.com", "https://maps.google.com", "", 0xFF34A853, Icons.Default.Place),
            Site(L("ترجمة جوجل"), "translate.google.com", "https://translate.google.com", "文A", 0xFF4285F4, null),
            Site("YouTube", "youtube.com", "https://m.youtube.com", "", 0xFFFF4D4D, Icons.Default.PlayArrow),
            Site("Gmail", "mail.google.com", "https://mail.google.com", "", 0xFFEA4335, Icons.Default.Email),
            Site("Wikipedia", "wikipedia.org", "https://www.wikipedia.org", "W", 0xFF8A8F9E, null),
            Site("GitHub", "github.com", "https://github.com", "</>", 0xFFA78BFA, null)
        )
    }
    val latest = Downloader.tasks.firstOrNull()
    val dlSub = when {
        activeDl > 0 -> ("" + activeDl + L(" قيد التنزيل"))
        latest != null -> latest.name
        else -> L("لا توجد تنزيلات بعد")
    }

    Column(
        Modifier.fillMaxSize().graphicsLayer { alpha = appear; translationY = (1f - appear) * 36f }
            .verticalScroll(rememberScrollState()).padding(horizontal = 16.dp).padding(top = 12.dp, bottom = 24.dp)
    ) {
        // أعلى الصفحة: شريط البحث + زر التبويبات
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Surface(onClick = onSearchClick, shape = CircleShape, color = cs.surfaceContainerHigh, modifier = Modifier.weight(1f).height(52.dp)) {
                Row(Modifier.padding(horizontal = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                    Icon(Icons.Default.Search, null, tint = cs.onSurfaceVariant)
                    Spacer(Modifier.width(12.dp))
                    Text(L("ابحث في الويب أو اكتب رابطاً"), style = MaterialTheme.typography.bodyLarge, color = cs.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Spacer(Modifier.width(8.dp))
            RoundBtn(onClick = onTabs) {
                Box(Modifier.size(22.dp).border(2.dp, cs.onSurface, RoundedCornerShape(6.dp)), contentAlignment = Alignment.Center) {
                    Text("$tabsCount", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
            }
        }
        Spacer(Modifier.height(24.dp))
        Column(Modifier.padding(horizontal = 8.dp)) {
            Text(greet, style = MaterialTheme.typography.headlineMedium)
            Text(date, style = MaterialTheme.typography.bodyMedium, color = cs.onSurfaceVariant)
        }
        Spacer(Modifier.height(18.dp))

        // وضع الذكاء الاصطناعي: بطاقة هادئة بألوان التطبيق فقط (لمسة التمييز tertiary)
        Surface(
            onClick = onAi, interactionSource = aiSrc, shape = RoundedCornerShape(28.dp), color = androidx.compose.ui.graphics.Color.Transparent,
            contentColor = cs.onTertiary,
            modifier = Modifier.fillMaxWidth().graphicsLayer { alpha = a2; translationY = (1f - a2) * 28f }.pressScale(aiSrc, 0.98f)
                .clip(RoundedCornerShape(28.dp))
                .background(androidx.compose.ui.graphics.Brush.linearGradient(listOf(cs.tertiary, androidx.compose.ui.graphics.lerp(cs.tertiary, cs.primaryContainer, 0.35f))))
        ) {
            Row(Modifier.padding(horizontal = 18.dp, vertical = 18.dp), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(44.dp).clip(CircleShape).background(cs.onTertiary.copy(alpha = 0.18f)), contentAlignment = Alignment.Center) {
                    Text("✦", color = cs.onTertiary, fontSize = 20.sp)
                }
                Spacer(Modifier.width(14.dp))
                Column(Modifier.weight(1f)) {
                    Text(L("وضع الذكاء الاصطناعي"), style = MaterialTheme.typography.labelMedium, color = cs.onTertiary.copy(alpha = 0.8f))
                    Text(L("اسأل Google أي شيء"), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold, color = cs.onTertiary)
                    Text(L("اطرح سؤالك كاملاً واحصل على إجابة مفصّلة"), style = MaterialTheme.typography.bodySmall, color = cs.onTertiary.copy(alpha = 0.8f), maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Spacer(Modifier.width(10.dp))
                Icon(Icons.AutoMirrored.Filled.ArrowForward, null, tint = cs.onTertiary)
            }
        }

        Spacer(Modifier.height(22.dp))
        Text(L("وصول سريع"), style = MaterialTheme.typography.labelLarge, color = cs.onSurfaceVariant, modifier = Modifier.padding(start = 8.dp, bottom = 8.dp).graphicsLayer { alpha = a3 })
        Column(Modifier.graphicsLayer { alpha = a3; translationY = (1f - a3) * 28f }, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            sites.chunked(3).forEach { row ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    row.forEach { st -> SiteTile(st, Modifier.weight(1f)) { onOpen(st.url) } }
                    repeat(3 - row.size) { Spacer(Modifier.weight(1f)) }
                }
            }
        }

        Spacer(Modifier.height(18.dp))
        Column(Modifier.graphicsLayer { alpha = a4; translationY = (1f - a4) * 28f }, verticalArrangement = Arrangement.spacedBy(3.dp)) {
            ListRow(groupShape(0, 2), L("التنزيلات"), dlSub, onDownloads) { IconCircle { Icon(Icons.Default.KeyboardArrowDown, null) } }
            ListRow(groupShape(1, 2), L("التبويبات"), ("" + tabsCount + L(" مفتوحة")), onTabs) { IconCircle { Icon(Icons.Default.Menu, null) } }
        }
    }
}
