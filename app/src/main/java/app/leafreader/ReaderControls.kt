package app.leafreader

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.background
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.border
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import app.leafreader.reader.papers
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.leafreader.data.ReaderSettings
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReaderControls(s: ReaderSettings, change: (ReaderSettings) -> Unit) {
    Column(Modifier.fillMaxWidth().heightIn(max = 560.dp).verticalScroll(rememberScrollState())
        .padding(horizontal = PaperSpec.Gutter).padding(bottom = 12.dp)) {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            DisplayText("读得舒服一点",Modifier.weight(1f),style=MaterialTheme.typography.headlineSmall)
            TextButton(onClick = { change(ReaderSettings().copy(palette = s.palette)) }) { PaperSmallAction("恢复版式默认") }
        }

        DisplayText("拖动时预览数值，松手后更新排版并保留阅读位置。",color=HomeMuted,
            fontSize=PaperSpec.Supporting,modifier=Modifier.padding(bottom=10.dp))
        Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
            DisplayText("字号",Modifier.weight(1f),fontSize=PaperSpec.Supporting)
            DisplayText(s.fontSp.toInt().toString(),color=HomeMuted,fontSize=PaperSpec.Supporting)
        }
        Row(Modifier.fillMaxWidth().padding(top=3.dp,bottom=8.dp).clip(RoundedCornerShape(PaperSpec.SmallRadius))
            .background(MaterialTheme.colorScheme.surfaceContainer),verticalAlignment=Alignment.CenterVertically) {
            TextButton(onClick={change(s.copy(fontSp=(s.fontSp-1).coerceAtLeast(16f)))},enabled=s.fontSp>16,modifier=Modifier.size(48.dp),
                contentPadding=PaddingValues(0.dp)){DisplayText("A−",fontWeight=FontWeight.SemiBold,color=if(s.fontSp>16)HomeInk else HomeMuted)}
            Box(Modifier.weight(1f),contentAlignment=Alignment.Center) {
                DisplayText("阅读示例",fontSize=s.fontSp.sp,fontFamily=FontFamily.Serif,fontWeight=FontWeight.SemiBold,maxLines=1,
                    overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis)
            }
            TextButton(onClick={change(s.copy(fontSp=(s.fontSp+1).coerceAtMost(32f)))},enabled=s.fontSp<32,modifier=Modifier.size(48.dp),
                contentPadding=PaddingValues(0.dp)){DisplayText("A+",fontSize=18.sp,fontWeight=FontWeight.SemiBold,color=if(s.fontSp<32)HomeInk else HomeMuted)}
        }
        PrecisionSlider("行距", s.lineSpacing, 1.2f..2f, .05f, { String.format(Locale.ROOT, "%.2f 倍", it) }) { change(s.copy(lineSpacing = it)) }
        PrecisionSlider("段落间距", s.paragraphSpacingDp, 0f..48f, 1f, { "${it.toInt()} dp" }) { change(s.copy(paragraphSpacingDp = it)) }
        PrecisionSlider("左右边距", s.horizontalMarginDp, 8f..48f, 1f, { "${it.toInt()} dp" }) { change(s.copy(horizontalMarginDp = it)) }
        PrecisionSlider("上下边距", s.verticalMarginDp, 0f..64f, 1f, { "${it.toInt()} dp" }) { change(s.copy(verticalMarginDp = it)) }
        DisplayText("纸张", fontSize = PaperSpec.Supporting,modifier=Modifier.padding(top=5.dp))
        ReaderPaperChoices(s,change)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ReaderPaperChoices(s:ReaderSettings,change:(ReaderSettings)->Unit) {
    FlowRow(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceBetween) {
        listOf("暖纸","素白","豆绿","夜读","仿牛皮纸").forEachIndexed { i,name ->
            val paper=papers[i]
            Column(Modifier.width(50.dp).heightIn(min=58.dp)
                .selectable(selected=s.palette==i,role=Role.RadioButton,onClick={change(s.copy(palette=i))}).padding(vertical=4.dp),
                horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(4.dp)) {
                Box(Modifier.size(44.dp).then(if(s.palette==i)Modifier.border(1.5.dp,glassColors().accent,CircleShape)else Modifier),
                    contentAlignment=Alignment.Center) {
                    Surface(shape=CircleShape,color=Color(paper.background),border=androidx.compose.foundation.BorderStroke(1.dp,HomeLine)) {
                        Box(Modifier.size(36.dp),contentAlignment=Alignment.Center){DisplayText("文",color=Color(paper.ink),fontFamily=FontFamily.Serif)}
                    }
                }
                DisplayText(name,color=if(s.palette==i)glassColors().accent else HomeMuted,fontSize=10.sp)
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
internal fun PrecisionSlider(label: String, value: Float, range: ClosedFloatingPointRange<Float>, step: Float,
    format: (Float) -> String, commit: (Float) -> Unit) {
    var draft by remember(value) { mutableFloatStateOf(value) }
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        DisplayText(label, fontSize = PaperSpec.Supporting, modifier = Modifier.weight(1f))
        DisplayText(format(draft), fontSize = PaperSpec.Supporting, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    val accent=glassColors().accent
    val line=HomeLine
    val surface=MaterialTheme.colorScheme.surface
    Slider(value = draft, onValueChange = {
        draft = (range.start + ((it - range.start) / step).roundToInt() * step).coerceIn(range.start, range.endInclusive)
    }, onValueChangeFinished = { if (draft != value) commit(draft) }, valueRange = range,
        steps = ((range.endInclusive - range.start) / step).roundToInt() - 1,
        thumb={Surface(Modifier.size(18.dp),shape=CircleShape,color=surface,border=androidx.compose.foundation.BorderStroke(2.dp,accent)){}},
        track={ slider ->
            androidx.compose.foundation.Canvas(Modifier.fillMaxWidth().height(4.dp)) {
                val corners=CornerRadius(size.height/2)
                val fraction=((slider.value-range.start)/(range.endInclusive-range.start)).coerceIn(0f,1f)
                val active=size.width*fraction
                drawRoundRect(line,cornerRadius=corners)
                if(active>0)drawRoundRect(accent,topLeft=Offset(if(layoutDirection==LayoutDirection.Rtl)size.width-active else 0f,0f),
                    size=Size(active,size.height),cornerRadius=corners)
            }
        },
        modifier = Modifier.fillMaxWidth().heightIn(min = 48.dp).semantics { contentDescription = label; stateDescription = format(draft) })
}
