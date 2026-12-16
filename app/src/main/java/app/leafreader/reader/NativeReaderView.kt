package app.leafreader.reader

import android.content.Context
import android.os.Build
import android.graphics.Canvas
import android.graphics.Paint
import android.text.TextPaint
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.View
import android.view.ViewConfiguration
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import android.view.RoundedCorner
import android.view.accessibility.AccessibilityNodeInfo
import androidx.lifecycle.findViewTreeLifecycleOwner
import app.leafreader.text.ChineseDisplay
import app.leafreader.text.TextProjection
import app.leafreader.data.ReaderSettings
import app.leafreader.data.ChapterGraphic

data class Paper(val background: Int, val ink: Int, val muted: Int)
val papers = listOf(
    Paper(0xFFF3EBDD.toInt(), 0xFF302A24.toInt(), 0xFF82776B.toInt()),
    Paper(0xFFFAFAF7.toInt(), 0xFF292C2A.toInt(), 0xFF7D827D.toInt()),
    Paper(0xFFE0EADC.toInt(), 0xFF2C382E.toInt(), 0xFF74816F.toInt()),
    Paper(0xFF202522.toInt(), 0xFFBFC5BA.toInt(), 0xFF7D897E.toInt()),
    Paper(0xFFDAC8A7.toInt(), 0xFF38291D.toInt(), 0xFF51442F.toInt())
)

/** Native Android text layout; no HTML/WebView or bitmap page rendering. */
class NativeReaderView @JvmOverloads constructor(context: Context, attrs: AttributeSet? = null) : View(context, attrs) {
    var onBoundary: (Int) -> Unit = {}
    var onBeforeTurn: () -> Boolean = {true}
    var onMenu: () -> Unit = {}
    var onPosition: (Int) -> Unit = {}
    var onVisualPosition: (Int, String?) -> Unit = { offset, _ -> onPosition(offset) }
    var onPage: (Int, Int) -> Unit = { _, _ -> }
    internal var onShelfProgress: ((Int,String?,ReadingProgressSnapshot)->Unit)?=null
    internal fun emitShelfProgress() {
        if(visualPages.isNotEmpty() && geometry!=null)
            onShelfProgress?.invoke(anchor,graphicAnchor,displayedProgress)
    }
    private val density = resources.displayMetrics.density
    private val paint = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val chrome = TextPaint(Paint.ANTI_ALIAS_FLAG)
    private val rasterPaint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG)
    private val rasterBounds = android.graphics.RectF()
    private val footer = ReaderFooter()
    internal var footerPlacement: FooterPlacement? = null; private set
    private var document = ""
    private val converter=ChineseDisplay.converter(context)
    private var projection=converter.project("")
    private var graphics = emptyList<ChapterGraphic>()
    private var graphicAnchor: String? = null
    private var imageOnly = false
    private var fixedPdf = false
    private var pdfZoom = 1f
    private var pdfShiftX = 0f
    private var pdfShiftY = 0f
    private var pdfMotion = false
    private var pdfLastX = 0f
    private var pdfLastY = 0f
    private val pdfScaler = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            val area=geometry ?: return false
            val old=pdfZoom
            pdfZoom=(pdfZoom*detector.scaleFactor).coerceIn(1f,4f)
            val x=detector.focusX-(area.left+area.right)/2
            val y=detector.focusY-(area.top+area.bottom)/2
            pdfShiftX=x+(pdfShiftX-x)*(pdfZoom/old)
            pdfShiftY=y+(pdfShiftY-y)*(pdfZoom/old)
            clampPdfPan()
            invalidate()
            return true
        }
    }).apply { isQuickScaleEnabled=false; isStylusScaleEnabled=false }
    private fun clampPdfPan() {
        val area=geometry ?: return
        val bitmap=visualPages.getOrNull(pageIndex)?.graphic?.bitmap ?: return
        val width=area.right-area.left; val height=area.bottom-area.top
        val fit=minOf(width/bitmap.width,height/bitmap.height)*pdfZoom
        val x=((bitmap.width*fit-width)/2).coerceAtLeast(0f)
        val y=((bitmap.height*fit-height)/2).coerceAtLeast(0f)
        pdfShiftX=pdfShiftX.coerceIn(-x,x)
        pdfShiftY=pdfShiftY.coerceIn(-y,y)
    }
    private data class VisualPage(val data: ChapterLayout? = null, val textPage: TextPage? = null,
        val base: Int = 0, val graphic: ChapterGraphic? = null, val projection:TextProjection?=null) {
        val start: Int get() = graphic?.offset ?: (projection?.sourceOffset(base+textPage!!.start) ?: (base+textPage!!.start))
        val end: Int get() = graphic?.offset ?: (projection?.sourceOffset(base+textPage!!.end) ?: (base+textPage!!.end))
    }
    private var visualPages = emptyList<VisualPage>()
    private var label = ""
    private var sourceNote = "BookHub · 本机进度"
    private var revision = -1
    private var settings = ReaderSettings()
    private var anchor = 0
    private var chapterLayout: ChapterLayout? = null
    private var pageIndex = 0
    private var chapterIndex = -1
    private var chapterCount = 0
    private var chaptersComplete = false
    private var chapterLengths: List<Int>? = null
    private var systemStatus = ReadingStatusSnapshot("—", "—")
    private var statusProvider: ReadingStatusProvider? = null
    private var geometry: ReaderGeometry? = null
    internal val currentGeometry: ReaderGeometry? get() = geometry
    internal val currentLayout: ChapterLayout? get() = chapterLayout
    internal val currentGraphicId: String? get() = graphicAnchor
    internal val visualTextRanges: List<IntRange> get() = visualPages.filter { it.graphic==null }.map { it.start until it.end }
    internal var layoutPasses: Int = 0; private set
    private fun sp(value: Float) = android.util.TypedValue.applyDimension(android.util.TypedValue.COMPLEX_UNIT_SP, value, resources.displayMetrics)
    val currentOffset: Int get() = anchor
    val currentPage: Int get() = pageIndex
    val pageCount: Int get() = visualPages.size
    internal val displayedProgress: ReadingProgressSnapshot get() {
        if(visualPages.isEmpty() || geometry==null)return ReadingProgressSnapshot(null,null)
        val length=if(imageOnly)pageCount else document.length+graphics.size
        val end=if(pageIndex==visualPages.lastIndex)length else if(imageOnly)pageIndex+1
            else (visualPages.getOrNull(pageIndex)?.end?:0)+visualPages.take(pageIndex+1).count{it.graphic!=null}
        return ReadingProgress.calculate(end,length,chapterIndex,chapterCount,chaptersComplete,chapterLengths)
    }
    private fun visiblePageNumbers(): Pair<Int, Int>? = when {
        visualPages.isEmpty() || geometry == null -> null
        fixedPdf -> if (chapterIndex in 0 until chapterCount) (chapterIndex + 1) to chapterCount else null
        else -> (pageIndex + 1) to pageCount
    }
    internal val compactProgressLabel:String get() {
        val page = visiblePageNumbers()?.let { (current, total) -> "$current/$total" } ?: "—/—"
        return "$page · ${displayedProgress.compactBookLabel}"
    }

    init {
        isFocusable = true
        isClickable = true
        importantForAccessibility = IMPORTANT_FOR_ACCESSIBILITY_YES
        setLayerType(LAYER_TYPE_SOFTWARE, null)
    }

    fun bind(text: String, title: String, offset: Int, version: Int, config: ReaderSettings, provenance: String = "BookHub · 本机进度",
        images: List<ChapterGraphic> = emptyList(), imageId: String? = null, onlyImages: Boolean = false, pdfPage:Boolean = false) {
        val changed = text != document || version != revision || images != graphics || pdfPage != fixedPdf
        val safe = config.normalized()
        val reflow = changed || !safe.sameLayoutAs(settings)
        if (changed) {
            document = text
            projection=converter.project(text,images.map{it.offset})
            anchor = offset.coerceIn(0, (text.length - 1).coerceAtLeast(0))
            revision = version
            graphics=images;graphicAnchor=imageId;imageOnly=onlyImages
            fixedPdf=pdfPage; pdfZoom=1f; pdfShiftX=0f; pdfShiftY=0f
        }
        this.label = converter.convert(title)
        sourceNote = provenance
        settings = safe
        paint.color = papers[settings.palette].ink
        if (reflow) rebuild() else invalidate()
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) { rebuild() }

    fun updateProgressContext(index: Int, count: Int, complete: Boolean, lengths: List<Int>?) {
        if (index == chapterIndex && count == chapterCount && complete == chaptersComplete && lengths == chapterLengths) return
        chapterIndex = index; chapterCount = count; chaptersComplete = complete; chapterLengths = lengths?.toList()
        reportPage(); invalidate()
    }

    override fun onAttachedToWindow() {
        super.onAttachedToWindow()
        statusProvider?.close()
        statusProvider = findViewTreeLifecycleOwner()?.lifecycle?.let { lifecycle ->
            ReadingStatusProvider(context, lifecycle, onChanged = ::updateSystemStatus)
        }
    }
    override fun onDetachedFromWindow() {
        cancelTouch()
        statusProvider?.close(); statusProvider = null
        super.onDetachedFromWindow()
    }
    internal fun updateSystemStatus(value: ReadingStatusSnapshot) { systemStatus = value; updateDescription(); invalidate() }

    private fun rebuild() {
        cancelTouch()
        if (width <= 0 || height <= 0 || document.isEmpty()) {
            visualPages=emptyList();chapterLayout=null;geometry=null;footerPlacement=null;pageIndex=0;reportPage();invalidate();return
        }
        val area = ReaderGeometry.calculate(width, height, density, sp(settings.fontSp), settings, minOf(sp(11f), 14 * density))
        geometry = area
        paint.textSize = area.fontPx
        paint.color = papers[settings.palette].ink
        paint.typeface = android.graphics.Typeface.create("serif", android.graphics.Typeface.NORMAL)
        chapterLayout = NativePaginator.layout(projection.text, paint, area.textWidth, area.textHeight, settings.lineSpacing, area.paragraphGapPx)
        if(graphics.isEmpty()) visualPages=chapterLayout!!.map.pages.map { VisualPage(chapterLayout,it,projection=projection) }
        else {
            val pages=mutableListOf<VisualPage>();var start=0
            fun textPages(end: Int) {
                if(end>start && !imageOnly && document.substring(start,end).isNotBlank()) {
                    val displayStart=projection.displayOffset(start);val displayEnd=projection.displayOffset(end)
                    val layout=NativePaginator.layout(projection.text.substring(displayStart,displayEnd),paint,area.textWidth,area.textHeight,settings.lineSpacing,area.paragraphGapPx,start==0)
                    pages += layout.map.pages.map { VisualPage(layout,it,displayStart,projection=projection) }
                }
                start=end
            }
            for(graphic in graphics.sortedBy { it.offset }) {
                textPages(graphic.offset.coerceIn(start,document.length));pages += VisualPage(graphic=graphic)
            }
            textPages(document.length);visualPages=pages
        }
        layoutPasses++
        pageIndex = graphicAnchor?.let { key -> visualPages.indexOfFirst { it.graphic?.id==key }.takeIf { it>=0 } }
            ?: visualPages.indexOfFirst { it.graphic==null && anchor>=it.start && anchor<it.end }.takeIf { it>=0 }
            ?: visualPages.indexOfLast { it.start<=anchor }.coerceAtLeast(0)
        reportPage()
        invalidate()
    }

    private fun reportPage() {
        onPage(if(pageCount>0)pageIndex+1 else 0,pageCount)
        updateDescription()
        emitShelfProgress()
    }
    private fun updateDescription() {
        contentDescription = visualPages.getOrNull(pageIndex)?.let { p ->
            val numbers = visiblePageNumbers()?.let { (current, total) -> "，第 $current 页，共 $total 页" }.orEmpty()
            "$label$numbers。" + (p.graphic?.description?.let{converter.convert(it)} ?: projection.text.substring(p.base+p.textPage!!.start,p.base+p.textPage!!.end)) +
                "。${systemStatus.timeLabel}，电量${systemStatus.batteryLabel}"
        } ?: label
    }

    fun turn(direction: Int) {
        if(visualPages.isEmpty() || !onBeforeTurn()) return
        val next = pageIndex + direction
        if (next !in visualPages.indices) { onBoundary(direction); return }
        pageIndex = next
        anchor = visualPages[next].start.coerceIn(0,document.lastIndex.coerceAtLeast(0))
        if(anchor>0 && Character.isLowSurrogate(document[anchor])) anchor--
        graphicAnchor=visualPages[next].graphic?.id
        onVisualPosition(anchor,graphicAnchor)
        reportPage()
        invalidate()
        sendAccessibilityEvent(android.view.accessibility.AccessibilityEvent.TYPE_VIEW_SCROLLED)
    }

    override fun onDraw(canvas: Canvas) {
        val paper = papers[settings.palette]
        canvas.drawColor(paper.background)
        if (settings.palette == 4) KraftPaperTexture.draw(canvas, resources, width, height)
        val area = geometry ?: return
        chrome.color = paper.muted; chrome.textSize = minOf(sp(11f), 14*density)
        if (area.showChrome) {
            val padding = maxOf(area.left, minOf(maxOf(18*density, roundedRadius(false)+4*density), width*.28f))
            val maxLabel = android.text.TextUtils.ellipsize(label, chrome, (width-2*padding).coerceAtLeast(1f), android.text.TextUtils.TruncateAt.END).toString()
            canvas.drawText(maxLabel, padding, 4*density-chrome.fontMetrics.ascent, chrome)
        }
        val visual=visualPages.getOrNull(pageIndex) ?: return
        if(visual.graphic!=null) {
            val bitmap=visual.graphic.bitmap
            if(fixedPdf)clampPdfPan()
            val scale=minOf((area.right-area.left)/bitmap.width,(area.bottom-area.top)/bitmap.height)*(if(fixedPdf)pdfZoom else 1f)
            val w=bitmap.width*scale;val h=bitmap.height*scale
            val left=area.left+(area.right-area.left-w)/2+pdfShiftX;val top=area.top+(area.bottom-area.top-h)/2+pdfShiftY
            canvas.save();canvas.clipRect(area.left,area.top,area.right,area.bottom)
            rasterBounds.set(left,top,left+w,top+h)
            canvas.drawBitmap(bitmap,null,rasterBounds,rasterPaint);canvas.restore()
        } else {
        val data = visual.data ?: return
        val page = visual.textPage ?: return
        for (line in page.firstContentLine..page.lastContentLine) {
            val glyphHeight = data.lineBottom(line) - data.lineTop(line)
            if (glyphHeight <= 0) continue
            val lineY = area.top + data.lineTop(line) - data.lineTop(page.firstContentLine)
            canvas.save()
            canvas.clipRect(area.left, lineY, area.right, minOf(lineY + glyphHeight, area.bottom))
            canvas.translate(area.left, lineY - data.layout.getLineTop(line))
            data.layout.draw(canvas)
            canvas.restore()
        }
        }
        // The passive status row is always outside the rectangle used to paginate the body.
        val leftText = compactProgressLabel
        footerPlacement = footer.draw(canvas, width, height, area.footerTop, density, minOf(sp(11f),14*density),
            roundedRadius(true), leftText, systemStatus, chrome, paper.ink)
    }

    private fun roundedRadius(bottom: Boolean): Float {
        if (Build.VERSION.SDK_INT < 31) return 0f
        val insets = rootWindowInsets ?: return 0f
        return maxOf(insets.getRoundedCorner(if (bottom) RoundedCorner.POSITION_BOTTOM_LEFT else RoundedCorner.POSITION_TOP_LEFT)?.radius ?: 0,
            insets.getRoundedCorner(if (bottom) RoundedCorner.POSITION_BOTTOM_RIGHT else RoundedCorner.POSITION_TOP_RIGHT)?.radius ?: 0).toFloat()
    }

    private var pageInput=true
    private var menuInput=true
    fun setReadingInput(pageTurns:Boolean,menuClicks:Boolean) {
        if(pageInput==pageTurns && menuInput==menuClicks)return
        cancelTouch();pageInput=pageTurns;menuInput=menuClicks
    }
    private val gestures = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent) = true
        override fun onSingleTapUp(e: MotionEvent): Boolean {
            when {
                pageInput && e.x < width * .28f -> turn(-1)
                pageInput && e.x > width * .72f -> turn(1)
                menuInput && e.x >= width*.28f && e.x <= width*.72f -> performClick()
            }
            return true
        }
    })
    private val touchSlop=ViewConfiguration.get(context).scaledTouchSlop.toFloat()
    private val swipeDistance=maxOf(24*density,touchSlop*2)
    private var touchActive=false
    private var tapActive=false
    private var moved=false
    private var axis=0 // 0 undecided, 1 horizontal, 2 vertical; intent locks for the entire gesture.
    private var pointerId=-1
    private var downX=0f
    private var downY=0f
    private var parentHeld=false
    private val windowLocation=IntArray(2)
    private val rootLocation=IntArray(2)
    private fun interiorStart(x:Float):Boolean {
        val root=rootView
        getLocationInWindow(windowLocation);root.getLocationInWindow(rootLocation)
        val left=(windowLocation[0]-rootLocation[0]).toFloat()
        val insets=ViewCompat.getRootWindowInsets(this)?.getInsets(
            WindowInsetsCompat.Type.systemGestures() or WindowInsetsCompat.Type.mandatorySystemGestures())
        return ReaderTouchBounds.interior(width.toFloat(),maxOf(root.width.toFloat(),width+left),left,
            (insets?.left?:0).toFloat(),(insets?.right?:0).toFloat(),24*density).contains(x)
    }
    private fun cancelTap(event:MotionEvent?=null) {
        if(!tapActive)return
        val now=android.os.SystemClock.uptimeMillis()
        val cancel=if(event!=null)MotionEvent.obtain(event).apply{action=MotionEvent.ACTION_CANCEL}
            else MotionEvent.obtain(now,now,MotionEvent.ACTION_CANCEL,downX,downY,0)
        gestures.onTouchEvent(cancel);cancel.recycle();tapActive=false
    }
    private fun cancelTouch() {
        cancelTap();touchActive=false;pointerId=-1;axis=0;moved=false;pdfMotion=false
        if(parentHeld){parent?.requestDisallowInterceptTouchEvent(false);parentHeld=false}
    }
    private fun motion(x:Float,y:Float,event:MotionEvent) {
        val dx=kotlin.math.abs(x-downX);val dy=kotlin.math.abs(y-downY)
        if(dx*dx+dy*dy>touchSlop*touchSlop){moved=true;cancelTap(event)}
        if(axis==0 && moved) {
            if(dy>=dx)axis=2
            else if(dx>=dy*1.35f) {
                axis=1
                if(pageInput){parent?.requestDisallowInterceptTouchEvent(true);parentHeld=true}
            }
        }
    }
    private fun motion(event:MotionEvent):Boolean {
        val index=event.findPointerIndex(pointerId)
        if(index<0){cancelTouch();return false}
        for(i in 0 until event.historySize)motion(event.getHistoricalX(index,i),event.getHistoricalY(index,i),event)
        motion(event.getX(index),event.getY(index),event);return true
    }
    @android.annotation.SuppressLint("ClickableViewAccessibility") // Tap detector performs click; accessibility has explicit page actions.
    override fun onTouchEvent(event:MotionEvent):Boolean {
        if(event.actionMasked==MotionEvent.ACTION_DOWN) {
            cancelTouch()
            // Never accept the down from either system edge. No gesture exclusion rectangles are installed.
            if((!pageInput && !menuInput) || event.pointerCount!=1 || !interiorStart(event.x))return false
            touchActive=true;tapActive=true;pointerId=event.getPointerId(0);downX=event.x;downY=event.y
            if(fixedPdf && pageInput)pdfScaler.onTouchEvent(event)
            gestures.onTouchEvent(event);return true
        }
        if(!touchActive)return false
        if(fixedPdf && pageInput) {
            pdfScaler.onTouchEvent(event)
            if(event.actionMasked==MotionEvent.ACTION_POINTER_DOWN) {
                pdfMotion=true;cancelTap(event)
                parent?.requestDisallowInterceptTouchEvent(true);parentHeld=true
            }
            if(event.actionMasked==MotionEvent.ACTION_MOVE && event.pointerCount==1 && pdfZoom>1f) {
                val dx=event.x-downX; val dy=event.y-downY
                if(!pdfMotion && dx*dx+dy*dy>touchSlop*touchSlop) {
                    pdfMotion=true;pdfLastX=downX;pdfLastY=downY;cancelTap(event)
                    parent?.requestDisallowInterceptTouchEvent(true);parentHeld=true
                }
                if(pdfMotion) {
                    pdfShiftX+=event.x-pdfLastX;pdfShiftY+=event.y-pdfLastY
                    pdfLastX=event.x;pdfLastY=event.y;clampPdfPan();invalidate()
                }
            }
            if(pdfMotion) {
                when(event.actionMasked) {
                    MotionEvent.ACTION_POINTER_UP -> {
                        val remaining=if(event.actionIndex==0)1 else 0
                        pdfLastX=event.getX(remaining);pdfLastY=event.getY(remaining)
                    }
                    MotionEvent.ACTION_UP,MotionEvent.ACTION_CANCEL->cancelTouch()
                }
                return true
            }
        }
        when(event.actionMasked) {
            MotionEvent.ACTION_CANCEL,MotionEvent.ACTION_POINTER_DOWN,MotionEvent.ACTION_POINTER_UP->{cancelTouch();return true}
            MotionEvent.ACTION_MOVE->{if(motion(event) && tapActive)gestures.onTouchEvent(event);return true}
            MotionEvent.ACTION_UP->{
                if(!motion(event))return false
                val index=event.findPointerIndex(pointerId)
                val dx=event.getX(index)-downX;val dy=event.getY(index)-downY
                val direction=if(pageInput && moved && axis==1 && kotlin.math.abs(dx)>=swipeDistance && kotlin.math.abs(dx)>=kotlin.math.abs(dy)*1.35f)if(dx<0)1 else -1 else 0
                if(tapActive)gestures.onTouchEvent(event)
                cancelTouch() // Retire the gesture before callbacks can load another chapter or replace this view.
                if(direction!=0)turn(direction)
                return true
            }
        }
        return true
    }
    override fun performClick():Boolean {if(!menuInput)return false;super.performClick();onMenu();return true}
    override fun onKeyDown(keyCode:Int,event:KeyEvent?):Boolean {
        if(!pageInput)return super.onKeyDown(keyCode,event)
        return when(keyCode) {
            KeyEvent.KEYCODE_DPAD_RIGHT,KeyEvent.KEYCODE_VOLUME_DOWN->{turn(1);true}
            KeyEvent.KEYCODE_DPAD_LEFT,KeyEvent.KEYCODE_VOLUME_UP->{turn(-1);true}
            else->super.onKeyDown(keyCode,event)
        }
    }
    override fun onInitializeAccessibilityNodeInfo(info: AccessibilityNodeInfo) {
        super.onInitializeAccessibilityNodeInfo(info)
        info.className = "android.widget.TextView"
        val progress = displayedProgress
        val progressDescription = if (fixedPdf) "全书 ${progress.compactBookLabel}"
            else "${progress.chapterLabel}，${progress.bookLabel}"
        info.contentDescription = "$contentDescription，$progressDescription，时间 ${systemStatus.timeLabel}，电量 ${systemStatus.batteryLabel}"
        info.isScrollable = pageInput
        if(pageInput) {
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_FORWARD)
            info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_SCROLL_BACKWARD)
        }
        info.addAction(AccessibilityNodeInfo.AccessibilityAction.ACTION_CLICK)
    }
    override fun performAccessibilityAction(action: Int, arguments: android.os.Bundle?): Boolean = when (action) {
        AccessibilityNodeInfo.ACTION_SCROLL_FORWARD -> { if(pageInput){turn(1);true}else false }
        AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD -> { if(pageInput){turn(-1);true}else false }
        else -> super.performAccessibilityAction(action, arguments)
    }
}
