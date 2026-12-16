package app.leafreader

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp

/** The paper-ink design's 24-unit SVG symbol paths, rendered natively without a WebView. */
private data class GlyphPart(val path:Path,val width:Float)
private fun part(data:String,width:Float=1.7f)=GlyphPart(PathParser().parsePathString(data).toPath(),width)
private val paperGlyphs by lazy { mapOf(
    "shelf" to listOf(part("M6.5 3.5 H17.5 A2 2 0 0 1 19.5 5.5 V18.5 A2 2 0 0 1 17.5 20.5 H6.5 A2 2 0 0 1 4.5 18.5 V5.5 A2 2 0 0 1 6.5 3.5 Z"), part("M8.5 3.5v17M11.5 8h5M11.5 11.5h5")),
    "search" to listOf(part("M17.0 10.5 A6.5 6.5 0 1 0 4.0 10.5 A6.5 6.5 0 1 0 17.0 10.5 Z"), part("M15.5 15.5 20 20")),
    "settings" to listOf(part("M4 7h9M17 7h3M4 17h3M11 17h9"), part("M17.2 7 A2.2 2.2 0 1 0 12.8 7 A2.2 2.2 0 1 0 17.2 7 Z"), part("M11.2 17 A2.2 2.2 0 1 0 6.8 17 A2.2 2.2 0 1 0 11.2 17 Z")),
    "back" to listOf(part("M15 5 8 12l7 7")),
    "chev" to listOf(part("m9.5 5.5 6.5 6.5-6.5 6.5")),
    "plus" to listOf(part("M12 5v14M5 12h14")),
    "check" to listOf(part("m5 12.5 4.5 4.5L19 7.5")),
    "close" to listOf(part("M6.5 6.5l11 11M17.5 6.5l-11 11")),
    "info" to listOf(part("M20.5 12 A8.5 8.5 0 1 0 3.5 12 A8.5 8.5 0 1 0 20.5 12 Z"), part("M12 11v5.5"), part("M12 7.9h.01", 2.4f)),
    "more" to listOf(part("M6 12h.01M12 12h.01M18 12h.01", 2.8f)),
    "download" to listOf(part("M12 4v11M7 10.5l5 5 5-5M5 19.5h14")),
    "toc" to listOf(part("M9.5 6.5h10M9.5 12h10M9.5 17.5h10M5 6.5h.01M5 12h.01M5 17.5h.01")),
    "font" to listOf(part("M3.5 18 8.5 6l5 12M5.4 13.8h6.2"), part("M15.5 11.8c.5-.6 1.3-.9 2.3-.9 1.6 0 2.6.9 2.6 2.6V18M20.4 14.8c-3.3-.2-5.2.5-5.2 1.8 0 .9.7 1.5 1.7 1.5 1.5 0 3.5-1 3.5-3")),
    "paper" to listOf(part("M12 3.5a8.5 8.5 0 1 0 0 17c1.1 0 1.7-.8 1.7-1.6 0-1.3-1.1-1.6-1.1-2.8 0-1 .8-1.6 1.8-1.6h2.2a3.9 3.9 0 0 0 3.9-3.9C20.5 6.6 16.7 3.5 12 3.5Z"), part("M7.8 11h.01M10.5 7.5h.01M15 7.8h.01", 2.4f)),
    "moon" to listOf(part("M19.5 14.6A8 8 0 0 1 9.4 4.5a8 8 0 1 0 10.1 10.1Z")),
    "grid" to listOf(part("M5.5 4 H9.0 A1.5 1.5 0 0 1 10.5 5.5 V9.0 A1.5 1.5 0 0 1 9.0 10.5 H5.5 A1.5 1.5 0 0 1 4 9.0 V5.5 A1.5 1.5 0 0 1 5.5 4 Z"), part("M15.0 4 H18.5 A1.5 1.5 0 0 1 20.0 5.5 V9.0 A1.5 1.5 0 0 1 18.5 10.5 H15.0 A1.5 1.5 0 0 1 13.5 9.0 V5.5 A1.5 1.5 0 0 1 15.0 4 Z"), part("M5.5 13.5 H9.0 A1.5 1.5 0 0 1 10.5 15.0 V18.5 A1.5 1.5 0 0 1 9.0 20.0 H5.5 A1.5 1.5 0 0 1 4 18.5 V15.0 A1.5 1.5 0 0 1 5.5 13.5 Z"), part("M15.0 13.5 H18.5 A1.5 1.5 0 0 1 20.0 15.0 V18.5 A1.5 1.5 0 0 1 18.5 20.0 H15.0 A1.5 1.5 0 0 1 13.5 18.5 V15.0 A1.5 1.5 0 0 1 15.0 13.5 Z")),
    "list" to listOf(part("M5 4.5 H7.5 A1 1 0 0 1 8.5 5.5 V9.5 A1 1 0 0 1 7.5 10.5 H5 A1 1 0 0 1 4 9.5 V5.5 A1 1 0 0 1 5 4.5 Z"), part("M5 13.5 H7.5 A1 1 0 0 1 8.5 14.5 V18.5 A1 1 0 0 1 7.5 19.5 H5 A1 1 0 0 1 4 18.5 V14.5 A1 1 0 0 1 5 13.5 Z"), part("M12 6h8M12 9h5M12 15h8M12 18h5")),
    "import" to listOf(part("M12 14.5V4M7.5 8.5 12 4l4.5 4.5"), part("M5 13v5.5A1.5 1.5 0 0 0 6.5 20h11a1.5 1.5 0 0 0 1.5-1.5V13")),
    "trash" to listOf(part("M4.5 7h15M9.5 7V4.8h5V7M6.5 7l1 13h9l1-13")),
    "cloud" to listOf(part("M7 18.5h10a4 4 0 0 0 .6-7.95A5.5 5.5 0 0 0 7 9.5a4.5 4.5 0 0 0 0 9Z"), part("m9.5 13.9 2 2 3.5-3.6")),
    "file" to listOf(part("M7 3.5h7l4.5 4.5v12.5H7z"), part("M14 3.5V8h4.5")),
    "refresh" to listOf(part("M19.5 12a7.5 7.5 0 1 1-2.2-5.3M19.5 4.5v4h-4")),
    "server" to listOf(part("M5.6 4.5 H18.4 A1.6 1.6 0 0 1 20 6.1 V8.9 A1.6 1.6 0 0 1 18.4 10.5 H5.6 A1.6 1.6 0 0 1 4 8.9 V6.1 A1.6 1.6 0 0 1 5.6 4.5 Z"), part("M5.6 13.5 H18.4 A1.6 1.6 0 0 1 20 15.1 V17.9 A1.6 1.6 0 0 1 18.4 19.5 H5.6 A1.6 1.6 0 0 1 4 17.9 V15.1 A1.6 1.6 0 0 1 5.6 13.5 Z"), part("M7.5 7.5h.01M7.5 16.5h.01", 2.4f)),
    "library" to listOf(part("M4 20h16M6 17V10M10 17v-7M14 17v-7M18 17v-7M3.5 8 12 4l8.5 4z")),
    "rss" to listOf(part("M5 5a14 14 0 0 1 14 14M5 11a8 8 0 0 1 8 8"), part("M6 18h.01", 2.8f)),
    "code" to listOf(part("m8.5 7-5 5 5 5M15.5 7l5 5-5 5")),
    "drop" to listOf(part("M12 3.8s6 6.4 6 10.4a6 6 0 0 1-12 0c0-4 6-10.4 6-10.4Z"), part("M9 14.5a3 3 0 0 0 3 3")),
    "leaf" to listOf(part("M5 19c0-8 5-13.5 14-14 .2 8.5-5 14-13 14z"), part("M5 19 13.5 10.5")),
    "prev" to listOf(part("M17 5.5 10.5 12l6.5 6.5M7 5.5v13")),
    "next" to listOf(part("M7 5.5 13.5 12 7 18.5M17 5.5v13")),
    "tag" to listOf(part("M4 4h7.5l8.5 8.5-7.5 7.5L4 11.5z"), part("M8 8h.01", 2.6f)),
    "wifi" to listOf(part("M3.5 9.5a12 12 0 0 1 17 0M6.5 12.8a7.5 7.5 0 0 1 11 0M9.5 16a3 3 0 0 1 5 0"), part("M12 19h.01", 2.8f)),
    "signal" to listOf(part("M5 19v-3M9.5 19v-6M14 19v-9M18.5 19V5")),
    "sparkle" to listOf(part("M12 4c.6 4.2 3.8 7.4 8 8-4.2.6-7.4 3.8-8 8-.6-4.2-3.8-7.4-8-8 4.2-.6 7.4-3.8 8-8Z")),
) }

@Composable
internal fun PaperGlyph(name:String,color:Color=HomeMuted,iconSize:Dp=22.dp,modifier:Modifier=Modifier) {
    val parts=paperGlyphs.getValue(name)
    Canvas(modifier.size(iconSize)) {
        val factor=size.minDimension/24f
        if(factor>0f)withTransform({
            translate((size.width-24*factor)/2,(size.height-24*factor)/2)
            scale(factor,factor,Offset.Zero)
        }) {
            parts.forEach { drawPath(it.path,color,style=Stroke(it.width,cap=StrokeCap.Round,join=StrokeJoin.Round)) }
        }
    }
}
