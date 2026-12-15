package app.leafreader

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

/**
 * HYPER-BENTO 2026 Avant-Garde Design System for LeafReader.
 * Supports 3 live-switchable flagship skins ("acid", "flame", "prism") across OLED Dark & Neo-Pop Light.
 */
internal enum class HyperSkin(
    val id: String,
    val label: String,
    val accentDark: Color,
    val accentDarkFg: Color,
    val secDark: Color,
    val accentLight: Color,
    val accentLightFg: Color,
    val popLight: Color,
    val popLightFg: Color,
    val heroStart: Color,
    val heroMid: Color,
    val heroEnd: Color
) {
    ACID(
        id = "acid",
        label = "⚡ 酸性电光",
        accentDark = Color(0xFFD4FF00),
        accentDarkFg = Color(0xFF05060A),
        secDark = Color(0xFFFF2E93),
        accentLight = Color(0xFF090B10),
        accentLightFg = Color(0xFFD4FF00),
        popLight = Color(0xFFD4FF00),
        popLightFg = Color(0xFF05060A),
        heroStart = Color(0xFF0D1117),
        heroMid = Color(0xFF19132B),
        heroEnd = Color(0xFF091E1A)
    ),
    FLAME(
        id = "flame",
        label = "🔥 机能烈焰",
        accentDark = Color(0xFFFF3B1D),
        accentDarkFg = Color(0xFFFFFFFF),
        secDark = Color(0xFF0055FF),
        accentLight = Color(0xFFFF3B1D),
        accentLightFg = Color(0xFFFFFFFF),
        popLight = Color(0xFFFF3B1D),
        popLightFg = Color(0xFFFFFFFF),
        heroStart = Color(0xFF140B0A),
        heroMid = Color(0xFF24100E),
        heroEnd = Color(0xFF0D1326)
    ),
    PRISM(
        id = "prism",
        label = "💎 赛博棱镜",
        accentDark = Color(0xFF00F5D4),
        accentDarkFg = Color(0xFF041210),
        secDark = Color(0xFF9D4EDD),
        accentLight = Color(0xFF5B21B6),
        accentLightFg = Color(0xFFFFFFFF),
        popLight = Color(0xFF00F5D4),
        popLightFg = Color(0xFF041210),
        heroStart = Color(0xFF08151C),
        heroMid = Color(0xFF1B1035),
        heroEnd = Color(0xFF071F24)
    );

    companion object {
        fun fromId(id: String?): HyperSkin = entries.firstOrNull { it.id == id } ?: ACID
    }
}

internal val LocalHyperSkin = staticCompositionLocalOf { HyperSkin.ACID }

internal data class GlassColors(
    val dark: Boolean,
    val skin: HyperSkin,
    val ink: Color,
    val muted: Color,
    val accent: Color,
    val accentSecondary: Color,
    val onAccent: Color,
    val heroAccent: Color,
    val heroAccentFg: Color,
    val canvas: Color,
    val card: Color,
    val cardElevated: Color,
    val jade: Color,
    val coral: Color,
    val dockBg: Color,
    val dockActiveBg: Color,
    val dockActiveFg: Color
)

@Composable internal fun glassColors(): GlassColors {
    val dark = MaterialTheme.colorScheme.surface.luminance() < .35f
    val sk = LocalHyperSkin.current
    return if (dark) GlassColors(
        dark = true,
        skin = sk,
        ink = Color(0xFFF7F8FA),
        muted = Color(0xFF8C93A4),
        accent = sk.accentDark,
        accentSecondary = sk.secDark,
        onAccent = sk.accentDarkFg,
        heroAccent = sk.accentDark,
        heroAccentFg = sk.accentDarkFg,
        canvas = Color(0xFF05060A),
        card = Color(0xFF0F111A),
        cardElevated = Color(0xFF171A27),
        jade = Color(0xFF00E599),
        coral = Color(0xFFFF2E6C),
        dockBg = Color(0xF00A0C12),
        dockActiveBg = sk.accentDark,
        dockActiveFg = sk.accentDarkFg
    ) else GlassColors(
        dark = false,
        skin = sk,
        ink = Color(0xFF090B10),
        muted = Color(0xFF5A6070),
        accent = sk.popLight,
        accentSecondary = sk.secDark,
        onAccent = sk.popLightFg,
        heroAccent = sk.accentDark,
        heroAccentFg = sk.accentDarkFg,
        canvas = Color(0xFFF2F1EC),
        card = Color(0xFFFFFFFF),
        cardElevated = Color(0xFFEAE8E1),
        jade = Color(0xFF00A870),
        coral = Color(0xFFFF2442),
        dockBg = Color(0xF2090B10),
        dockActiveBg = sk.popLight,
        dockActiveFg = sk.popLightFg
    )
}

internal val HomeInk: Color @Composable get() = glassColors().ink
internal val HomeMuted: Color @Composable get() = glassColors().muted
internal val HomeCanvas: Color @Composable get() = glassColors().canvas
internal val HomeCard: Color @Composable get() = glassColors().card
internal val HomeAccent: Color @Composable get() = glassColors().accent
internal val HomeJade: Color @Composable get() = glassColors().jade
internal val HomeLine: Color @Composable get() = glassColors().ink.copy(alpha = if (glassColors().dark) .11f else .10f)

internal fun heroGradient(c: GlassColors) = Brush.linearGradient(
    listOf(c.skin.heroStart, c.skin.heroMid, c.skin.heroEnd)
)

internal fun brandGradient(c: GlassColors) = Brush.linearGradient(
    listOf(c.accent, c.accentSecondary)
)

internal fun glassBrush(c: GlassColors) = Brush.linearGradient(
    if (c.dark) listOf(Color(0xF5141724), Color(0xF00D0F18), Color(0xEB090A10))
    else listOf(Color(0xFAFFFFFF), Color(0xF7F8F7F3), Color(0xF2EFECE4))
)

/** Draws Nothing-OS inspired subtle cyber dot-matrix grid onto dark pods & hero cards. */
internal fun Modifier.dotMatrix(dotColor: Color = Color.White.copy(alpha = 0.085f), spacingDp: Dp = 12.dp): Modifier =
    drawBehind {
        val step = spacingDp.toPx().coerceAtLeast(6f)
        val r = 1.dp.toPx()
        var y = step / 2f
        while (y < size.height) {
            var x = step / 2f
            while (x < size.width) {
                drawCircle(dotColor, radius = r, center = Offset(x, y))
                x += step
            }
            y += step
        }
    }

internal fun Modifier.softGlass(shape: Shape, c: GlassColors, paintBackground: Boolean = true): Modifier =
    shadow(
        elevation = 26.dp,
        shape = shape,
        clip = false,
        ambientColor = Color.Black.copy(alpha = if (c.dark) .55f else .16f),
        spotColor = c.heroAccent.copy(alpha = if (c.dark) .28f else .18f)
    )
        .clip(shape)
        .then(if (paintBackground) Modifier.background(glassBrush(c)) else Modifier)
        .border(
            1.25.dp,
            Brush.linearGradient(
                listOf(
                    c.heroAccent.copy(alpha = if (c.dark) .45f else .30f),
                    c.ink.copy(alpha = if (c.dark) .14f else .10f),
                    c.accentSecondary.copy(alpha = if (c.dark) .32f else .18f)
                )
            ),
            shape
        )

internal fun Modifier.editorialCard(c: GlassColors, corner: Dp = 24.dp): Modifier {
    val shape = RoundedCornerShape(corner)
    return shadow(
        elevation = if (c.dark) 8.dp else 5.dp,
        shape = shape,
        clip = false,
        ambientColor = Color.Black.copy(alpha = if (c.dark) .36f else .06f),
        spotColor = Color.Black.copy(alpha = if (c.dark) .36f else .08f)
    )
        .clip(shape)
        .background(c.card)
        .border(
            width = 1.2.dp,
            color = if (c.dark) Color.White.copy(alpha = .10f) else Color(0xFF090B10).copy(alpha = .11f),
            shape = shape
        )
}

/** 14-segment cyber equalizer bar gauge used in Hero Now-Reading card & Local Vault storage bento. */
@Composable internal fun EqualizerBars(
    fraction: Float,
    activeColor: Color,
    modifier: Modifier = Modifier,
    segments: Int = 14,
    barHeight: Dp = 8.dp
) {
    val lit = (fraction.coerceIn(0f, 1f) * segments).toInt().coerceAtLeast(if (fraction > 0f) 1 else 0)
    Row(modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
        for (i in 0 until segments) {
            Box(
                Modifier.weight(1f)
                    .height(barHeight)
                    .clip(RoundedCornerShape(2.dp))
                    .background(if (i < lit) activeColor else Color.White.copy(alpha = .14f))
            )
        }
    }
}

@Composable internal fun HomeBackdrop(modifier: Modifier = Modifier, backdrop: NavBackdrop? = null, content: @Composable BoxScope.() -> Unit) {
    val c = glassColors()
    Box(modifier) {
        Box(
            Modifier.matchParentSize()
                .captureGlassBackdrop(backdrop)
                .background(c.canvas)
        ) {
            Canvas(Modifier.matchParentSize()) {
                drawRect(
                    Brush.radialGradient(
                        listOf(
                            c.heroAccent.copy(alpha = if (c.dark) .20f else .15f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.95f, size.height * 0.04f),
                        radius = size.width * 0.86f
                    )
                )
                drawRect(
                    Brush.radialGradient(
                        listOf(
                            c.accentSecondary.copy(alpha = if (c.dark) .18f else .10f),
                            Color.Transparent
                        ),
                        center = Offset(size.width * 0.05f, size.height * 0.18f),
                        radius = size.width * 0.76f
                    )
                )
            }
        }
        content()
    }
}

/** Pitch-obsidian floating Dynamic Prism Dock with blazing active pill. */
@Composable internal fun FloatingHomeNav(selected: String, select: (String) -> Unit, backdrop: NavBackdrop? = null, frameSignal: () -> Long = { 0L }) {
    val c = glassColors()
    val readability = remember { GlassReadability() }
    val density = androidx.compose.ui.platform.LocalDensity.current
    val systemBottom = WindowInsets.navigationBars.getBottom(density)
    val capsuleShape = RoundedCornerShape(999.dp)
    CompositionLocalProvider(LocalGlassReadability provides readability) {
        Box(
            Modifier.fillMaxWidth()
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                .padding(horizontal = 22.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center
        ) {
            Box(
                Modifier.widthIn(max = 384.dp)
                    .fillMaxWidth()
                    .shadow(24.dp, capsuleShape, clip = false, spotColor = c.heroAccent.copy(alpha = .28f))
                    .clip(capsuleShape)
                    .background(c.dockBg)
                    .border(1.dp, Color.White.copy(alpha = .16f), capsuleShape)
                    .refractNav(backdrop, c, frameSignal, cornerDp = 42f, clear = true, readability = readability, fluid = true, protectBottomPx = systemBottom)
                    .testTag("floating-home-nav")
            ) {
                HomeNavTargets(
                    selected = selected,
                    select = select,
                    c = c,
                    modifier = Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp)
                )
            }
        }
    }
}

@Composable internal fun HomeNavTargets(selected: String, select: (String) -> Unit, c: GlassColors, modifier: Modifier) {
    val idleFg = Color(0xFF9AA1B2)
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        listOf("shelf" to "书架", "find" to "找书", "settings" to "设置").forEachIndexed { i, (id, label) ->
            val active = selected == id
            val fg = if (active) c.dockActiveFg else idleFg
            Row(
                Modifier.weight(1f)
                    .clip(RoundedCornerShape(999.dp))
                    .background(if (active) c.dockActiveBg else Color.Transparent)
                    .selectable(active, role = Role.Tab, onClick = { select(id) })
                    .heightIn(min = 50.dp)
                    .padding(horizontal = 8.dp, vertical = 6.dp)
                    .testTag("tab-$id"),
                horizontalArrangement = Arrangement.Center,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(
                    Modifier.glassReadable(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    NavGlyph(i, fg, active)
                    DisplayText(
                        label,
                        color = fg,
                        fontSize = 12.sp,
                        lineHeight = 15.sp,
                        fontWeight = FontWeight.ExtraBold,
                        maxLines = 1
                    )
                }
            }
        }
    }
}

@Composable internal fun HomeSearchGlyph() = NavGlyph(1, LocalContentColor.current, false)

@Composable private fun NavGlyph(index: Int, color: Color, active: Boolean = false) {
    Canvas(Modifier.size(17.dp)) {
        val u = size.width
        val strokeWidth = if (active) 2.1.dp.toPx() else 1.8.dp.toPx()
        val s = Stroke(strokeWidth, cap = StrokeCap.Round, join = StrokeJoin.Round)
        fun line(a: Float, b: Float, c: Float, d: Float) =
            drawLine(color, Offset(a * u, b * u), Offset(c * u, d * u), s.width, StrokeCap.Round)
        when (index) {
            0 -> {
                drawRoundRect(color, Offset(u * .16f, u * .14f), Size(u * .68f, u * .72f), CornerRadius(u * .15f), style = s)
                line(.38f, .15f, .38f, .85f)
            }
            1 -> {
                drawCircle(color, u * .28f, Offset(u * .43f, u * .43f), style = s)
                line(.64f, .64f, .87f, .87f)
            }
            else -> {
                // 2x2 Bento Matrix Glyph
                drawRoundRect(color, Offset(u * .14f, u * .14f), Size(u * .30f, u * .30f), CornerRadius(u * .08f), style = s)
                drawRoundRect(color, Offset(u * .56f, u * .14f), Size(u * .30f, u * .30f), CornerRadius(u * .08f), style = s)
                drawRoundRect(color, Offset(u * .14f, u * .56f), Size(u * .30f, u * .30f), CornerRadius(u * .08f), style = s)
                drawRoundRect(color, Offset(u * .56f, u * .56f), Size(u * .30f, u * .30f), CornerRadius(u * .08f), style = s)
            }
        }
    }
}

@Composable internal fun SectionEyebrow(label: String, modifier: Modifier = Modifier) {
    val c = glassColors()
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            Modifier.size(8.dp, 8.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(c.accent)
        )
        DisplayText(
            label,
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            lineHeight = 16.sp,
            fontWeight = FontWeight.ExtraBold,
            color = c.ink
        )
    }
}

@Composable internal fun StatusPill(text: String, accent: Boolean = false, jade: Boolean = false, coral: Boolean = false, modifier: Modifier = Modifier) {
    val c = glassColors()
    val fg = when {
        coral -> Color.White
        accent -> c.onAccent
        jade -> if (c.dark) Color(0xFF031A11) else Color.White
        else -> c.ink
    }
    val bg = when {
        coral -> c.coral
        accent -> c.accent
        jade -> c.jade
        else -> c.ink.copy(alpha = if (c.dark) .12f else .08f)
    }
    Box(
        modifier
            .clip(RoundedCornerShape(999.dp))
            .background(bg)
            .padding(horizontal = 10.dp, vertical = 3.dp)
    ) {
        DisplayText(
            text,
            fontFamily = FontFamily.Monospace,
            fontSize = 10.sp,
            lineHeight = 14.sp,
            fontWeight = FontWeight.ExtraBold,
            color = fg,
            maxLines = 1
        )
    }
}

@Composable internal fun GlassRemoveConfirmation(enabled: Boolean, dismiss: () -> Unit, remove: () -> Unit) {
    val c = glassColors()
    val backdrop = LocalGlassBackdrop.current
    Dialog(onDismissRequest = dismiss) {
        Column(
            Modifier.widthIn(max = 360.dp)
                .fillMaxWidth()
                .softGlass(RoundedCornerShape(30.dp), c, paintBackground = backdrop == null)
                .refractNav(backdrop, c, backdrop?.frameSignal ?: { 0L }, cornerDp = 30f)
                .testTag("remove-shelf-confirm")
                .padding(horizontal = 24.dp)
                .padding(top = 24.dp, bottom = 18.dp)
        ) {
            DisplayText(
                "移出书架？",
                color = c.ink,
                fontSize = 22.sp,
                lineHeight = 28.sp,
                fontWeight = FontWeight.ExtraBold
            )
            DisplayText(
                "将同时清理本机离线副本与当前阅读进度，本地导入的原文件不会被删除。",
                color = c.muted,
                fontSize = 13.sp,
                lineHeight = 20.sp,
                modifier = Modifier.padding(top = 8.dp)
            )
            Row(
                Modifier.fillMaxWidth().padding(top = 20.dp),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically
            ) {
                TextButton(
                    onClick = dismiss,
                    colors = ButtonDefaults.textButtonColors(contentColor = c.muted),
                    modifier = Modifier.heightIn(min = 48.dp)
                ) {
                    DisplayText("取消", fontWeight = FontWeight.Bold)
                }
                Spacer(Modifier.width(8.dp))
                TextButton(
                    onClick = remove,
                    enabled = enabled,
                    colors = ButtonDefaults.textButtonColors(contentColor = Color.White),
                    modifier = Modifier.heightIn(min = 48.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(c.coral)
                        .padding(horizontal = 10.dp)
                        .testTag("confirm-remove-shelf")
                ) {
                    DisplayText("移除", fontWeight = FontWeight.ExtraBold)
                }
            }
        }
    }
}
