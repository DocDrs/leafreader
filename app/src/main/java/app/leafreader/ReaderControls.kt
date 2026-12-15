package app.leafreader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.leafreader.data.ReaderSettings
import app.leafreader.reader.papers
import java.util.Locale
import kotlin.math.roundToInt

/** TYPE LAB // 排版引擎 — Avant-Garde dark studio drawer with 5 visual Aa mini-page swatches. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReaderControls(s: ReaderSettings, change: (ReaderSettings) -> Unit) {
    val c = glassColors()
    val neon = c.heroAccent
    Column(
        Modifier.fillMaxWidth()
            .heightIn(max = 590.dp)
            .background(Color(0xFF0C0E16))
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 18.dp)
            .padding(bottom = 16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text("TYPE LAB // 排版引擎", fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = neon)
                DisplayText("读得舒服一点", fontWeight = FontWeight.ExtraBold, fontSize = 22.sp, color = Color.White)
                DisplayText(
                    "拖动预览数值，松手后更新排版并保留阅读位置。",
                    color = Color.White.copy(alpha = .62f),
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
            TextButton(
                onClick = { change(ReaderSettings().copy(palette = s.palette)) },
                shape = RoundedCornerShape(999.dp),
                contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp),
                colors = ButtonDefaults.textButtonColors(
                    containerColor = Color.White.copy(alpha = .12f),
                    contentColor = neon
                )
            ) {
                DisplayText("恢复版式默认", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, maxLines = 1)
            }
        }

        // 5 Visual Mini-Page Aa Swatch Cards
        FlowRow(
            Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            listOf("暖纸", "素白", "豆绿", "夜读", "仿牛皮纸").forEachIndexed { i, name ->
                val active = s.palette == i
                val paper = papers[i]
                Column(
                    Modifier.widthIn(min = 58.dp)
                        .clip(RoundedCornerShape(16.dp))
                        .background(Color(paper.background))
                        .border(
                            width = if (active) 2.4.dp else 1.dp,
                            color = if (active) neon else Color.White.copy(alpha = .18f),
                            shape = RoundedCornerShape(16.dp)
                        )
                        .clickable(role = Role.RadioButton) { change(s.copy(palette = i)) }
                        .padding(horizontal = 10.dp, vertical = 10.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Text(
                        "Aa",
                        color = Color(paper.ink),
                        fontSize = 14.sp,
                        fontWeight = FontWeight.ExtraBold
                    )
                    DisplayText(
                        name,
                        color = Color(paper.ink),
                        fontSize = 11.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.padding(top = 2.dp)
                    )
                }
            }
        }

        // Chunky Font Stepper & Precision Sliders Pod
        Column(
            Modifier.fillMaxWidth()
                .clip(RoundedCornerShape(22.dp))
                .background(Color.White.copy(alpha = .06f))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text("FONT SIZE", fontFamily = FontFamily.Monospace, fontSize = 12.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, modifier = Modifier.weight(1f))
                FilledTonalButton(
                    onClick = { change(s.copy(fontSp = (s.fontSp - 1).coerceAtLeast(16f))) },
                    enabled = s.fontSp > 16,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = Color.White.copy(alpha = .12f), contentColor = Color.White),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    DisplayText("A−", fontWeight = FontWeight.ExtraBold)
                }
                Text(
                    "${s.fontSp.toInt()}sp",
                    fontFamily = FontFamily.Monospace,
                    fontWeight = FontWeight.ExtraBold,
                    color = neon,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
                FilledTonalButton(
                    onClick = { change(s.copy(fontSp = (s.fontSp + 1).coerceAtMost(32f))) },
                    enabled = s.fontSp < 32,
                    shape = RoundedCornerShape(12.dp),
                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = Color.White.copy(alpha = .12f), contentColor = Color.White),
                    contentPadding = PaddingValues(horizontal = 14.dp, vertical = 6.dp)
                ) {
                    DisplayText("A+", fontWeight = FontWeight.ExtraBold)
                }
            }
            HorizontalDivider(color = Color.White.copy(alpha = .10f), modifier = Modifier.padding(vertical = 6.dp))
            PrecisionSlider("行距", s.lineSpacing, 1.2f..2f, .05f, { String.format(Locale.ROOT, "%.2f 倍", it) }) { change(s.copy(lineSpacing = it)) }
            PrecisionSlider("段落间距", s.paragraphSpacingDp, 0f..48f, 1f, { "${it.toInt()} dp" }) { change(s.copy(paragraphSpacingDp = it)) }
            PrecisionSlider("左右边距", s.horizontalMarginDp, 8f..48f, 1f, { "${it.toInt()} dp" }) { change(s.copy(horizontalMarginDp = it)) }
            PrecisionSlider("上下边距", s.verticalMarginDp, 0f..64f, 1f, { "${it.toInt()} dp" }) { change(s.copy(verticalMarginDp = it)) }
        }
    }
}

@Composable
internal fun PrecisionSlider(
    label: String,
    value: Float,
    range: ClosedFloatingPointRange<Float>,
    step: Float,
    format: (Float) -> String,
    commit: (Float) -> Unit
) {
    val c = glassColors()
    val neon = c.heroAccent
    var draft by remember(value) { mutableFloatStateOf(value) }
    Row(Modifier.fillMaxWidth().padding(top = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        DisplayText(label, fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = Color.White, modifier = Modifier.weight(1f))
        Text(
            format(draft),
            fontFamily = FontFamily.Monospace,
            fontSize = 12.sp,
            fontWeight = FontWeight.ExtraBold,
            color = neon
        )
    }
    Slider(
        value = draft,
        onValueChange = {
            draft = (range.start + ((it - range.start) / step).roundToInt() * step).coerceIn(range.start, range.endInclusive)
        },
        onValueChangeFinished = { if (draft != value) commit(draft) },
        valueRange = range,
        steps = ((range.endInclusive - range.start) / step).roundToInt() - 1,
        colors = SliderDefaults.colors(
            thumbColor = neon,
            activeTrackColor = neon,
            inactiveTrackColor = Color.White.copy(alpha = .18f)
        ),
        modifier = Modifier.fillMaxWidth()
            .heightIn(min = 48.dp)
            .semantics { contentDescription = label; stateDescription = format(draft) }
    )
}
