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
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.*
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog

/** Readable frosted-gradient approximation. No backdrop blur, refraction, or reader-layer effect. */
internal data class GlassColors(val dark:Boolean,val ink:Color,val muted:Color,val accent:Color,val canvas:Color)
@Composable internal fun glassColors():GlassColors {
 val dark=MaterialTheme.colorScheme.surface.luminance()<.35f
 return if(dark)GlassColors(true,Color(0xFFECEFE8),Color(0xFFB3BDB5),Color(0xFFF0A08A),Color(0xFF141B18))
 else GlassColors(false,Color(0xFF26302B),Color(0xFF5F6A63),Color(0xFFA8432F),Color(0xFFF6F3EC))
}
internal val HomeInk:Color @Composable get()=glassColors().ink
internal val HomeMuted:Color @Composable get()=glassColors().muted
internal val HomeCanvas:Color @Composable get()=glassColors().canvas
internal val HomeLine:Color @Composable get()=glassColors().ink.copy(alpha=.09f)
internal fun glassBrush(c:GlassColors)=Brush.linearGradient(if(c.dark)listOf(Color(0xFF394942),Color(0xFD283730),Color(0xFC23302B)) else listOf(Color(0xFFFFFFFF),Color(0xFDF7F9F3),Color(0xFCECEFE7)))
internal fun Modifier.softGlass(shape:Shape,c:GlassColors,paintBackground:Boolean=true):Modifier=shadow(18.dp,shape,clip=false,
 ambientColor=Color.Black.copy(alpha=if(c.dark).18f else .07f),spotColor=Color(0xFF284438).copy(alpha=.12f))
 .clip(shape).then(if(paintBackground)Modifier.background(glassBrush(c))else Modifier)
 .border(1.dp,Brush.linearGradient(listOf(Color.White.copy(alpha=if(c.dark).30f else .96f),Color.White.copy(alpha=.08f),Color.White.copy(alpha=if(c.dark).14f else .65f))),shape)

@Composable internal fun HomeBackdrop(modifier:Modifier=Modifier,backdrop:NavBackdrop?=null,content:@Composable BoxScope.()->Unit) {
 val c=glassColors()
 val homeTint=LocalHomeAccent.current.color(c.dark)
 Box(modifier) {
  Box(Modifier.matchParentSize().captureGlassBackdrop(backdrop).background(Brush.verticalGradient(listOf(if(c.dark)c.canvas else Color(0xFFF7F5F0),if(c.dark)Color(0xFF1C2A24)else Color(0xFFF1EEE8),if(c.dark)c.canvas else Color(0xFFF7F5F0))))) {
  Canvas(Modifier.matchParentSize()) {
   drawRect(Brush.radialGradient(listOf((if(c.dark)Color(0xFF668573)else Color(0xFFD2C6B4)).copy(alpha=if(c.dark).15f else .08f),Color.Transparent),center=Offset(size.width*1.05f,size.height*.04f),radius=size.width*1.2f))
   drawRect(Brush.radialGradient(listOf(Color(0xFFC7AB95).copy(alpha=.08f),Color.Transparent),center=Offset(-size.width*.2f,size.height*.75f),radius=size.width*.9f))
   if(homeTint!=null && size.width>0f)drawRect(Brush.radialGradient(listOf(homeTint.copy(alpha=if(c.dark).20f else .13f),Color.Transparent),center=Offset(size.width*.82f,size.height*.08f),radius=size.width*.95f))
  }
  }
  content()
 }
}

@Composable internal fun FloatingHomeNav(selected:String,select:(String)->Unit,backdrop:NavBackdrop?=null,frameSignal:()->Long={0L}) {
 val c=glassColors();val readability=remember{GlassReadability()}
 val systemBottom=WindowInsets.navigationBars.getBottom(androidx.compose.ui.platform.LocalDensity.current)
 CompositionLocalProvider(LocalGlassReadability provides readability) {
  Box(Modifier.fillMaxWidth().softGlass(RectangleShape,c,paintBackground=backdrop==null)
   .refractNav(backdrop,c,frameSignal,cornerDp=0f,clear=true,readability=readability,fluid=true,protectBottomPx=systemBottom)
   .testTag("floating-home-nav")) {
   HomeNavTargets(selected,select,c,Modifier.fillMaxWidth()
    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal+WindowInsetsSides.Bottom))
    .padding(horizontal=8.dp,vertical=5.dp))
  }
 }
}

/** Same stationary targets for runtime glass and static fallback. The material never transforms these. */
@Composable internal fun HomeNavTargets(selected:String,select:(String)->Unit,c:GlassColors,modifier:Modifier) {
 val activeTint=LocalHomeAccent.current.color(c.dark)
 Row(modifier,verticalAlignment=Alignment.CenterVertically) {
  listOf("shelf" to "书架","find" to "找书","settings" to "设置").forEach { (id,label)->
   val active=selected==id
   Column(Modifier.weight(1f).clip(RoundedCornerShape(24.dp)).background(if(active && activeTint!=null)activeTint.copy(alpha=if(c.dark).22f else .14f)else if(active)c.ink.copy(alpha=if(c.dark).12f else .07f)else Color.Transparent)
    .selectable(active,role=Role.Tab,onClick={select(id)}).heightIn(min=58.dp).padding(vertical=7.dp).testTag("tab-$id"),
    horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.Center) {
    Column(Modifier.glassReadable(),horizontalAlignment=Alignment.CenterHorizontally) {
     PaperGlyph(if(id=="find")"search"else id,if(active)activeTint?:c.accent else c.muted)
     DisplayText(label,color=c.ink,fontSize=11.sp,lineHeight=16.sp,fontWeight=if(active)FontWeight.Bold else FontWeight.Medium,modifier=Modifier.padding(top=3.dp))
    }
   }
  }
 }
}
@Composable internal fun HomeSearchGlyph()=PaperGlyph("search",LocalContentColor.current)

@Composable internal fun GlassRemoveConfirmation(enabled:Boolean,titles:List<String> = emptyList(),dismiss:()->Unit,remove:()->Unit) {
 val c=glassColors();val backdrop=LocalGlassBackdrop.current
 Dialog(onDismissRequest=dismiss) {
  Column(Modifier.widthIn(max=360.dp).fillMaxWidth().softGlass(RoundedCornerShape(28.dp),c,paintBackground=backdrop==null)
   .refractNav(backdrop,c,backdrop?.frameSignal?:{0L},cornerDp=28f)
   .testTag("remove-shelf-confirm").padding(horizontal=24.dp).padding(top=24.dp,bottom=14.dp)) {
   val danger=MaterialTheme.colorScheme.error
   PaperGlyph("trash",danger)
   Spacer(Modifier.height(8.dp))
   DisplayText("移出书架？",color=c.ink,style=MaterialTheme.typography.headlineSmall)
   if(titles.isNotEmpty())DisplayText(titles.take(3).joinToString("、")+if(titles.size>3)" 等 ${titles.size} 本" else "",
    color=c.muted,fontSize=13.sp,maxLines=2,overflow=androidx.compose.ui.text.style.TextOverflow.Ellipsis,modifier=Modifier.padding(top=8.dp))
   Row(Modifier.fillMaxWidth().padding(top=16.dp),horizontalArrangement=Arrangement.End,verticalAlignment=Alignment.CenterVertically) {
    TextButton(onClick=dismiss,colors=ButtonDefaults.textButtonColors(contentColor=c.muted),modifier=Modifier.heightIn(min=48.dp)){PaperSmallAction("取消")}
    Spacer(Modifier.width(8.dp))
    TextButton(onClick=remove,enabled=enabled,colors=ButtonDefaults.textButtonColors(contentColor=danger),
     modifier=Modifier.heightIn(min=48.dp).clip(RoundedCornerShape(PaperSpec.SmallRadius)).background(danger.copy(alpha=.10f)).testTag("confirm-remove-shelf")){PaperSmallAction("移除")}
   }
  }
 }
}
