package app.leafreader

import androidx.compose.foundation.background
import androidx.compose.foundation.Canvas
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

internal object PaperSpec {
    val PageHeading=28.sp
    val DialogHeading=20.sp
    val BookTitle=16.sp
    val Body=14.sp
    val Supporting=12.sp
    val Caption=11.sp
    val Button=15.sp
    val SmallButton=13.sp
    val Gutter=20.dp
    val ButtonRadius=14.dp
    val SmallRadius=12.dp
    val CardRadius=18.dp
    val Target=48.dp
}

@Composable
internal fun PaperNativeTheme(content:@Composable ()->Unit) {
    val base=MaterialTheme.typography
    val paper=glassColors()
    val accent=LocalHomeAccent.current
    val accentInk=accent.color(paper.dark)?:paper.accent
    val onAccent=if(paper.dark)when(accent) {
        HomeAccent.CLASSIC->Color(0xFF3A130A)
        HomeAccent.ACID->Color(0xFF10291A)
        HomeAccent.FLAME->Color(0xFF1A1A18)
        HomeAccent.PRISM->Color(0xFF0E2238)
    } else when(accent) {
        HomeAccent.CLASSIC->Color(0xFFFFF8F2)
        HomeAccent.ACID->Color(0xFFF2F8F3)
        HomeAccent.FLAME->Color(0xFFF6F3EC)
        HomeAccent.PRISM->Color(0xFFF3F7FC)
    }
    val surface=if(paper.dark)Color(0xFF1C2521)else Color(0xFFFFFDF8)
    val surface2=if(paper.dark)Color(0xFF25302B)else Color(0xFFEFEAE0)
    val danger=if(paper.dark)Color(0xFFF2B8B5)else Color(0xFFB3261E)
    val onDanger=if(paper.dark)Color(0xFF390E0C)else Color.White
    val scheme=MaterialTheme.colorScheme.copy(primary=accentInk,onPrimary=onAccent,primaryContainer=surface2,onPrimaryContainer=paper.ink,
        secondary=paper.muted,onSecondary=paper.canvas,secondaryContainer=surface2,onSecondaryContainer=paper.ink,
        tertiary=paper.muted,onTertiary=paper.canvas,tertiaryContainer=surface2,onTertiaryContainer=paper.ink,
        background=paper.canvas,onBackground=paper.ink,surface=surface,onSurface=paper.ink,surfaceVariant=surface2,onSurfaceVariant=paper.muted,
        surfaceContainer=surface2,surfaceContainerHigh=surface2,surfaceContainerLow=surface,
        outline=paper.muted,outlineVariant=paper.ink.copy(alpha=.18f),error=danger,onError=onDanger)
    MaterialTheme(colorScheme=scheme,typography=base.copy(
        headlineMedium=base.headlineMedium.copy(fontFamily=FontFamily.Serif,fontSize=PaperSpec.PageHeading,lineHeight=36.sp,fontWeight=FontWeight.Bold),
        headlineSmall=base.headlineSmall.copy(fontFamily=FontFamily.Serif,fontSize=PaperSpec.DialogHeading,lineHeight=27.sp,fontWeight=FontWeight.Bold),
        titleLarge=base.titleLarge.copy(fontFamily=FontFamily.Serif,fontSize=PaperSpec.DialogHeading,lineHeight=27.sp,fontWeight=FontWeight.Bold),
        titleMedium=base.titleMedium.copy(fontSize=PaperSpec.BookTitle,lineHeight=22.sp,fontWeight=FontWeight.SemiBold),
        bodyLarge=base.bodyLarge.copy(fontSize=PaperSpec.Body,lineHeight=22.sp),
        bodyMedium=base.bodyMedium.copy(fontSize=PaperSpec.Body,lineHeight=21.sp),
        bodySmall=base.bodySmall.copy(fontSize=PaperSpec.Supporting,lineHeight=17.sp),
        labelLarge=base.labelLarge.copy(fontSize=PaperSpec.Button,lineHeight=20.sp,fontWeight=FontWeight.SemiBold,letterSpacing=0.sp),
        labelMedium=base.labelMedium.copy(fontSize=PaperSpec.SmallButton,lineHeight=18.sp,fontWeight=FontWeight.SemiBold,letterSpacing=0.sp),
        labelSmall=base.labelSmall.copy(fontSize=PaperSpec.Caption,lineHeight=16.sp,letterSpacing=0.sp)),
        content=content)
}

@Composable
internal fun PaperHeading(title:String,modifier:Modifier=Modifier) {
    DisplayText(title,modifier=modifier,style=MaterialTheme.typography.headlineMedium)
}

@Composable
internal fun PaperSmallAction(label:String,modifier:Modifier=Modifier) {
    DisplayText(label,modifier=modifier,style=MaterialTheme.typography.labelMedium)
}

@Composable
internal fun PaperIconButton(icon:String,label:String,click:()->Unit,modifier:Modifier=Modifier,enabled:Boolean=true,round:Boolean=false,accent:Boolean=false) {
    val color=(if(accent)glassColors().accent else HomeInk).copy(alpha=if(enabled)1f else .45f)
    IconButton(onClick=click,enabled=enabled,modifier=modifier.size(PaperSpec.Target).semantics{contentDescription=label}) {
        if(round)Surface(Modifier.size(36.dp),shape=CircleShape,
            color=if(accent)glassColors().accent.copy(alpha=.12f) else MaterialTheme.colorScheme.surfaceContainer) {
            Box(contentAlignment=Alignment.Center){PaperGlyph(icon,color,18.dp)}
        } else PaperGlyph(icon,color)
    }
}

@Composable
internal fun PaperSection(title:String, content:@Composable ColumnScope.()->Unit) {
    DisplayText(title,color=HomeMuted,fontSize=12.sp,fontWeight=FontWeight.SemiBold,modifier=Modifier.padding(top=18.dp,bottom=8.dp,start=2.dp))
    Surface(shape=RoundedCornerShape(PaperSpec.CardRadius),color=MaterialTheme.colorScheme.surface,contentColor=HomeInk,
        border=androidx.compose.foundation.BorderStroke(.5.dp,HomeLine),modifier=Modifier.fillMaxWidth().testTag("paper-section-$title")) {
        Column(Modifier.padding(horizontal=14.dp,vertical=4.dp),content=content)
    }
}

@Composable
internal fun PaperBatchBar(hasSelection:Boolean,canDownload:Boolean,download:()->Unit,remove:()->Unit) {
    Box(Modifier.fillMaxWidth().background(HomeCanvas)
        .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal+WindowInsetsSides.Bottom))
        .padding(horizontal=12.dp,vertical=8.dp)) {
        Surface(color=MaterialTheme.colorScheme.surface,contentColor=HomeInk,shape=RoundedCornerShape(22.dp),
            border=androidx.compose.foundation.BorderStroke(.5.dp,HomeLine),shadowElevation=3.dp,
            modifier=Modifier.fillMaxWidth().testTag("paper-batch-bar")) {
            Row(Modifier.padding(4.dp)) {
                PaperBatchAction("download","下载选中",canDownload,HomeInk,Modifier.weight(1f).testTag("shelf-batch-download"),download)
                PaperBatchAction("trash","移出书架",hasSelection,MaterialTheme.colorScheme.error,Modifier.weight(1f).testTag("shelf-batch-remove"),remove)
            }
        }
    }
}

@Composable
private fun PaperBatchAction(icon:String,label:String,enabled:Boolean,ink:Color,modifier:Modifier,click:()->Unit) {
    val color=if(enabled)ink else HomeMuted.copy(alpha=.65f)
    TextButton(onClick=click,enabled=enabled,modifier=modifier.heightIn(min=48.dp),contentPadding=PaddingValues(vertical=4.dp)) {
        Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(3.dp)) {
            PaperGlyph(icon,color,19.dp)
            DisplayText(label,color=color,fontSize=PaperSpec.Caption)
        }
    }
}

@Composable
internal fun ReaderTool(icon:String,label:String,modifier:Modifier=Modifier,tonal:Boolean=false,click:()->Unit) {
    TextButton(onClick=click,modifier=modifier.heightIn(min=48.dp),contentPadding=PaddingValues(horizontal=9.dp,vertical=4.dp)) {
        Column(horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(3.dp)) {
            if(tonal)Surface(Modifier.size(34.dp),shape=CircleShape,color=MaterialTheme.colorScheme.surfaceContainer) {
                Box(contentAlignment=Alignment.Center){PaperGlyph(icon,HomeInk,18.dp)}
            } else PaperGlyph(icon,HomeInk)
            DisplayText(label,color=HomeInk,fontSize=if(tonal)PaperSpec.Supporting else PaperSpec.Caption)
        }
    }
}

@Composable
internal fun PaperSelectionDot(selected:Boolean) {
    val tick=if(glassColors().dark)HomeCanvas else Color.White
    Surface(shape=CircleShape,color=if(selected)glassColors().accent else Color.Transparent,
        border=if(selected)null else androidx.compose.foundation.BorderStroke(1.dp,HomeMuted),modifier=Modifier.size(19.dp)) {
        if(selected)Box(contentAlignment=Alignment.Center){PaperGlyph("check",tick,14.dp)}
    }
}

@Composable
internal fun PaperProgressTrack(percent:Double,modifier:Modifier=Modifier) {
    val fraction=(percent/100).toFloat().coerceIn(0f,1f)
    Box(modifier.height(3.dp).clip(CircleShape).background(HomeLine)
        .semantics{progressBarRangeInfo=androidx.compose.ui.semantics.ProgressBarRangeInfo(fraction,0f..1f)}) {
        if(fraction>0f)Box(Modifier.fillMaxHeight().fillMaxWidth(fraction).background(glassColors().accent))
    }
}

@Composable
internal fun ShelfProgressLine(key:String,progress:app.leafreader.data.ShelfReadingProgress,compact:Boolean=false) {
    val percent=progress.percent
    val chapter=progress.chapterTitle.ifBlank{"继续阅读"}
    val tag=Modifier.testTag("shelf-progress-$key")
    if(compact) {
        if(percent!=null) PaperProgressTrack(percent,Modifier.fillMaxWidth().padding(top=6.dp).then(tag)
            .semantics{contentDescription=chapter})
        else DisplayText(chapter,Modifier.padding(top=3.dp),color=HomeMuted,fontSize=PaperSpec.Caption,maxLines=1,overflow=TextOverflow.Ellipsis)
        return
    }
    val label=percent?.let{"%.2f%% · %s".format(java.util.Locale.ROOT,it,chapter)}?:chapter
    Row(Modifier.fillMaxWidth().padding(top=5.dp),verticalAlignment=Alignment.CenterVertically,
        horizontalArrangement=Arrangement.spacedBy(8.dp)) {
        if(percent!=null)PaperProgressTrack(percent,Modifier.weight(.29f,fill=false).widthIn(max=80.dp).fillMaxWidth().then(tag))
        DisplayText(label,Modifier.weight(.71f).testTag("shelf-progress-label-$key"),
            fontSize=PaperSpec.Caption,lineHeight=15.sp,color=HomeMuted,maxLines=1,overflow=TextOverflow.Ellipsis)
    }
}

internal enum class ShelfCacheBadge(val label:String,val icon:String?) {
    COMPLETE("已缓存","cloud"), PARTIAL("部分缓存",null), LOCAL("本地文件","file")
}

@Composable
internal fun PaperShelfCacheBadge(key:String,badge:ShelfCacheBadge) {
    val ok=badge==ShelfCacheBadge.COMPLETE
    val ink=if(ok) PaperCacheInk() else HomeMuted
    Surface(Modifier.testTag("shelf-cache-$key"),shape=CircleShape,
        color=if(ok)ink.copy(alpha=.15f) else MaterialTheme.colorScheme.surfaceContainer) {
        Row(Modifier.padding(horizontal=7.dp,vertical=3.dp),verticalAlignment=Alignment.CenterVertically,
            horizontalArrangement=Arrangement.spacedBy(4.dp)) {
            badge.icon?.let{PaperGlyph(it,ink,12.dp)}
            DisplayText(badge.label,color=ink,fontSize=PaperSpec.Caption,lineHeight=14.sp,maxLines=1)
        }
    }
}

@Composable
internal fun PaperEmptyShelf(busy:Boolean,find:()->Unit,importLocal:()->Unit) {
    Column(Modifier.fillMaxWidth().padding(top=68.dp,bottom=30.dp).testTag("paper-empty-shelf"),
        horizontalAlignment=Alignment.CenterHorizontally) {
        val accent=glassColors().accent
        val surface=MaterialTheme.colorScheme.surface
        val back=MaterialTheme.colorScheme.surfaceContainer
        val leafBase=androidx.compose.ui.graphics.lerp(surface,accent,.16f)
        val onAccent=MaterialTheme.colorScheme.onPrimary
        val line=HomeLine
        Canvas(Modifier.size(132.dp,110.dp).testTag("paper-empty-art")) {
            scale(size.width/132f,size.height/110f,pivot=Offset.Zero) {
                drawRoundRect(back,Offset(22f,24f),Size(52f,74f),CornerRadius(6f))
                drawRoundRect(leafBase,Offset(58f,14f),Size(52f,84f),CornerRadius(6f))
                drawRoundRect(accent,Offset(58f,14f),Size(52f,84f),CornerRadius(6f),style=Stroke(1.5f))
                drawPath(Path().apply{moveTo(70f,70f);cubicTo(70f,52f,81f,40f,100f,39f);cubicTo(100.4f,57f,89f,70f,71f,70f);close()},accent,alpha=.85f)
                drawLine(onAccent,Offset(70f,70f),Offset(88f,52f),1.6f)
                drawLine(line,Offset(10f,98f),Offset(122f,98f),2f,StrokeCap.Round)
            }
        }
        DisplayText("书架还是空的",Modifier.padding(top=18.dp),fontSize=19.sp,fontFamily=FontFamily.Serif,fontWeight=FontWeight.Bold)
        DisplayText("可以找书，或导入本地 EPUB、PDF。",color=HomeMuted,fontSize=PaperSpec.Supporting,modifier=Modifier.padding(top=6.dp))
        Row(Modifier.padding(top=22.dp),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
            val shape=RoundedCornerShape(PaperSpec.ButtonRadius)
            Button(shape=shape,onClick=find,modifier=Modifier.heightIn(min=48.dp).testTag("empty-shelf-find"),
                contentPadding=PaddingValues(horizontal=13.dp,vertical=6.dp)) {
                PaperGlyph("search",MaterialTheme.colorScheme.onPrimary,17.dp)
                PaperSmallAction("去找书",Modifier.padding(start=5.dp))
            }
            OutlinedButton(shape=shape,onClick=importLocal,enabled=!busy,modifier=Modifier.heightIn(min=48.dp).testTag("empty-shelf-import"),
                border=androidx.compose.foundation.BorderStroke(1.dp,HomeLine),colors=ButtonDefaults.outlinedButtonColors(contentColor=HomeInk),
                contentPadding=PaddingValues(horizontal=13.dp,vertical=6.dp)) {
                PaperGlyph("import",HomeInk,17.dp)
                PaperSmallAction("导入本地",Modifier.padding(start=5.dp))
            }
        }
    }
}

@Composable
internal fun PaperDetailBadge(label:String,accent:Boolean=false) {
    val color=if(accent)glassColors().accent else HomeMuted
    Surface(shape=RoundedCornerShape(10.dp),color=if(accent)color.copy(alpha=.11f) else MaterialTheme.colorScheme.surfaceContainer) {
        DisplayText(label,color=color,fontSize=11.sp,maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.padding(horizontal=7.dp,vertical=3.dp))
    }
}


@Composable
internal fun PaperStatusTool(icon:String,label:String) {
    Column(Modifier.padding(horizontal=9.dp,vertical=4.dp),horizontalAlignment=Alignment.CenterHorizontally,
        verticalArrangement=Arrangement.spacedBy(3.dp)) {
        Surface(Modifier.size(34.dp),shape=CircleShape,color=MaterialTheme.colorScheme.surfaceContainer) {
            Box(contentAlignment=Alignment.Center){PaperGlyph(icon,HomeInk,18.dp)}
        }
        DisplayText(label,color=HomeMuted,fontSize=PaperSpec.Supporting)
    }
}

@Composable
internal fun PaperCacheInk()=if(glassColors().dark)Color(0xFF9CC9A8) else Color(0xFF42664D)

internal fun PaperCoverColor(book:app.leafreader.data.Book):Color {
    val palette=listOf(0xFF73513F,0xFF7B4940,0xFF445667,0xFF426056,0xFF696548)
    return Color(palette[(book.id.hashCode() and Int.MAX_VALUE)%palette.size])
}

/** Typeset only the placeholder. A book's own cover image never passes through here. */
@Composable
internal fun PaperGridCover(book:app.leafreader.data.Book) {
    val tone=PaperCoverColor(book)
    val cream=Color(0xFFFFF5DA)
    val codepoints=book.title.trim().codePoints().limit(9).toArray()
    val vertical=codepoints.isNotEmpty() && codepoints.count{Character.UnicodeScript.of(it)==Character.UnicodeScript.HAN}*2>=codepoints.size
    BoxWithConstraints(Modifier.fillMaxSize().background(tone).clearAndSetSemantics{}) {
        Box(Modifier.align(Alignment.CenterStart).fillMaxHeight().width(8.dp).background(Color.Black.copy(alpha=.15f)))
        Box(Modifier.align(Alignment.BottomCenter).padding(horizontal=12.dp,vertical=10.dp).fillMaxWidth().height(.5.dp).background(cream.copy(alpha=.26f)))
        if(vertical) {
            val limit=if(maxHeight<115.dp)4 else 6
            val line=if(maxHeight<115.dp)12.sp else 15.sp
            val characters=codepoints.take(limit).map{String(Character.toChars(it))}.toMutableList()
            if(codepoints.size>limit)characters+="…"
            DisplayText(characters.joinToString("\n"),color=cream,fontFamily=FontFamily.Serif,fontSize=line,lineHeight=line,
                fontWeight=FontWeight.SemiBold,modifier=Modifier.align(Alignment.CenterEnd).padding(end=9.dp))
        } else DisplayText(book.title,color=cream,fontFamily=FontFamily.Serif,fontSize=15.sp,lineHeight=19.sp,maxLines=3,
            overflow=TextOverflow.Ellipsis,modifier=Modifier.align(Alignment.Center).padding(start=14.dp,end=8.dp))
    }
}

/** Pending rows are shown only for a real in-flight request, never as catalog entries. */
@Composable
internal fun PaperSearchLoading() {
    val shape=RoundedCornerShape(6.dp)
    val fill=MaterialTheme.colorScheme.surfaceContainer
    Column(Modifier.fillMaxWidth().testTag("find-loading").semantics{contentDescription="正在搜索"}) {
        repeat(2) {
            Row(Modifier.fillMaxWidth().padding(vertical=8.dp),horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.CenterVertically) {
                Spacer(Modifier.size(48.dp,68.dp).clip(shape).background(fill))
                Column(Modifier.weight(1f),verticalArrangement=Arrangement.spacedBy(8.dp)) {
                    Spacer(Modifier.fillMaxWidth(.65f).height(12.dp).clip(shape).background(fill))
                    Spacer(Modifier.fillMaxWidth(.34f).height(9.dp).clip(shape).background(fill))
                    Spacer(Modifier.fillMaxWidth(.83f).height(9.dp).clip(shape).background(fill))
                }
            }
        }
    }
}
