package com.zx.downloader.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Palet kaca untuk mode gelap / terang. */
@Immutable
data class GlassColors(
    val dark: Boolean,
    val base: List<Color>,
    val blobs: List<Color>,
    val fillTop: Color,
    val fillBottom: Color,
    val edge: List<Color>,
    val text: Color,
    val subtext: Color,
    val accent: Color,
    val accent2: Color,
    val danger: Color,
) {
    val accentBrush get() = Brush.horizontalGradient(listOf(accent, accent2))
}

val DarkGlass = GlassColors(
    dark = true,
    base = listOf(Color(0xFF0A0A1F), Color(0xFF17113D), Color(0xFF0B2236)),
    blobs = listOf(Color(0xFF7C4DFF), Color(0xFF00C2FF), Color(0xFFFF4FA3)),
    fillTop = Color.White.copy(alpha = 0.15f),
    fillBottom = Color.White.copy(alpha = 0.05f),
    edge = listOf(Color.White.copy(alpha = 0.55f), Color.White.copy(alpha = 0.06f), Color.White.copy(alpha = 0.28f)),
    text = Color.White,
    subtext = Color.White.copy(alpha = 0.66f),
    accent = Color(0xFF8E7BFF),
    accent2 = Color(0xFF39D3FF),
    danger = Color(0xFFFF6B8B),
)

val LightGlass = GlassColors(
    dark = false,
    base = listOf(Color(0xFFEDEBFF), Color(0xFFF7EEFF), Color(0xFFE3F5FF)),
    blobs = listOf(Color(0xFF9A7BFF), Color(0xFF4CC9FF), Color(0xFFFF8FC6)),
    fillTop = Color.White.copy(alpha = 0.78f),
    fillBottom = Color.White.copy(alpha = 0.46f),
    edge = listOf(Color.White, Color(0x335B3CF5), Color.White.copy(alpha = 0.85f)),
    text = Color(0xFF15132B),
    subtext = Color(0xFF15132B).copy(alpha = 0.6f),
    accent = Color(0xFF5B3CF5),
    accent2 = Color(0xFF0AA5E6),
    danger = Color(0xFFD7264F),
)

val LocalGlass = staticCompositionLocalOf { DarkGlass }

val GlassShape = RoundedCornerShape(24.dp)

/** Permukaan kaca: isi transparan bergradasi, tepi berkilau, dan pantulan cahaya di bagian atas. */
fun Modifier.glass(shape: Shape = GlassShape, selected: Boolean = false): Modifier = composed {
    val g = LocalGlass.current
    val sel = if (selected) g.accent.copy(alpha = if (g.dark) 0.22f else 0.14f) else Color.Transparent
    this
        .clip(shape)
        .background(Brush.verticalGradient(listOf(g.fillTop, g.fillBottom)))
        .background(sel)
        .drawWithContent {
            // kilau lembut di bagian atas
            drawRect(
                Brush.verticalGradient(
                    0f to Color.White.copy(alpha = if (g.dark) 0.10f else 0.35f),
                    0.45f to Color.Transparent,
                ),
            )
            drawContent()
        }
        .border(
            width = if (selected) 1.5.dp else 1.dp,
            brush = if (selected) Brush.linearGradient(listOf(g.accent, g.accent2))
            else Brush.linearGradient(g.edge, start = Offset.Zero, end = Offset.Infinite),
            shape = shape,
        )
}

/** Latar gradasi dengan "gumpalan" warna yang bergerak pelan, di belakang semua kaca. */
@Composable
fun LiquidBackground(modifier: Modifier = Modifier, content: @Composable androidx.compose.foundation.layout.BoxScope.() -> Unit) {
    val g = LocalGlass.current
    val t = rememberInfiniteTransition(label = "bg")
    val a by t.animateFloat(0f, 1f, infiniteRepeatable(tween(18000, easing = LinearEasing), RepeatMode.Reverse), label = "a")
    val b by t.animateFloat(0f, 1f, infiniteRepeatable(tween(23000, easing = LinearEasing), RepeatMode.Reverse), label = "b")
    Box(
        modifier
            .fillMaxSize()
            .drawBehind {
                drawRect(Brush.linearGradient(g.base, start = Offset.Zero, end = Offset(size.width, size.height)))
                val w = size.width
                val h = size.height
                val r = maxOf(w, h) * 0.55f
                val alpha = if (g.dark) 0.55f else 0.45f
                fun blob(c: Color, x: Float, y: Float, radius: Float) = drawCircle(
                    Brush.radialGradient(listOf(c.copy(alpha = alpha), Color.Transparent), center = Offset(x, y), radius = radius),
                    radius = radius,
                    center = Offset(x, y),
                )
                blob(g.blobs[0], w * (0.1f + 0.5f * a), h * (0.12f + 0.15f * b), r)
                blob(g.blobs[1], w * (0.95f - 0.4f * b), h * (0.45f + 0.2f * a), r * 0.9f)
                blob(g.blobs[2], w * (0.2f + 0.3f * b), h * (0.9f - 0.15f * a), r * 0.85f)
            },
    ) { content() }
}

// ------------------------------------------------------------------ Komponen

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    selected: Boolean = false,
    onClick: (() -> Unit)? = null,
    padding: Dp = 16.dp,
    content: @Composable ColumnScope.() -> Unit,
) {
    Column(
        modifier
            .fillMaxWidth()
            .glass(GlassShape, selected)
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(padding),
        content = content,
    )
}

@Composable
fun ScreenHeader(title: String, subtitle: String) {
    val g = LocalGlass.current
    Column(Modifier.padding(top = 8.dp, bottom = 4.dp)) {
        Text(title, color = g.text, fontSize = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.5).sp)
        Text(subtitle, color = g.subtext, style = MaterialTheme.typography.bodyMedium)
    }
}

@Composable
fun SectionTitle(text: String, modifier: Modifier = Modifier, trailing: @Composable RowScope.() -> Unit = {}) {
    val g = LocalGlass.current
    Row(modifier.fillMaxWidth().padding(top = 6.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(text, color = g.text, fontWeight = FontWeight.SemiBold, fontSize = 17.sp, modifier = Modifier.weight(1f))
        trailing()
    }
}

/** Tombol utama bergradasi dengan kilau kaca. */
@Composable
fun PrimaryButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
) {
    val g = LocalGlass.current
    val shape = RoundedCornerShape(18.dp)
    Box(
        modifier
            .fillMaxWidth()
            .height(54.dp)
            .alpha(if (enabled) 1f else 0.45f)
            .clip(shape)
            .background(g.accentBrush)
            .drawWithContent {
                drawRect(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.32f), 0.5f to Color.Transparent))
                drawContent()
            }
            .border(1.dp, Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.6f), Color.White.copy(alpha = 0.1f))), shape)
            .clickable(enabled = enabled, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(horizontal = 16.dp)) {
            if (icon != null) {
                Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
                Spacer(Modifier.width(10.dp))
            }
            Text(text, color = Color.White, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Tombol sekunder berbentuk kaca. */
@Composable
fun GlassButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    height: Dp = 48.dp,
) {
    val g = LocalGlass.current
    Row(
        modifier
            .height(height)
            .glass(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick)
            .padding(horizontal = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = g.text, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = g.text, fontWeight = FontWeight.Medium)
    }
}

@Composable
fun GlassIconButton(icon: ImageVector, description: String, onClick: () -> Unit, tint: Color? = null) {
    val g = LocalGlass.current
    Box(
        Modifier
            .size(40.dp)
            .glass(CircleShape)
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, description, tint = tint ?: g.text, modifier = Modifier.size(20.dp))
    }
}

/** Ikon di dalam gelembung bergradasi. */
@Composable
fun IconBubble(icon: ImageVector, size: Dp = 44.dp) {
    val g = LocalGlass.current
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(size * 0.32f))
            .background(Brush.linearGradient(listOf(g.accent.copy(alpha = 0.85f), g.accent2.copy(alpha = 0.85f))))
            .border(1.dp, Color.White.copy(alpha = 0.35f), RoundedCornerShape(size * 0.32f)),
        contentAlignment = Alignment.Center,
    ) {
        Icon(icon, null, tint = Color.White, modifier = Modifier.size(size * 0.5f))
    }
}

/** Label kecil berbentuk kapsul. */
@Composable
fun Pill(text: String, modifier: Modifier = Modifier) {
    val g = LocalGlass.current
    Text(
        text,
        color = g.text,
        fontSize = 12.sp,
        fontWeight = FontWeight.Medium,
        modifier = modifier
            .glass(CircleShape)
            .padding(horizontal = 10.dp, vertical = 3.dp),
    )
}

/** Pilihan dengan tanda centang bulat (pengganti radio button). */
@Composable
fun SelectRow(title: String, subtitle: String?, selected: Boolean, onClick: () -> Unit) {
    val g = LocalGlass.current
    Row(
        Modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(18.dp), selected)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, color = g.text, fontWeight = FontWeight.SemiBold)
            if (!subtitle.isNullOrEmpty()) Text(subtitle, color = g.subtext, fontSize = 13.sp)
        }
        Box(
            Modifier
                .size(24.dp)
                .clip(CircleShape)
                .then(
                    if (selected) Modifier.background(g.accentBrush)
                    else Modifier.border(1.5.dp, g.subtext.copy(alpha = 0.5f), CircleShape)
                ),
            contentAlignment = Alignment.Center,
        ) {
            if (selected) Icon(Icons.Default.Check, null, tint = Color.White, modifier = Modifier.size(16.dp))
        }
    }
}

/** Kontrol segmen kaca dengan indikator yang bergeser. */
@Composable
fun GlassSegmented(options: List<Pair<String, ImageVector>>, selected: Int, onSelect: (Int) -> Unit) {
    val g = LocalGlass.current
    BoxWithConstraints(
        Modifier
            .fillMaxWidth()
            .height(48.dp)
            .glass(RoundedCornerShape(16.dp))
            .padding(4.dp),
    ) {
        val segW = maxWidth / options.size
        val x by animateDpAsState(segW * selected, spring(dampingRatio = 0.75f, stiffness = 500f), label = "seg")
        Box(
            Modifier
                .offset(x = x)
                .width(segW)
                .fillMaxHeight()
                .clip(RoundedCornerShape(12.dp))
                .background(g.accentBrush)
                .drawWithContent {
                    drawRect(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.3f), 0.6f to Color.Transparent))
                    drawContent()
                },
        )
        Row(Modifier.fillMaxSize()) {
            options.forEachIndexed { i, (label, icon) ->
                val color by animateColorAsState(if (i == selected) Color.White else g.text, label = "segc")
                Row(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(12.dp))
                        .clickable { onSelect(i) },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(icon, null, tint = color, modifier = Modifier.size(18.dp))
                    Spacer(Modifier.width(6.dp))
                    Text(label, color = color, fontWeight = FontWeight.SemiBold, fontSize = 14.sp)
                }
            }
        }
    }
}

/** Bilah progres kaca. [progress] null = tidak diketahui (animasi berjalan). */
@Composable
fun GlassProgress(progress: Float?, modifier: Modifier = Modifier) {
    val g = LocalGlass.current
    val track = if (g.dark) Color.White.copy(alpha = 0.12f) else Color.Black.copy(alpha = 0.07f)
    val shape = CircleShape
    if (progress != null) {
        Box(modifier.fillMaxWidth().height(6.dp).clip(shape).background(track)) {
            Box(
                Modifier
                    .fillMaxWidth(progress.coerceIn(0f, 1f))
                    .fillMaxHeight()
                    .clip(shape)
                    .background(g.accentBrush),
            )
        }
    } else {
        val t = rememberInfiniteTransition(label = "ind")
        val p by t.animateFloat(
            -0.4f, 1f,
            infiniteRepeatable(tween(1300, easing = FastOutSlowInEasing)),
            label = "p",
        )
        Box(
            modifier.fillMaxWidth().height(6.dp).clip(shape).background(track)
                .drawBehind {
                    val w = size.width * 0.4f
                    val start = size.width * p
                    drawRoundRect(
                        brush = Brush.horizontalGradient(listOf(g.accent, g.accent2), startX = start, endX = start + w),
                        topLeft = Offset(start, 0f),
                        size = androidx.compose.ui.geometry.Size(w, size.height),
                        cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2),
                    )
                },
        )
    }
}

/** Pesan info / galat berbentuk kaca. */
@Composable
fun GlassBanner(text: String, error: Boolean = false, loading: Boolean = false) {
    val g = LocalGlass.current
    Row(
        Modifier
            .fillMaxWidth()
            .glass(RoundedCornerShape(18.dp))
            .background(if (error) g.danger.copy(alpha = 0.14f) else Color.Transparent)
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        when {
            loading -> CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp, color = g.accent)
            error -> Icon(Icons.Default.Warning, null, tint = g.danger)
        }
        if (loading || error) Spacer(Modifier.width(12.dp))
        Text(text, color = if (error) g.danger else g.text, style = MaterialTheme.typography.bodyMedium)
    }
}

data class NavItem(val label: String, val icon: ImageVector)

/** Menu bawah: kapsul kaca melayang dengan gelembung pilihan yang bergeser. */
@Composable
fun GlassNavBar(items: List<NavItem>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val g = LocalGlass.current
    BoxWithConstraints(
        modifier
            .fillMaxWidth()
            .height(68.dp)
            .glass(RoundedCornerShape(34.dp))
            .padding(6.dp),
    ) {
        val itemW = maxWidth / items.size
        val x by animateDpAsState(itemW * selected, spring(dampingRatio = 0.7f, stiffness = 400f), label = "nav")
        Box(
            Modifier
                .offset(x = x)
                .width(itemW)
                .fillMaxHeight()
                .clip(RoundedCornerShape(28.dp))
                .background(Brush.linearGradient(listOf(g.accent.copy(alpha = 0.9f), g.accent2.copy(alpha = 0.9f))))
                .drawWithContent {
                    drawRect(Brush.verticalGradient(0f to Color.White.copy(alpha = 0.35f), 0.55f to Color.Transparent))
                    drawContent()
                }
                .border(1.dp, Color.White.copy(alpha = 0.4f), RoundedCornerShape(28.dp)),
        )
        Row(Modifier.fillMaxSize()) {
            items.forEachIndexed { i, item ->
                val active = i == selected
                val color by animateColorAsState(if (active) Color.White else g.subtext, label = "navc")
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(28.dp))
                        .clickable(
                            interactionSource = remember { MutableInteractionSource() },
                            indication = ripple(bounded = true),
                        ) { onSelect(i) },
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Icon(item.icon, item.label, tint = color, modifier = Modifier.size(22.dp))
                    Text(item.label, color = color, fontSize = 11.sp, fontWeight = if (active) FontWeight.SemiBold else FontWeight.Normal, maxLines = 1)
                }
            }
        }
    }
}
