package app.leafreader

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts

import androidx.compose.ui.platform.LocalContext

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.compose.BackHandler
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.horizontalScroll
import androidx.compose.ui.graphics.Brush
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag as coverSemanticsTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.leafreader.data.*
import app.leafreader.reader.*
import app.leafreader.offline.OfflineDownloads
import app.leafreader.offline.OfflineUsageFormatting
import app.leafreader.offline.OfflineStatus
import app.leafreader.offline.OfflineEvents
import kotlinx.coroutines.delay
import kotlinx.coroutines.CancellationException

internal val SavedBookIdentity = androidx.compose.ui.semantics.SemanticsPropertyKey<String>("SavedBookIdentity")

private val Cream = Color(0xFFF7F3EB)
private val Ink = Color(0xFF2F302A)
private val Muted = Color(0xFF807D71)
private val Vermilion = Color(0xFFA94435)
private val HomePaper = Color(0xFFFCFBF8)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(colorScheme = if(androidx.compose.foundation.isSystemInDarkTheme())darkColorScheme(primary=Color(0xFFF0A08A),onPrimary=Color(0xFF3A130A),background=Color(0xFF141B18),surface=Color(0xFF1C2521),onBackground=Color(0xFFECEFE8),onSurface=Color(0xFFECEFE8),surfaceContainer=Color(0xFF25302B)) else lightColorScheme(primary = Color(0xFFA8432F), onPrimary=Color(0xFFFFF8F2), background = Color(0xFFF6F3EC), surface = Color(0xFFFFFDF8),
                onBackground = Color(0xFF26302B), onSurface = Color(0xFF26302B), surfaceContainer = Color(0xFFEFEAE0))) {
                val vm: ReaderViewModel = viewModel(factory=object:androidx.lifecycle.ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T:androidx.lifecycle.ViewModel> create(modelClass:Class<T>):T =
                        app.leafreader.sync.ShelfSyncRuntime.get(application).let{runtime->ReaderViewModel(application,sessionVault=runtime.vault,offlineRuntime=runtime.downloads,automaticShelfSync=runtime,independentSources=listOf(GutenbergSource(application)))} as T
                })
                ReaderApp(vm) { immersive, dark ->
                    WindowCompat.getInsetsController(window, window.decorView).apply {
                        systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                        isAppearanceLightStatusBars = !dark; isAppearanceLightNavigationBars = !dark
                        if (immersive) hide(WindowInsetsCompat.Type.systemBars()) else show(WindowInsetsCompat.Type.systemBars())
                    }
                }
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ReaderApp(vm: ReaderViewModel, bars: (Boolean, Boolean) -> Unit = { _, _ -> }) {
    val state by vm.ui.collectAsStateWithLifecycle()
    val visualContext=androidx.compose.ui.platform.LocalContext.current
    val visualPrefs=remember(visualContext){visualContext.getSharedPreferences("visual-effects-v1",android.content.Context.MODE_PRIVATE)}
    var navRefraction by remember(visualPrefs){mutableStateOf(visualPrefs.getBoolean("nav-refraction",true))}
    var gridShelf by remember(visualPrefs){mutableStateOf(visualPrefs.getBoolean("paper-shelf-grid",false))}
    var homeAccent by remember(visualPrefs) { mutableStateOf(HomeAccent.fromId(visualPrefs.getString("home-accent", null))) }
    var detailId by rememberSaveable { mutableStateOf<String?>(null) }
    var directoryId by rememberSaveable { mutableStateOf<String?>(null) }
    var menu by rememberSaveable { mutableStateOf(false) }
    var sheet by rememberSaveable { mutableStateOf<String?>(null) }
    var lastDayPaper by remember(visualPrefs){mutableIntStateOf(visualPrefs.getInt("last-day-paper",0).takeIf{it in papers.indices && it!=3}?:0)}
    var hiddenCleaner by rememberSaveable { mutableStateOf(false) }
    val offlineEnabled=vm.offlineSourceEnabled()
    var hiddenClearTarget by remember(state.connectionRevision,offlineEnabled){mutableStateOf<Book?>(null)}
    var addOpds by rememberSaveable{mutableStateOf(false)}
    var addLegado by rememberSaveable{mutableStateOf(false)}
    var sourceManager by rememberSaveable{mutableStateOf<String?>(null)}
    var sourceInfo by rememberSaveable { mutableStateOf(false) }
    var downloadId by rememberSaveable { mutableStateOf<String?>(null) }
    var clearDownloadId by rememberSaveable { mutableStateOf<String?>(null) }
    val shelfListState=rememberLazyListState()
    val managementListState=rememberLazyListState()
    val findListState=rememberLazyListState()
    val settingsScrollState=rememberScrollState()
    var findSearch by rememberSaveable(state.connectionRevision,state.catalogId) { mutableStateOf(state.query) }
    var displayedConnectionRevision by rememberSaveable { mutableIntStateOf(state.connectionRevision) }
    LaunchedEffect(state.connectionRevision) {
        if (state.connectionRevision > 0) { sourceInfo = false; detailId = null; directoryId = null;downloadId=null;clearDownloadId=null }
        if(displayedConnectionRevision!=state.connectionRevision) {shelfListState.scrollToItem(0);findListState.scrollToItem(0);displayedConnectionRevision=state.connectionRevision}
    }
    val reading = state.book != null
    val managing=state.shelfManaging
    val selectedKeys=state.shelfSelection
    var batchDownloadKeys by rememberSaveable(state.connectionRevision,state.topTab,reading) { mutableStateOf<List<String>?>(null) }
    var removeKeys by rememberSaveable(state.connectionRevision,state.topTab,reading) { mutableStateOf<List<String>?>(null) }
    val selected=state.shelfBooks.filter{it.key in selectedKeys}
    val snackbar=remember{SnackbarHostState()}
    val localPicker=rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if(uri!=null)vm.importLocalBook(uri)
    }
    LaunchedEffect(state.localImportFeedback) {
        state.localImportFeedback?.let { message -> snackbar.showSnackbar(message);vm.consumeLocalImportFeedback(message) }
    }
    LaunchedEffect(state.membershipFeedback){state.membershipFeedback?.let{message->snackbar.showSnackbar(message);vm.consumeMembershipFeedback(message)}}
    val offlineRevision by OfflineEvents.revision.collectAsStateWithLifecycle()
    LaunchedEffect(state.connectionRevision,offlineEnabled,state.topTab,reading) {
        if(!offlineEnabled || state.topTab!="settings" || reading){hiddenCleaner=false;hiddenClearTarget=null}
    }
    val allBooks = (state.shelfBooks + state.books).distinctBy { it.key }
    val detail = allBooks.find { it.key == detailId }
    val directory = allBooks.find { it.key == directoryId }
    val read: (Book, DirectoryEntry?) -> Unit = { book, entry ->
        detailId = null; directoryId = null; sheet = null; menu = false
        vm.open(book, entry?.chapterId, chapterOffset = entry?.offset)
    }
    val homeDark=glassColors().dark
    LaunchedEffect(reading, menu, sheet, state.settings.palette,homeDark) { bars(reading && !menu && sheet == null, if(reading)state.settings.palette == 3 else homeDark) }
    BackHandler(managing || reading || detail != null || directory != null || state.topTab != "shelf") {
        when { managing -> vm.endShelfManagement(); sheet != null -> sheet = null; menu -> menu = false; reading -> vm.backToShelf(); directory != null -> directoryId = null; detail != null -> detailId = null; state.topTab=="find" && state.catalogCanBack -> vm.catalogBack(); else -> vm.selectTab("shelf") }
    }
    val glassFrame:()->Long={shelfListState.firstVisibleItemIndex.toLong()*1000003+shelfListState.firstVisibleItemScrollOffset+findListState.firstVisibleItemIndex.toLong()*1000033+findListState.firstVisibleItemScrollOffset+settingsScrollState.value}
    CompositionLocalProvider(LocalHomeAccent provides homeAccent) {
    PaperNativeTheme {
    GlassScene(navRefraction && !managing && !reading && detail==null && directory==null,glassFrame,
        motionSample={when(state.topTab){"shelf"->glassMotionSample("shelf",shelfListState);"find"->glassMotionSample("find",findListState);else->glassMotionSample("settings",settingsScrollState)}}) {
    Surface(Modifier.fillMaxSize(), color = HomeCanvas,contentColor=HomeInk) {
        when {
            reading && sheet=="toc" && state.book!=null ->
                DirectoryScreen(state.book!!,vm,{sheet=null}){ entry -> read(state.book!!,entry) }
            reading -> ReadingScreen(state, vm, menu, { menu = !menu }, { sheet = it },sheet!=null) {
                val selectedPaper=state.settings.palette
                if(selectedPaper!=3){lastDayPaper=selectedPaper;visualPrefs.edit().putInt("last-day-paper",lastDayPaper).apply()}
                vm.settings(state.settings.copy(palette=if(selectedPaper==3)lastDayPaper else 3))
            }
            directory != null -> DirectoryScreen(directory, vm, { directoryId = null }) { id -> read(directory, id) }
            detail != null -> BookDetails(detail, vm, { detailId = null }, { directoryId = detail.key },{downloadId=it.key},{clearDownloadId=it.key}) { read(detail, null) }
            managing && state.topTab=="shelf" -> Scaffold(
                modifier=Modifier.fillMaxSize().testTag("shelf-management-screen"),
                containerColor=HomeCanvas,contentWindowInsets=WindowInsets.safeDrawing,snackbarHost={SnackbarHost(snackbar)},
                bottomBar={PaperBatchBar(selected.isNotEmpty(),selected.any(vm::downloadsAvailable),
                    {batchDownloadKeys=selected.map{it.key}},{removeKeys=selected.map{it.key}})}
            ) { padding ->
                Shelf(state,vm,Modifier.padding(padding),managementListState,{}, {},true,selectedKeys,
                    manage={},exit=vm::endShelfManagement,toggle=vm::toggleShelfSelection,selectAll=vm::selectAllShelf,
                    importLocal={})
            }
            else -> RefractionHomeScaffold(state.topTab,vm::selectTab,navRefraction,
                frameSignal=glassFrame,snackbar={SnackbarHost(snackbar)}) { padding ->
                val direction=androidx.compose.ui.platform.LocalLayoutDirection.current
                val body=Modifier.padding(start=padding.calculateStartPadding(direction),top=padding.calculateTopPadding(),end=padding.calculateEndPadding(direction))
                val bottom=padding.calculateBottomPadding()
                when(state.topTab) {
                    "settings" -> HomeSettings(state,vm,body,settingsScrollState,{hiddenCleaner=true},source={sourceInfo=true},addCatalog={sourceManager="opds"},addRules={sourceManager="legado"},bottomSpace=bottom,refraction=navRefraction,refractionChange={navRefraction=it;visualPrefs.edit().putBoolean("nav-refraction",it).apply()},
                        homeAccent=homeAccent,accentChange={homeAccent=it;visualPrefs.edit().putString("home-accent",it.id).apply()})
                    "find" -> FindBooks(state,vm,body,findListState,findSearch,{findSearch=it;vm.clearSearch()},{detailId=it.key},{vm.addToShelf(it)},bottomSpace=bottom)
                    else -> Shelf(state,vm,body,shelfListState,{read(it,null)},{detailId=it.key},false,emptySet(),
                        manage=vm::manageShelf,exit=vm::endShelfManagement,toggle=vm::toggleShelfSelection,selectAll=vm::selectAllShelf,
                        importLocal={localPicker.launch(arrayOf("application/epub+zip","application/pdf"))},bottomSpace=bottom,
                        grid=gridShelf,changeGrid={gridShelf=!gridShelf;visualPrefs.edit().putBoolean("paper-shelf-grid",gridShelf).apply()})
                }
            }
        }
    }
    if (sheet == "settings" || sheet == "paper") ModalBottomSheet(onDismissRequest = { sheet = null },
        sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),containerColor = MaterialTheme.colorScheme.surface,contentColor=HomeInk,
        dragHandle={BottomSheetDefaults.DragHandle(width=36.dp,height=4.dp,color=HomeLine)}) {
        if(sheet=="paper")Column(Modifier.fillMaxWidth().padding(horizontal=20.dp).padding(bottom=20.dp)) {
            DisplayText("纸张",style=MaterialTheme.typography.headlineSmall)
            ReaderPaperChoices(state.settings,vm::settings)
        } else ReaderControls(state.settings, vm::settings)
    }
    if(hiddenCleaner && offlineEnabled)HiddenCopyCleaner(state,vm,{hiddenCleaner=false}) { hiddenClearTarget=it }
    if(addOpds)OpdsSubscriptionDialog(state,vm){addOpds=false}
    sourceManager?.let{kind->
        val providers=vm.publicSources().filter{if(kind=="opds")it is OpdsSource else it is LegadoSource}
        SourceManagement(kind,providers,{sourceManager=null},add={sourceManager=null;if(kind=="opds")addOpds=true else addLegado=true},open={id->sourceManager=null;vm.selectCatalog(id);vm.selectTab("find")})
    }
    if(addLegado)LegadoImportScreen(state,vm){addLegado=false}
    if (sourceInfo) SourceConnectionDialog(state, vm.ownOrigin(), { vm.cancelConnection(); sourceInfo = false }, vm::connect, vm::signOut)
    allBooks.firstOrNull{it.key==downloadId}?.let { book->
        var metered by remember(book.key){mutableStateOf(false)}
        ModalBottomSheet(onDismissRequest={downloadId=null},sheetState=rememberModalBottomSheetState(skipPartiallyExpanded=true),
            containerColor=MaterialTheme.colorScheme.surface,contentColor=HomeInk,
            // The footer owns the actual bottom inset; don't add a second inset to the sheet.
            contentWindowInsets={WindowInsets(0,0,0,0)},
            dragHandle={BottomSheetDefaults.DragHandle(width=36.dp,height=4.dp,color=HomeLine)}) {
            val stateRevision=state.downloadRevision
            val cover by produceState<android.graphics.Bitmap?>(null,book.key,stateRevision,state.connectionRevision){value=vm.shelfCover(book)}
            val height=androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp*.64f
            Column(Modifier.fillMaxWidth().height(height)
                .testTag("paper-download-sheet")
                .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal+WindowInsetsSides.Bottom))) {
                Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState())
                    .padding(horizontal=PaperSpec.Gutter).testTag("paper-download-body")) {
                    DisplayText("下载整本",style=MaterialTheme.typography.headlineSmall)
                    Row(Modifier.fillMaxWidth().padding(top=10.dp,bottom=8.dp),verticalAlignment=Alignment.CenterVertically,
                        horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                        ShelfCover(book,cover,book.title)
                        Column(Modifier.weight(1f)) {
                            DisplayText(book.title,fontSize=PaperSpec.Button,fontWeight=FontWeight.SemiBold)
                            DisplayText("按当前书源下载整本，完成后可离线阅读。",fontSize=PaperSpec.Supporting,
                                color=HomeMuted,modifier=Modifier.padding(top=3.dp))
                        }
                    }
                    DownloadNetworkChoice(metered){metered=it}
                }
                Surface(Modifier.fillMaxWidth().testTag("paper-download-footer"),color=MaterialTheme.colorScheme.surface) {
                    Column {
                        HorizontalDivider(color=HomeLine,thickness=.5.dp)
                        Row(Modifier.fillMaxWidth().padding(horizontal=PaperSpec.Gutter,vertical=4.dp),
                            horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                            OutlinedButton(shape=RoundedCornerShape(PaperSpec.ButtonRadius),onClick={downloadId=null},
                                colors=ButtonDefaults.outlinedButtonColors(contentColor=HomeInk),border=androidx.compose.foundation.BorderStroke(1.dp,HomeLine),
                                modifier=Modifier.weight(1f).heightIn(min=PaperSpec.Target).testTag("paper-download-dismiss")){DisplayText("取消")}
                            Button(shape=RoundedCornerShape(PaperSpec.ButtonRadius),onClick={vm.download(book,metered);downloadId=null},
                                modifier=Modifier.weight(1f).heightIn(min=PaperSpec.Target).testTag("paper-download-confirm")){DisplayText("下载")}
                        }
                    }
                }
            }
        }
    }
    batchDownloadKeys?.let { keys ->
        val targets=state.shelfBooks.filter{it.key in keys && vm.downloadsAvailable(it)}
        var metered by remember(keys){mutableStateOf(false)}
        val revision=state.connectionRevision
        AlertDialog(onDismissRequest={batchDownloadKeys=null},modifier=Modifier.testTag("batch-download-dialog"),title={DisplayText("批量下载")},
            text={Column(Modifier.heightIn(max=minOf(360.dp,androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp*.5f)).verticalScroll(rememberScrollState())) {
                DisplayText(if(targets.any{vm.isPublicBook(it)})"选中 ${keys.size} 本，可下载 ${targets.size} 本。已有完整副本或在途任务会跳过。"else"选中 ${keys.size} 本，当前账号可下载 ${targets.size} 本。已有完整下载或在途任务会跳过。",fontSize=14.sp)
                DisplayText(targets.joinToString("、"){it.title},fontSize=12.sp,color=HomeMuted,maxLines=4,overflow=TextOverflow.Ellipsis,modifier=Modifier.padding(vertical=12.dp))
                DownloadNetworkChoice(metered){metered=it}
            }},confirmButton={TextButton(enabled=targets.isNotEmpty(),onClick={vm.downloadSelection(keys.toSet(),revision,metered);batchDownloadKeys=null}){DisplayText(if(targets.any{vm.isPublicBook(it)})"开始下载"else"加入下载队列")}},
            dismissButton={TextButton(onClick={batchDownloadKeys=null}){DisplayText("取消")}})
    }
    removeKeys?.let { keys ->
        val targets=state.shelfBooks.filter{it.key in keys};val revision=state.connectionRevision
        GlassRemoveConfirmation(targets.isNotEmpty() && targets.none{vm.membershipBusy(it)},titles=targets.map{it.title},dismiss={removeKeys=null},
            remove={vm.removeFromShelf(keys.toSet(),revision);removeKeys=null})
    }
    (hiddenClearTarget ?: allBooks.firstOrNull{it.key==clearDownloadId})?.let { book->
        val hidden=hiddenClearTarget!=null
        val revision=state.connectionRevision
        val close={hiddenClearTarget=null;clearDownloadId=null}
        AlertDialog(onDismissRequest=close,title={DisplayText("清除下载")},text={Column(Modifier.heightIn(max=androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp*.5f).verticalScroll(rememberScrollState())) {
            DisplayText(book.title,modifier=Modifier.padding(bottom=12.dp))
            DisplayText(if(hidden)"清除当前账号这本已移出书架的书的缓存、当前进度和历史恢复位置，并取消下载任务。保持已移出状态，不影响登录和其他书。" else "清除此书的本机缓存、当前阅读进度和历史恢复位置，并取消下载任务。保留书架项和登录，下次从头阅读。")
        }},confirmButton={TextButton(onClick={if(hidden)vm.clearHiddenDownload(book,revision) else vm.clearDownload(book);close()}){DisplayText("清除缓存与进度")}},dismissButton={TextButton(onClick=close){DisplayText("取消")}})
    }
    var confirmLocalChoice by remember(state.connectionRevision,state.shelfDifference?.token){mutableStateOf(false)}
    state.shelfDifference?.takeIf{state.showShelfChoice}?.let { difference ->
        val enabled=!state.shelfChoiceBusy && vm.bookHubConnected() && !state.offline
        if(!confirmLocalChoice)AlertDialog(onDismissRequest=vm::postponeShelfDifference,modifier=Modifier.testTag("shelf-difference"),title={DisplayText("书架不一致")},text={
            Column(Modifier.heightIn(max=androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp*.5f).verticalScroll(rememberScrollState())) {
                DisplayText("本机多 ${difference.addRemote.size} 本 · BookHub 多 ${difference.removeRemote.size} 本",fontSize=13.sp,color=HomeMuted)
                if(difference.skipped.isNotEmpty())DisplayText("${difference.skipped.size} 本无法识别，将跳过",fontSize=12.sp,color=HomeMuted)
                TextButton(onClick={if(difference.removeRemote.isNotEmpty())confirmLocalChoice=true else vm.chooseShelfDifference(difference.token,true)},enabled=enabled,modifier=Modifier.fillMaxWidth().testTag("shelf-choice-local")){DisplayText("以本机为准")}
                TextButton(onClick={vm.chooseShelfDifference(difference.token,false)},enabled=enabled,modifier=Modifier.fillMaxWidth().testTag("shelf-choice-merge")){DisplayText("从 BookHub 补到本机")}
            }
        },confirmButton={TextButton(onClick=vm::postponeShelfDifference,modifier=Modifier.testTag("shelf-choice-later")){DisplayText("暂不")}})
        if(confirmLocalChoice)AlertDialog(onDismissRequest={confirmLocalChoice=false},modifier=Modifier.testTag("shelf-local-confirm"),title={DisplayText("从 BookHub 移出 ${difference.removeRemote.size} 本？")},text={
            Column(Modifier.heightIn(max=androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp*.5f).verticalScroll(rememberScrollState())) {
                DisplayText("仅改书架名单，保留本机缓存和进度。",fontSize=12.sp,color=HomeMuted,modifier=Modifier.padding(bottom=12.dp))
                difference.removeRemote.forEach{DisplayText(it.title,fontSize=14.sp,modifier=Modifier.padding(vertical=4.dp))}
            }
        },confirmButton={TextButton(enabled=enabled,onClick={confirmLocalChoice=false;vm.chooseShelfDifference(difference.token,true)},modifier=Modifier.testTag("shelf-local-execute")){DisplayText("移出并同步")}},dismissButton={TextButton(onClick={confirmLocalChoice=false}){DisplayText("返回")}})
    }
    if (state.notice != null) AlertDialog(onDismissRequest = vm::dismissNotice, text = { DisplayText(state.notice!!) },
        confirmButton = { TextButton(onClick = vm::dismissNotice) { DisplayText("知道了") } })
    }
    }
    }
}

@OptIn(ExperimentalFoundationApi::class,ExperimentalMaterial3Api::class,ExperimentalLayoutApi::class)
@Composable
private fun Shelf(state: ReaderState, vm: ReaderViewModel, modifier: Modifier, listState: LazyListState,
    read: (Book) -> Unit, details:(Book)->Unit,managing:Boolean,selected:Set<String>,manage:(String)->Unit,exit:()->Unit,
    toggle:(String)->Unit,selectAll:()->Unit,importLocal:()->Unit,bottomSpace:androidx.compose.ui.unit.Dp=0.dp,
    grid:Boolean=false,changeGrid:()->Unit={}) {
    LaunchedEffect(managing) {
        if(managing && selected.isNotEmpty()) {
            val first=state.shelfBooks.indexOfFirst{it.key in selected}
            // Leave room for the sticky selection header so the selected title stays visible.
            listState.scrollToItem(if(first<2)0 else first-1)
        }
    }
    val content:@Composable ()->Unit = {
    /* Shelf management is a destination, not an overlay or refresher. */
    val empty = state.shelfBooks.isEmpty() && !state.shelfLoading && state.shelfError==null
    LazyColumn(Modifier.fillMaxSize().padding(horizontal=PaperSpec.Gutter).testTag("shelf-list").semantics{this[GlassMotionObservation]=glassMotionSample("shelf",listState)},state=listState,contentPadding=PaddingValues(bottom=bottomSpace)) {
        if(managing) stickyHeader {
            Column(Modifier.fillMaxWidth().background(HomeCanvas)) {
            Row(Modifier.fillMaxWidth().heightIn(min=56.dp).testTag("shelf-management-header"),
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(6.dp)) {
                PaperIconButton("close","退出管理",exit,Modifier.testTag("shelf-manage-exit"))
                DisplayText("已选 ${selected.size} 本",fontSize=17.sp,fontWeight=FontWeight.SemiBold,
                    modifier=Modifier.weight(1f).testTag("shelf-selected-count"))
                OutlinedButton(onClick=selectAll,enabled=state.shelfBooks.isNotEmpty(),
                    modifier=Modifier.heightIn(min=48.dp).testTag("shelf-select-all"),
                    shape=RoundedCornerShape(PaperSpec.SmallRadius),
                    border=androidx.compose.foundation.BorderStroke(1.dp,HomeLine),
                    colors=ButtonDefaults.outlinedButtonColors(contentColor=HomeInk),
                    contentPadding=PaddingValues(horizontal=9.dp,vertical=5.dp)) {
                    PaperSmallAction(if(selected.size==state.shelfBooks.size && selected.isNotEmpty())"取消全选" else "全选当前列表")
                }
            }
            DisplayText("${state.shelfBooks.size} 本 · 点书籍选择，可多选",fontSize=PaperSpec.Caption,color=HomeMuted,modifier=Modifier.padding(bottom=6.dp))
            }
        } else item {
            Column {
            Row(Modifier.fillMaxWidth().padding(top=10.dp,bottom=4.dp).testTag("shelf-header"),
                verticalAlignment=Alignment.CenterVertically) {
                PaperHeading("书架",Modifier.padding(end=10.dp).testTag("shelf-title"))
                if(empty)Spacer(Modifier.weight(1f)) else DisplayText("${state.shelfBooks.size} 本"+if(state.remote && state.offline)" · 离线" else "",
                    color=HomeMuted,fontSize=PaperSpec.Supporting,lineHeight=16.sp,maxLines=2,overflow=TextOverflow.Ellipsis,
                    modifier=Modifier.weight(1f).testTag("shelf-book-count"))
                if(!empty)PaperIconButton(if(grid)"list" else "grid",if(grid)"列表视图" else "网格视图",changeGrid,Modifier.testTag("shelf-layout"),round=true)
                PaperIconButton("import",if(state.localImportBusy)"导入中" else "导入本地",importLocal,
                    Modifier.testTag("shelf-import-local"),enabled=!state.localImportBusy,round=true,accent=true)
            }
            if(empty) DisplayText("0 本",fontSize=PaperSpec.Supporting,color=HomeMuted,modifier=Modifier.testTag("shelf-book-count"))
            }
        }
        if(grid && !managing) {
            items(state.shelfBooks.chunked(3),key={"grid:"+it.first().key}) { row ->
                Row(Modifier.fillMaxWidth().padding(vertical=8.dp),horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                    row.forEach { book ->
                        val cover by produceState<android.graphics.Bitmap?>(null,book.key,vm,state.connectionRevision,state.shelfRevision,state.downloadRevision){value=vm.shelfCover(book)}
                        Column(Modifier.weight(1f).testTag("shelf-entry-${book.key}")) {
                            Box {
                                Box(Modifier.fillMaxWidth().aspectRatio(.70f).clip(RoundedCornerShape(10.dp)).combinedClickable(
                                    role=Role.Button,onClickLabel="阅读或继续阅读",onClick={read(book)},onLongClickLabel="进入批量管理",onLongClick={manage(book.key)})
                                    .testTag("shelf-book-${book.id}").semantics{this[SavedBookIdentity]=book.key;contentDescription=book.title}) {
                                    if(cover==null)PaperGridCover(book) else Image(cover!!.asImageBitmap(),null,Modifier.fillMaxSize(),contentScale=ContentScale.Fit)
                                }
                            }
                            Column(Modifier.fillMaxWidth().heightIn(min=48.dp).combinedClickable(role=Role.Button,
                                onClickLabel="查看书籍详情",onClick={details(book)},onLongClickLabel="进入批量管理",onLongClick={manage(book.key)})
                                .testTag("grid-book-details-${book.key}").padding(top=6.dp,bottom=3.dp)) {
                                DisplayText(book.title,fontSize=PaperSpec.SmallButton,lineHeight=18.sp,fontWeight=FontWeight.SemiBold,maxLines=2,overflow=TextOverflow.Ellipsis)
                                val progress=vm.shelfProgressOf(book)
                                if(progress!=null)ShelfProgressLine(book.key,progress,compact=true)
                                else if(vm.positionOf(book)==null)DisplayText("未读",fontSize=PaperSpec.Caption,color=HomeMuted,maxLines=1)
                            }
                        }
                    }
                    repeat(3-row.size){Spacer(Modifier.weight(1f))}
                }
            }
        } else items(state.shelfBooks,key={it.key}) { book ->
            val hasPosition = vm.positionOf(book) != null
            val progress=vm.shelfProgressOf(book)
            val touch = if (managing) Modifier.toggleable(value=book.key in selected,role=Role.Checkbox,onValueChange={toggle(book.key)})
                else Modifier.combinedClickable(role=Role.Button,onClickLabel="阅读或继续阅读",onClick={read(book)},onLongClickLabel="进入批量管理",onLongClick={manage(book.key)})
            val cacheBadge by produceState<ShelfCacheBadge?>(null,book.key,state.connectionRevision,state.shelfRevision,state.downloadRevision,managing,vm) {
                value=null
                if(!managing) value=vm.shelfCacheBadge(book)
            }
            Row(Modifier.fillMaxWidth().background(if(managing && book.key in selected)glassColors().accent.copy(alpha=.085f) else Color.Transparent).testTag("shelf-entry-${book.key}"),verticalAlignment=Alignment.CenterVertically) {
                CompactBookRow(book,state,vm,Modifier.weight(1f).then(touch).testTag("shelf-book-${book.id}").semantics { this[SavedBookIdentity]=book.key },
                    if(managing)null else if(hasPosition)"从上次位置继续阅读" else "尚未开始阅读",
                    progress=progress.takeUnless{managing},
                    leading={if(managing)PaperSelectionDot(book.key in selected)})
                if(!managing) Column(Modifier.align(Alignment.Top).padding(top=6.dp),horizontalAlignment=Alignment.End) {
                    cacheBadge?.let{PaperShelfCacheBadge(book.key,it)}
                    ShelfDetailsButton(book, Modifier) { details(book) }
                }
            }
            HorizontalDivider(color=HomeLine,thickness=.5.dp,modifier=Modifier.glassPart())
        }
        if(state.shelfHasMore && !state.shelfLoading)item{TextButton(onClick=vm::loadMoreShelf,modifier=Modifier.fillMaxWidth()){DisplayText("加载更多书架")}}
        if(state.localShelfWarning!=null)item{DisplayText(state.localShelfWarning,color=MaterialTheme.colorScheme.error,fontSize=12.sp)}
        if(state.shelfError!=null)item{Column(Modifier.padding(vertical=16.dp)){DisplayText(state.shelfError,color=MaterialTheme.colorScheme.error,fontSize=12.sp);TextButton(onClick=vm::refreshShelf){DisplayText("重试")}}}
        if(empty && !managing)item{
            PaperEmptyShelf(state.localImportBusy,find={vm.selectTab("find")},importLocal=importLocal)
        }
        item{Spacer(Modifier.height(20.dp))}
    }
    }
    if(managing)Box(modifier.fillMaxSize()){content()} else
    PullToRefreshBox(isRefreshing=state.shelfLoading || state.syncingShelf,onRefresh=vm::refreshShelf,modifier=modifier.fillMaxSize().testTag("shelf-refresh").semantics {
        customActions=listOf(CustomAccessibilityAction("刷新书架"){vm.refreshShelf();true})
    }) { content() }
}

/** The details target is separate from the row's read and long-press targets. */
@Composable
private fun ShelfDetailsButton(book: Book, modifier: Modifier, open: () -> Unit) {
    val ink = HomeMuted
    IconButton(onClick=open,modifier=modifier.size(48.dp).testTag("shelf-details-${book.key}")
        .semantics{contentDescription="《${book.title}》详情"}) {
        PaperGlyph("info",ink,17.dp)
    }
}

/** Shelf and search use the same cover dimensions, typography, gaps and summary. */
@Composable
private fun CompactBookRow(book:Book,state:ReaderState,vm:ReaderViewModel,modifier:Modifier,summary:String?,displayTitle:String=book.title,
    progress:ShelfReadingProgress?=null,leading:@Composable RowScope.()->Unit={},trailing:@Composable RowScope.()->Unit={}) {
    Row(modifier.fillMaxWidth().padding(vertical=7.dp),horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.CenterVertically) {
        val cover by produceState<android.graphics.Bitmap?>(null,book.key,vm,state.connectionRevision,state.shelfRevision,state.downloadRevision){value=null;value=vm.shelfCover(book)}
        leading()
        ShelfCover(book,cover,displayTitle)
        Column(Modifier.weight(1f)) {
            DisplayText(displayTitle,fontSize=PaperSpec.BookTitle,lineHeight=21.sp,fontWeight=FontWeight.SemiBold,maxLines=2,overflow=TextOverflow.Ellipsis,modifier=Modifier.testTag("book-title-${book.id}"))
            DisplayText(book.author.ifBlank{"作者未提供"},color=HomeMuted,fontSize=PaperSpec.Supporting,lineHeight=16.sp,maxLines=1,overflow=TextOverflow.Ellipsis,modifier=Modifier.padding(top=3.dp))
            if(progress!=null)ShelfProgressLine(book.key,progress) else if(summary!=null)DisplayText(summary.replace(Regex("\\s+")," ").trim(),color=HomeMuted.copy(alpha=.85f),fontSize=11.sp,lineHeight=16.sp,maxLines=1,overflow=TextOverflow.Ellipsis,
                modifier=Modifier.padding(top=3.dp))
        }
        trailing()
    }
}

@Composable
private fun DownloadNetworkChoice(metered:Boolean,change:(Boolean)->Unit) {
    listOf(false to "仅不计费 Wi-Fi",true to "允许本次使用流量或其他网络").forEach { (choice,label) ->
        val active=metered==choice
        val shape=RoundedCornerShape(PaperSpec.ButtonRadius)
        Surface(Modifier.fillMaxWidth().padding(vertical=3.dp),shape=shape,
            color=if(active)glassColors().accent.copy(alpha=.07f)else MaterialTheme.colorScheme.surface,
            border=androidx.compose.foundation.BorderStroke(1.dp,if(active)glassColors().accent else HomeLine)) {
            Row(Modifier.fillMaxWidth().heightIn(min=52.dp).testTag(if(choice)"download-metered"else"download-wifi")
                .selectable(selected=active,onClick={change(choice)},role=Role.RadioButton).padding(horizontal=10.dp,vertical=7.dp),
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                RadioButton(selected=active,onClick=null)
                Column(Modifier.weight(1f)) {
                    Row(verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(5.dp)) {
                        PaperGlyph(if(choice)"signal"else"wifi",HomeMuted,16.dp)
                        DisplayText(label,style=MaterialTheme.typography.bodyMedium,fontWeight=FontWeight.SemiBold)
                    }
                    DisplayText(if(choice)"只对这一次下载生效" else "推荐 · 不消耗流量",color=HomeMuted,fontSize=PaperSpec.Caption)
                }
            }
        }
    }
}

/** Local typographic cover placeholder: never fetches images or opens a reading package. */
@Composable
private fun ShelfCover(book:Book,image:android.graphics.Bitmap?,displayTitle:String=book.title) {
    Box(Modifier.size(48.dp,68.dp).glassPart().clearAndSetSemantics{coverSemanticsTag=if(image==null)"shelf-placeholder-${book.id}" else "shelf-real-cover-${book.id}"}.clip(RoundedCornerShape(6.dp)).background(Color(book.color.takeIf{it ushr 24!=0L}?:0xFF536B67))) {
        Canvas(Modifier.fillMaxSize()) {
            drawRect(Color.White.copy(alpha=.1f),size=androidx.compose.ui.geometry.Size(size.width*.12f,size.height))
            drawLine(Color.White.copy(alpha=.23f),Offset(size.width*.2f,size.height*.82f),Offset(size.width*.8f,size.height*.82f),1.dp.toPx())
        }
        androidx.compose.material3.Text(app.leafreader.text.ChineseDisplay.text(androidx.compose.ui.platform.LocalContext.current,displayTitle).take(9).chunked(3).joinToString("\n"),fontFamily=FontFamily.Serif,fontWeight=FontWeight.SemiBold,color=Color(0xFFFFF5DF),fontSize=10.sp,lineHeight=15.sp,maxLines=if(androidx.compose.ui.platform.LocalDensity.current.fontScale>=1.8f)1 else if(androidx.compose.ui.platform.LocalDensity.current.fontScale>=1.35f)2 else 3,modifier=Modifier.align(Alignment.TopCenter).padding(top=12.dp))
        if(image!=null)Image(image.asImageBitmap(),contentDescription=null,contentScale=ContentScale.Fit,modifier=Modifier.fillMaxSize().background(Color(0xFFEEE9DF)))
    }
}

@Composable
private fun HomeSettings(state:ReaderState,vm:ReaderViewModel,modifier:Modifier,scroll:androidx.compose.foundation.ScrollState,downloads:()->Unit,source:()->Unit,addCatalog:()->Unit={},addRules:()->Unit={},bottomSpace:androidx.compose.ui.unit.Dp=0.dp,refraction:Boolean=true,refractionChange:(Boolean)->Unit={},homeAccent:HomeAccent=HomeAccent.CLASSIC,accentChange:(HomeAccent)->Unit={}) {
    val versionContext=LocalContext.current
    val installedVersion=remember(versionContext){runCatching{versionContext.packageManager.getPackageInfo(versionContext.packageName,0).versionName?.takeIf{it.isNotBlank()}}.getOrNull()?:"—"}
    val revision by OfflineEvents.revision.collectAsStateWithLifecycle()
    val enabled=vm.offlineSourceEnabled()
    var reload by remember{mutableIntStateOf(0)}
    var loading by remember(state.connectionRevision,enabled){mutableStateOf(false)}
    var error by remember(state.connectionRevision,enabled){mutableStateOf(false)}
    var usage by remember(state.connectionRevision,enabled){mutableStateOf(OfflineManagementSnapshot())}
    LaunchedEffect(state.connectionRevision,enabled,revision,state.shelfRevision,state.downloadRevision,reload) {
        loading=true;error=false
        try{delay(250);usage=vm.offlineUsage()}catch(e:CancellationException){throw e}catch(_:Exception){error=true}finally{loading=false}
    }
    Column(modifier.fillMaxSize().padding(bottom=bottomSpace).verticalScroll(scroll).padding(horizontal=PaperSpec.Gutter).testTag("settings-page")) {
        PaperHeading("设置",Modifier.padding(top=18.dp,bottom=3.dp))
        PaperSection("书源") {
        SourceSettingsRow("BookHub",vm.bookHubConnectionLabel(),"settings-source",icon="server",open=source)
        val gutenberg=vm.publicSources().firstOrNull{it.id==GutenbergSource.SOURCE}
        SourceSettingsRow("古登堡计划","中文公版书","settings-gutenberg",enabled=gutenberg!=null,icon="library"){gutenberg?.let{vm.selectCatalog(it.id);vm.selectTab("find")}}
        SourceSettingsRow("OPDS 订阅","${vm.publicSources().count{it is OpdsSource}} 个订阅","settings-opds",icon="rss",open=addCatalog)
        SourceSettingsRow("Legado 书源","${vm.publicSources().count{it is LegadoSource}} 个书源","settings-legado",icon="code",open=addRules)
        }
        PaperSection("下载与存储") {
        DownloadPreferenceRow("加书后自动下载",state.automaticWifi,true,"automatic-wifi",vm::automaticWifi)
        DownloadPreferenceRow("仅在不计费 Wi-Fi 下自动下载",state.automaticWifiOnly,state.automaticWifi,"automatic-wifi-only",vm::automaticWifiOnly)
        Row(Modifier.fillMaxWidth().padding(top=3.dp),verticalAlignment=Alignment.CenterVertically) {
            if(usage.available) DisplayText("下载与缓存："+OfflineUsageFormatting.bytes(usage.totalBytes),fontSize=15.sp,
                fontWeight=FontWeight.SemiBold,modifier=Modifier.weight(1f).testTag("offline-total-bytes"))
            else DisplayText(if(loading)"正在统计本机占用…" else "下载与缓存",fontSize=13.sp,color=HomeMuted,modifier=Modifier.weight(1f))
            PaperIconButton("refresh","刷新本机占用",{reload++},Modifier.testTag("offline-refresh-usage"),enabled=!loading)
        }
        if(usage.available) {
            val combinedBytes=usage.totalBytes.toDouble()+usage.importedBytes
            val importedShare=if(combinedBytes>0)(usage.importedBytes/combinedBytes).toFloat().coerceIn(0f,1f) else 0f
            if(combinedBytes>0)Row(Modifier.fillMaxWidth().padding(top=8.dp,bottom=5.dp).height(6.dp).clip(RoundedCornerShape(6.dp))) {
                if(importedShare<1f)Box(Modifier.weight(1f-importedShare).fillMaxHeight().background(glassColors().accent))
                if(importedShare>0f)Box(Modifier.weight(importedShare).fillMaxHeight().background(glassColors().accent.copy(alpha=.35f)))
            }
            DisplayText("本地导入："+OfflineUsageFormatting.bytes(usage.importedBytes),fontSize=12.sp,lineHeight=18.sp,color=HomeMuted,modifier=Modifier.testTag("offline-local-import-bytes"))
        } else if(!loading && !error)DisplayText("登录原账号后可查看离线副本",fontSize=12.sp,color=HomeMuted,modifier=Modifier.padding(top=18.dp))
        if(error)DisplayText("占用统计失败，请重试",fontSize=12.sp,color=HomeMuted)
        TextButton(onClick=downloads,enabled=enabled,modifier=Modifier.testTag("offline-management")){DisplayText("清理已移出书架的副本")}
        }
        PaperSection("外观") {
        Row(Modifier.fillMaxWidth().heightIn(min=48.dp),verticalAlignment=Alignment.CenterVertically) {
            DisplayText("玻璃效果",fontSize=16.sp,modifier=Modifier.weight(1f))
            Switch(checked=refraction,onCheckedChange=refractionChange,enabled=android.os.Build.VERSION.SDK_INT>=33,modifier=Modifier.testTag("nav-refraction-toggle").semantics{contentDescription="玻璃效果"})
        }
        HomeAccentPreference(homeAccent, accentChange)
        }
        PaperSection("关于") {
        Row(Modifier.fillMaxWidth().heightIn(min=52.dp),horizontalArrangement=Arrangement.SpaceBetween,verticalAlignment=Alignment.CenterVertically) {
            DisplayText("版本",fontSize=12.sp,color=HomeMuted)
            DisplayText(installedVersion,fontSize=12.sp,color=HomeMuted,modifier=Modifier.testTag("settings-version-value"))
        }
        }
        Spacer(Modifier.height(28.dp))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HomeAccentPreference(selected: HomeAccent, select: (HomeAccent) -> Unit) {
    val palette=glassColors()
    Column(Modifier.fillMaxWidth().testTag("home-accent-selector").padding(top=8.dp,bottom=6.dp)) {
        DisplayText("界面配色",fontSize=14.sp)
        FlowRow(horizontalArrangement=Arrangement.spacedBy(4.dp)) {
            HomeAccent.entries.forEach { accent ->
                Column(Modifier.sizeIn(minWidth=48.dp,minHeight=52.dp).clip(RoundedCornerShape(12.dp))
                    .selectable(selected==accent,role=Role.RadioButton,onClick={select(accent)}).testTag("home-accent-${accent.id}").padding(top=4.dp),
                    horizontalAlignment=Alignment.CenterHorizontally,verticalArrangement=Arrangement.spacedBy(4.dp)) {
                    Surface(color=accent.color(palette.dark)?:palette.accent,shape=RoundedCornerShape(50),
                        border=if(accent==selected)androidx.compose.foundation.BorderStroke(2.dp,HomeInk)else null) {
                        Spacer(Modifier.size(24.dp))
                    }
                    DisplayText(accent.label,color=HomeMuted,fontSize=11.sp)
                }
            }
        }
    }
}

@Composable
private fun HiddenCopyCleaner(state:ReaderState,vm:ReaderViewModel,dismiss:()->Unit,clear:(Book)->Unit) {
    val revision by OfflineEvents.revision.collectAsStateWithLifecycle()
    var reload by remember{mutableIntStateOf(0)}
    var loading by remember(state.connectionRevision){mutableStateOf(true)}
    var error by remember(state.connectionRevision){mutableStateOf(false)}
    var snapshot by remember(state.connectionRevision){mutableStateOf(OfflineManagementSnapshot())}
    LaunchedEffect(state.connectionRevision,revision,state.shelfRevision,reload) {
        loading=true;error=false
        try{delay(150);snapshot=vm.hiddenCopiesSnapshot()}catch(e:CancellationException){throw e}catch(_:Exception){error=true}finally{loading=false}
    }
    AlertDialog(onDismissRequest=dismiss,modifier=Modifier.testTag("hidden-copy-cleaner"),title={DisplayText("清理已移出书架的副本")},text={
        LazyColumn(Modifier.fillMaxWidth().heightIn(max=440.dp).testTag("hidden-copy-list")) {
            item {DisplayText("仅当前启用服务与账号中已移出的书。按文件大小列出，不逐本校验正文；清除会单独确认，同时删除该书缓存和进度，保持已移出状态。",fontSize=12.sp,lineHeight=20.sp)}
            items(snapshot.books,key={it.key}){book->
                Column(Modifier.fillMaxWidth().padding(vertical=8.dp)) {
                    DisplayText(book.title,fontWeight=FontWeight.SemiBold,maxLines=2,overflow=TextOverflow.Ellipsis)
                    DisplayText("占用："+OfflineUsageFormatting.bytes(snapshot.bytesByBook[book.key]?:0L),fontSize=12.sp,modifier=Modifier.testTag("offline-book-bytes-${book.id}"))
                    vm.downloadTaskLabel(book)?.let{DisplayText(it,fontSize=12.sp,color=HomeMuted)}
                    TextButton(onClick={clear(book)},enabled=!loading && !error,modifier=Modifier.testTag("hidden-clear-${book.id}")){DisplayText("清除副本…")}
                }
            }
            if(loading)item{DisplayText("正在读取已移出项目的本机占用…",fontSize=12.sp)}
            else if(error)item{DisplayText("读取失败，原文件与进度保留；已有项目为上次快照。",fontSize=12.sp);TextButton(onClick={reload++}){DisplayText("重试")}}
            else if(snapshot.books.isEmpty())item{DisplayText("没有当前账号已移出书架的副本或待取消任务。",fontSize=12.sp,modifier=Modifier.testTag("hidden-copy-empty"))}
        }
    },confirmButton={TextButton(onClick=dismiss){DisplayText("关闭")}})
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FindBooks(state:ReaderState,vm:ReaderViewModel,modifier:Modifier,listState:LazyListState,search:String,searchChange:(String)->Unit,
    detail:(Book)->Unit,add:(Book)->Unit,bottomSpace:androidx.compose.ui.unit.Dp=0.dp) {
    val keyboard=LocalSoftwareKeyboardController.current
    val tint = LocalHomeAccent.current.color(glassColors().dark)
    val submit={if(search.isNotBlank()){keyboard?.hide();vm.search(search)}}
    LazyColumn(modifier.fillMaxSize().padding(horizontal=PaperSpec.Gutter).padding(bottom=bottomSpace).testTag("find-list").semantics{this[GlassMotionObservation]=glassMotionSample("find",listState)},state=listState) {
        item{PaperHeading("找书",Modifier.padding(top=18.dp,bottom=12.dp))}
        item{
            Row(Modifier.fillMaxWidth().horizontalScroll(rememberScrollState()).padding(bottom=10.dp).testTag("find-source-selector"),horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                val colors = FilterChipDefaults.filterChipColors(selectedContainerColor=HomeInk,
                    selectedLabelColor=HomeCanvas,selectedLeadingIconColor=HomeCanvas,containerColor=MaterialTheme.colorScheme.surface)
                FilterChip(selected=state.catalogId=="bookhub",onClick={vm.selectCatalog("bookhub")},label={DisplayText("BookHub")},leadingIcon={PaperGlyph("server",LocalContentColor.current,14.dp)},shape=RoundedCornerShape(50),colors=colors,modifier=Modifier.testTag("source-bookhub"))
                for(provider in vm.publicSources())FilterChip(selected=state.catalogId==provider.id,onClick={vm.selectCatalog(provider.id)},label={DisplayText(provider.label)},leadingIcon={PaperGlyph(when(provider){is OpdsSource->"rss";is LegadoSource->"code";else->"library"},LocalContentColor.current,14.dp)},shape=RoundedCornerShape(50),colors=colors,modifier=Modifier.testTag(if(provider.id==GutenbergSource.SOURCE)"source-gutenberg"else"source-${provider.id}"))
            }
        }
        if(!state.remote && !state.publicCatalog)item{
            DisplayText("登录 BookHub，搜索并添加书籍到书架。",color=HomeMuted,fontSize=if(glassColors().dark)16.sp else 14.sp,lineHeight=if(glassColors().dark)androidx.compose.ui.unit.TextUnit.Unspecified else 22.sp)
            Button(shape=androidx.compose.foundation.shape.RoundedCornerShape(PaperSpec.ButtonRadius), onClick={vm.selectTab("settings")},modifier=Modifier.testTag("find-login")){DisplayText("前往设置登录")}
        }
        if(state.remote || state.publicCatalog)item{
            OutlinedTextField(value=search,onValueChange=searchChange,singleLine=true,modifier=Modifier.fillMaxWidth().testTag("find-search-input").semantics{contentDescription="书名或作者"},
                placeholder={DisplayText("输入书名或作者",fontSize=14.sp)},shape=RoundedCornerShape(18.dp),
                colors=OutlinedTextFieldDefaults.colors(focusedBorderColor=tint?:glassColors().accent,cursorColor=tint?:glassColors().accent),
                keyboardOptions=KeyboardOptions(imeAction=ImeAction.Search),keyboardActions=KeyboardActions(onSearch={submit()}),
                leadingIcon={IconButton(onClick=submit,enabled=search.isNotBlank() && !state.findLoading,
                    modifier=Modifier.testTag("find-search-submit").semantics{contentDescription="搜索"}){HomeSearchGlyph()}},
                trailingIcon={if(search.isNotEmpty())PaperIconButton("close","清空搜索",{searchChange("")},Modifier.testTag("find-search-clear"))})
            Spacer(Modifier.height(20.dp))
        }
        if((state.remote || state.publicCatalog) && state.query.isBlank() && !state.catalogBrowsing)item{
            if(state.publicCatalog&&vm.catalogCanBrowse())Surface(Modifier.fillMaxWidth().padding(bottom=12.dp)
                .clickable{vm.browsePublic()}.testTag("browse-gutenberg"),shape=RoundedCornerShape(16.dp),color=MaterialTheme.colorScheme.surface) {
                Row(Modifier.heightIn(min=56.dp).padding(horizontal=14.dp),horizontalArrangement=Arrangement.spacedBy(12.dp),verticalAlignment=Alignment.CenterVertically) {
                    PaperGlyph("library",glassColors().accent)
                    DisplayText(if(state.catalogId==GutenbergSource.SOURCE)"浏览中文书目"else"浏览目录",modifier=Modifier.weight(1f),fontWeight=FontWeight.SemiBold)
                    PaperGlyph("chev")
                }
            }
            DisplayText("输入关键词并搜索，结果会显示在这里。",color=HomeMuted,fontSize=if(glassColors().dark)13.sp else 14.sp,lineHeight=if(glassColors().dark)androidx.compose.ui.unit.TextUnit.Unspecified else 22.sp,modifier=Modifier.testTag("find-unsubmitted"))}
        if((state.remote || state.publicCatalog) && (state.query.isNotBlank() || state.catalogBrowsing)) {
            if(state.catalogCanBack)item{TextButton(onClick=vm::catalogBack,modifier=Modifier.testTag("catalog-back")){PaperGlyph("back",LocalContentColor.current,16.dp);Spacer(Modifier.width(6.dp));PaperSmallAction("返回上级")}}
            items(state.catalogSections,key={it.href}) { section->
                Row(Modifier.fillMaxWidth().clickable{vm.navigateCatalog(section)}.padding(vertical=15.dp).testTag("catalog-section-${section.title}"),horizontalArrangement=Arrangement.SpaceBetween){DisplayText(section.title,modifier=Modifier.weight(1f));PaperGlyph("chev",HomeMuted,16.dp)}
                HorizontalDivider(color=HomeLine)
            }
            if(state.books.isNotEmpty())item{DisplayText(if(state.catalogBrowsing)"书目"else"搜索结果",fontSize=15.sp,fontWeight=FontWeight.SemiBold,modifier=Modifier.padding(bottom=8.dp))}
            items(state.books,key={it.key}) { book ->
                Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                    CompactBookRow(book,state,vm,Modifier.weight(1f).clickable{detail(book)}.testTag("find-book-${book.id}"),
                        book.description.ifBlank{"暂无简介"},displayTitle=book.title)
                    if(vm.membershipBusy(book))Box(Modifier.size(48.dp),contentAlignment=Alignment.Center) {
                        CircularProgressIndicator(Modifier.size(18.dp).semantics{contentDescription="正在加入书架"},strokeWidth=2.dp)
                    } else PaperIconButton("plus","将《${book.title}》加入书架",{add(book)},
                        Modifier.testTag("add-shelf-${book.id}"),enabled=vm.canAddBook(book),round=true,accent=true)
                }
                HorizontalDivider(color=HomeLine,thickness=.5.dp,modifier=Modifier.glassPart())
            }
            state.catalogNote?.let{note->item{DisplayText(note,color=HomeMuted,fontSize=11.sp,modifier=Modifier.testTag("catalog-note"))}}
            if(state.findLoading)item{PaperSearchLoading()}
            if(state.hasMore && !state.findLoading)item{OutlinedButton(shape=androidx.compose.foundation.shape.RoundedCornerShape(PaperSpec.ButtonRadius), onClick=vm::loadMore,modifier=Modifier.fillMaxWidth().testTag("find-load-more")){DisplayText("加载更多")}}
            if(state.findError!=null)item{Column(Modifier.padding(vertical=16.dp)){DisplayText(state.findError,color=MaterialTheme.colorScheme.error,fontSize=12.sp);TextButton(onClick=vm::retrySearch){DisplayText("重试搜索")}}}
            if(!state.findLoading && state.books.isEmpty() && state.catalogSections.isEmpty() && state.findError==null)item{
                DisplayText(if(state.hasMore)"这一页没有可添加的书籍，可继续加载。" else "没有可添加的书籍：可能已在书架，或没有匹配结果。",color=HomeMuted,fontSize=if(glassColors().dark)13.sp else 14.sp,lineHeight=if(glassColors().dark)androidx.compose.ui.unit.TextUnit.Unspecified else 22.sp,modifier=Modifier.testTag("find-empty"))
            }
            item{DisplayText(if(state.publicCatalog)"仅加入本机书架"else"加入书架保存在当前服务与账号的本机书架。",color=HomeMuted,fontSize=11.sp,modifier=Modifier.padding(top=16.dp,bottom=25.dp))}
        }
    }
}
@Composable
private fun DownloadPreferenceRow(label:String,checked:Boolean,enabled:Boolean,tag:String,change:(Boolean)->Unit) {
    Row(Modifier.fillMaxWidth().heightIn(min=56.dp)
        .then(Modifier.toggleable(value=checked,enabled=enabled,role=androidx.compose.ui.semantics.Role.Switch,onValueChange=change))
        .testTag(tag).padding(vertical=6.dp),verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(12.dp)) {
        DisplayText(label,fontSize=16.sp,lineHeight=22.sp,color=if(enabled)HomeInk else HomeMuted,modifier=Modifier.weight(1f))
        Switch(checked=checked,onCheckedChange=null,enabled=enabled)
    }
}

@Composable
private fun BookDetails(book:Book,vm:ReaderViewModel,back:()->Unit,directory:()->Unit,download:(Book)->Unit,clear:(Book)->Unit,read:()->Unit) {
    var display by remember(book.key){mutableStateOf(book)};var error by remember(book.key){mutableStateOf<String?>(null)};var reload by remember(book.key){mutableIntStateOf(0)}
    LaunchedEffect(book.key,reload){error=null;try{display=vm.bookDetails(book).let { fetched ->
        book.copy(title=fetched.title.ifBlank{book.title}, author=fetched.author.ifBlank{book.author},
            description=fetched.description.ifBlank{book.description},category=fetched.category.ifBlank{book.category},
            chapterCount=fetched.chapterCount.takeIf{it>0}?:book.chapterCount)
    }}catch(e:CancellationException){throw e}catch(e:Exception){error=if(e is SourceProblem)e.message else "详情读取失败"}}
    BookDetailsBody(display,vm,back,directory,download,clear,read,error){reload++}
}
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun BookDetailsBody(book: Book, vm: ReaderViewModel, back: () -> Unit, directory: () -> Unit,download:(Book)->Unit,clear:(Book)->Unit, read: () -> Unit, error: String?, retry: () -> Unit) {
    val state by vm.ui.collectAsStateWithLifecycle()
    val imported=vm.isImportedBook(book)
    val localPresent by produceState<Boolean?>(null,book.key,imported,state.shelfRevision,state.downloadRevision) {
        if(imported)value=try {vm.localCopyPresent(book)}catch(e:CancellationException){throw e}catch(_:Exception){null}
    }
    val heroInk=PaperCoverColor(book)
    val compactHero=androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp<350 &&
        androidx.compose.ui.platform.LocalDensity.current.fontScale>=1.3f
    LazyColumn(Modifier.fillMaxSize().background(Brush.verticalGradient(
        0f to heroInk.copy(alpha=if(glassColors().dark).31f else .49f),1f to HomeCanvas,endY=345f*androidx.compose.ui.platform.LocalDensity.current.density))
        .safeDrawingPadding().padding(horizontal=PaperSpec.Gutter).testTag("book-details")) {
        item {
            PaperIconButton("back","返回",back,Modifier.testTag("detail-back"),round=true)
            Row(Modifier.fillMaxWidth().padding(top=9.dp,bottom=6.dp),
                horizontalArrangement=Arrangement.spacedBy(16.dp),verticalAlignment=Alignment.Bottom) {
                var cover by remember(book.key,state.connectionRevision){mutableStateOf<android.graphics.Bitmap?>(null)}
                LaunchedEffect(book,state.shelfRevision,state.connectionRevision){cover=vm.shelfCover(book)}
                val picture=if(compactHero)Modifier.size(84.dp,122.dp) else Modifier.size(106.dp,154.dp)
                if(cover!=null)Image(cover!!.asImageBitmap(),null,picture,contentScale=ContentScale.Fit)
                else Box(picture.clip(RoundedCornerShape(7.dp))){PaperGridCover(book)}

                Column(Modifier.weight(1f).padding(bottom=4.dp)) {
                    DisplayText(book.title,fontSize=if(compactHero)PaperSpec.DialogHeading else PaperSpec.PageHeading,
                        lineHeight=if(compactHero)26.sp else 34.sp,fontFamily=FontFamily.Serif,fontWeight=FontWeight.Bold)
                    if(book.author.isNotBlank()) DisplayText(book.author, color = HomeMuted, fontSize = 13.sp, modifier = Modifier.padding(top = 6.dp))
                    val metadata = listOf(book.format,book.category.takeUnless{imported && it=="本地文件"}.orEmpty(),"${book.chapterCount} 章".takeIf{book.chapterCount>0}.orEmpty()).filter{it.isNotBlank()}
                    FlowRow(Modifier.padding(top=10.dp),horizontalArrangement=Arrangement.spacedBy(4.dp),verticalArrangement=Arrangement.spacedBy(4.dp)) {
                        metadata.forEach{PaperDetailBadge(it)}
                    }
                    if(imported)Box(Modifier.padding(top=6.dp)) {
                        if(localPresent==false)DisplayText("本地副本缺失 · 请重新导入",fontSize=11.sp,color=MaterialTheme.colorScheme.error)
                        else PaperDetailBadge("本地文件")
                    } else if(vm.isPublicBook(book)) Box(Modifier.padding(top=6.dp)){PaperDetailBadge(vm.sourceCaption(book),accent=true)}
                }
            }
            if(error!=null) {
                DisplayText(error,color=MaterialTheme.colorScheme.error)
                TextButton(onClick=retry){DisplayText("重试详情")}
            }
            Button(onClick = read, modifier = Modifier.fillMaxWidth().padding(top = 20.dp).heightIn(min=49.dp).testTag("detail-read"),shape=RoundedCornerShape(PaperSpec.ButtonRadius)) {
                Column(horizontalAlignment=Alignment.CenterHorizontally) {
                    DisplayText(if (vm.positionOf(book) == null) "阅读" else "继续阅读",fontWeight=FontWeight.SemiBold)
                    vm.shelfProgressOf(book)?.let { saved ->
                        val percent=saved.percent?.let{java.lang.String.format(java.util.Locale.ROOT,"%.2f%%",it)}
                        DisplayText(listOfNotNull(saved.chapterTitle.takeIf{it.isNotBlank()},percent).joinToString(" · "),
                            fontSize=11.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
                    }
                }
            }
            val onShelf=vm.isOnShelf(book)
            if(!onShelf || !vm.canManageOffline(book))Row(Modifier.fillMaxWidth().padding(top=6.dp),horizontalArrangement=Arrangement.Center) {
                ReaderTool("toc","目录",Modifier.testTag("detail-directory"),tonal=true,click=directory)
            }
            if(!onShelf) OutlinedButton(shape=androidx.compose.foundation.shape.RoundedCornerShape(PaperSpec.ButtonRadius), onClick = { vm.addToShelf(book) }, enabled = vm.canAddBook(book), modifier = Modifier.fillMaxWidth().padding(top = 12.dp)) { DisplayText(if(vm.membershipBusy(book))"正在加入…" else "加入书架") }
            if(onShelf && !imported && vm.canManageOffline(book)) DownloadControls(book,vm,directory,download,clear)
            Spacer(Modifier.height(22.dp))
            DisplayText("内容简介",fontSize=PaperSpec.BookTitle,fontWeight=FontWeight.SemiBold)
            DisplayText(book.description.ifBlank{"书源未提供简介"}, color = HomeMuted, lineHeight = 25.sp, fontSize = PaperSpec.Body, modifier=Modifier.padding(top=6.dp).testTag("detail-summary"))
            if(onShelf && vm.pendingShelfRemoval(book)) TextButton(onClick={vm.cancelShelfRemoval(book)},modifier=Modifier.testTag("cancel-remove-${book.id}")){DisplayText("取消待同步移除")}
        }
    }
}

@Composable
private fun DownloadControls(book:Book,vm:ReaderViewModel,directory:()->Unit,download:(Book)->Unit,clear:(Book)->Unit) {
    val state by vm.ui.collectAsStateWithLifecycle()
    val revision by OfflineEvents.revision.collectAsStateWithLifecycle()
    var verifyError by remember(book.key){mutableStateOf(false)}
    val verified by produceState<OfflineStatus?>(null,book.key,state.connectionRevision,state.downloadRevision,revision){value=null;verifyError=false;try{value=vm.inspectDownload(book)}catch(e:CancellationException){throw e}catch(_:Exception){verifyError=true}}
    Column(Modifier.fillMaxWidth().padding(bottom=8.dp)) {
        val task=vm.downloadTaskLabel(book)
        val clearing=book.key in state.clearingBooks
        val pendingCleanup=vm.cleanupPending(book)
        val label=when {
            clearing -> "正在清理"
            pendingCleanup -> "清理未完成"
            verified?.complete==true -> "完整缓存"
            task!=null -> task.substringBefore(" · ")
            verifyError -> "状态暂不可用"
            verified==null -> "缓存状态…"
            verified!!.saved>0 -> "部分缓存"
            else -> "未缓存"
        }
        val canDownload=!clearing && !pendingCleanup && vm.downloadsAvailable(book) && verified!=null && verified?.complete!=true
        val busy=!clearing && vm.downloadBusy(book)
        Row(Modifier.fillMaxWidth().padding(top=8.dp,bottom=6.dp),horizontalArrangement=Arrangement.SpaceEvenly) {
            ReaderTool("toc","目录",Modifier.testTag("detail-directory"),tonal=true,click=directory)
            if(verified?.complete==true)PaperStatusTool("download","已完整缓存")
            else if(busy) ReaderTool("close","取消下载",Modifier.testTag("cancel-download-${book.id}"),tonal=true){vm.cancelDownload(book)}
            else if(canDownload)ReaderTool("download",
                if(task?.startsWith("下载失败")==true)"重试下载"else if((verified?.saved?:0)>0)"继续下载"else"下载整本",
                Modifier.testTag("download-book-${book.id}"),tonal=true){download(book)}
        }
        Surface(Modifier.fillMaxWidth().testTag("detail-cache-card"),shape=RoundedCornerShape(16.dp),
            color=MaterialTheme.colorScheme.surface,border=androidx.compose.foundation.BorderStroke(.5.dp,HomeLine)) {
            Row(Modifier.padding(horizontal=12.dp,vertical=5.dp),verticalAlignment=Alignment.CenterVertically,
                horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                Surface(color=MaterialTheme.colorScheme.surfaceContainer,shape=RoundedCornerShape(9.dp)) {
                    Box(Modifier.size(33.dp),contentAlignment=Alignment.Center){
                        PaperGlyph(if(verified?.complete==true)"cloud"else"download",
                            if(verified?.complete==true)PaperCacheInk() else HomeMuted,18.dp)
                    }
                }
                Column(Modifier.weight(1f)) {
                    DisplayText(label,fontSize=13.sp,fontWeight=FontWeight.SemiBold,modifier=Modifier.testTag("download-status-${book.id}"))
                    if(verified?.complete==true)DisplayText("可离线阅读",fontSize=PaperSpec.Supporting,color=HomeMuted)
                }
                OutlinedButton(onClick={clear(book)},enabled=!clearing,modifier=Modifier.testTag("clear-download-${book.id}"),
                    shape=RoundedCornerShape(PaperSpec.SmallRadius),border=androidx.compose.foundation.BorderStroke(1.dp,HomeLine),
                    colors=ButtonDefaults.outlinedButtonColors(contentColor=HomeInk),contentPadding=PaddingValues(horizontal=9.dp,vertical=4.dp)) {
                    PaperSmallAction("清除下载")
                }
            }
        }
    }
}

@Composable
private fun DirectoryScreen(book: Book, vm: ReaderViewModel, back: () -> Unit, read: (DirectoryEntry) -> Unit) {
    val imported = vm.isImportedBook(book)
    var chapters by remember(book.key) { mutableStateOf<List<DirectoryEntry>>(emptyList()) }
    var error by remember(book.key) { mutableStateOf<String?>(null) }
    var loading by remember(book.key) { mutableStateOf(true) }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(book.key, reload) {
        loading = true; error = null
        try { chapters = vm.directoryEntries(book,refresh=reload>0) }
        catch (e: Exception) {
            if (e is CancellationException) throw e
            if (imported) chapters = emptyList()
            error = if (e is SourceProblem) e.message else "目录读取失败，请重试"
        }
        finally { loading = false }
    }
    val state by vm.ui.collectAsStateWithLifecycle()
    val cacheRevision by OfflineEvents.revision.collectAsStateWithLifecycle()
    val copy by produceState<OfflineStatus?>(null,book.key,chapters,state.connectionRevision,cacheRevision) {
        try{value=if(imported || chapters.isEmpty())null else vm.inspectDownload(book,chapters.first().chapterId)}catch(e:CancellationException){throw e}catch(_:Exception){value=OfflineStatus()}
    }
    val listState=rememberLazyListState()
    val current = vm.positionOf(book)?.let { position ->
        chapters.filter { it.chapterId == position.chapterId && (it.offset ?: 0) <= position.offset }
            .maxByOrNull { it.offset ?: 0 }
    }
    LaunchedEffect(chapters) {
        val index = chapters.indexOf(current)
        if (index >= 0) listState.scrollToItem(index)
    }
    Column(Modifier.fillMaxSize().safeDrawingPadding().testTag("directory-screen")) {
        Row(Modifier.fillMaxWidth().padding(horizontal=8.dp),verticalAlignment=Alignment.CenterVertically) {
            PaperIconButton("back","返回",back,Modifier.testTag("directory-back"))
            Column(Modifier.weight(1f)) {
                DisplayText("目录",fontSize=17.sp,lineHeight=23.sp,fontWeight=FontWeight.SemiBold)
                DisplayText(book.title + if(chapters.isNotEmpty())" · ${chapters.size} 章" else "",
                    color=HomeMuted,fontSize=11.sp,maxLines=1,overflow=TextOverflow.Ellipsis)
            }
            PaperIconButton("refresh","刷新目录",{reload++},Modifier.testTag("directory-refresh"),enabled=!loading)
        }
        Surface(Modifier.padding(start=20.dp,top=6.dp,bottom=8.dp),shape=RoundedCornerShape(12.dp),color=MaterialTheme.colorScheme.surfaceContainer) {
            DisplayText(if(imported)"本地文件" else if(copy?.complete==true)"完整缓存" else "按章缓存",fontSize=11.sp,color=HomeMuted,
                modifier=Modifier.padding(horizontal=9.dp,vertical=4.dp).testTag("directory-cache-state"))
        }
        HorizontalDivider(color=HomeLine)
        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("directory-list"),state=listState) {
        itemsIndexed(chapters, key = { _, chapter -> chapter.key }) { index, chapter ->
            val cached = if (imported) "" else {
                val status by produceState("读取状态…",book.key,chapter.chapterId,state.connectionRevision,cacheRevision,copy?.complete) {
                    value=vm.chapterOfflineStatus(book,chapter.chapterId)
                }
                status
            }
            val active=chapter.key==current?.key
            val directoryAccent=glassColors().accent
            Row(Modifier.fillMaxWidth().background(if(active)glassColors().accent.copy(alpha=.08f) else Color.Transparent)
                .drawBehind{if(active)drawRect(directoryAccent,size=androidx.compose.ui.geometry.Size(3.dp.toPx(),size.height))}
                .clickable(enabled=!loading) { read(chapter) }.heightIn(min=52.dp).padding(horizontal=20.dp,vertical=10.dp),
                verticalAlignment=Alignment.CenterVertically,horizontalArrangement=Arrangement.spacedBy(10.dp)) {
                DisplayText((index+1).toString().padStart(2,'0'),fontFamily=FontFamily.Monospace,fontSize=11.sp,color=HomeMuted)
                Column(Modifier.weight(1f)) {
                    DisplayText(chapter.title, color = if (chapter.key == current?.key) glassColors().accent else HomeInk, fontSize = 14.sp)
                    if(cached.isNotBlank() && !(copy?.complete==true && cached=="可离线读"))DisplayText(cached,fontSize=11.sp,color=HomeMuted,modifier=Modifier.padding(top=5.dp).testTag("chapter-cache-${chapter.key}"))
                }
                if(active)Surface(shape=RoundedCornerShape(PaperSpec.SmallRadius),color=glassColors().accent.copy(alpha=.12f)) {
                    DisplayText("读到这里",color=glassColors().accent,fontSize=11.sp,modifier=Modifier.padding(horizontal=8.dp,vertical=4.dp))
                }
            }
            HorizontalDivider(color=HomeLine,modifier=Modifier.padding(start=49.dp,end=18.dp))
        }
        if (loading) item { CircularProgressIndicator(Modifier.padding(24.dp)) }
        if (!loading && chapters.isEmpty() && error == null) item { DisplayText("暂无可读章节。", Modifier.padding(24.dp), color = HomeMuted) }
        if (error != null) item { DisplayText(error!!, Modifier.padding(24.dp), color = Vermilion); TextButton(onClick = { reload++ }) { DisplayText("重试目录") } }
        item { Spacer(Modifier.height(16.dp)) }
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ReadingScreen(state: ReaderState, vm: ReaderViewModel, menu: Boolean, toggleMenu: () -> Unit, sheet: (String) -> Unit,overlayOpen:Boolean,nightToggle:()->Unit) {
    val paper = papers[state.settings.palette]
    Box(Modifier.fillMaxSize().background(Color(paper.background)).safeDrawingPadding()) {
        val chapter = state.chapter
        val originalText=remember(chapter){chapter?.text.orEmpty()}
        var menuProgress by remember(state.revision){mutableStateOf<Double?>(null)}
        var menuProgressLabel by remember(state.revision){mutableStateOf("—/— · —")}
        if (chapter != null && !state.loading && state.error == null) {
            AndroidView(factory = { context -> NativeReaderView(context) }, modifier = Modifier.fillMaxSize().testTag("native-reader"), update = { view ->
                view.setReadingInput(!menu && !overlayOpen,!overlayOpen)
                view.onBeforeTurn = vm::allowPageTurn
                view.onBoundary = vm::boundary; view.onMenu = toggleMenu; view.onPosition = vm::position
                view.onVisualPosition = vm::visualPosition
                // Disable the observer while a reused Android view still holds the previous chapter context.
                view.onShelfProgress=null
                view.bind(originalText, "${state.book!!.title} · ${chapter.title}", state.offset, state.revision, state.settings,
                    if(vm.isImportedBook(state.book!!))"本地文件 · 本机进度"else "BookHub · 本机进度",chapter.graphics,state.graphicId,chapter.paragraphs.isEmpty() && chapter.graphics.isNotEmpty(),pdfPage=state.book?.format=="PDF")
                view.updateProgressContext(state.chapters.indexOfFirst { it.id == chapter.id }, state.chapters.size,
                    state.chaptersComplete && state.progressOrderReliable, state.chapterLengths)
                val key=state.book!!.key
                val version=state.revision
                view.onShelfProgress={offset,graphic,snapshot->
                    vm.recordShelfProgress(key,version,offset,graphic,snapshot)
                    menuProgressLabel=view.compactProgressLabel
                    menuProgress=snapshot.bookPercentExact
                }
                view.emitShelfProgress()
            })
        }
        if (menu && !overlayOpen) {
            Surface(Modifier.align(Alignment.TopCenter).fillMaxWidth(), color = MaterialTheme.colorScheme.surface.copy(alpha=.94f), contentColor=HomeInk, shadowElevation = 3.dp) {
                Row(Modifier.padding(horizontal=10.dp,vertical=3.dp), verticalAlignment = Alignment.CenterVertically) {
                    PaperIconButton("back","返回书架",vm::backToShelf)
                    Column(Modifier.weight(1f).padding(horizontal=4.dp)) {
                        DisplayText(state.book!!.title,fontSize=15.sp,fontWeight=FontWeight.SemiBold,maxLines=1,overflow=TextOverflow.Ellipsis)
                        chapter?.title?.let{DisplayText(it,fontSize=11.sp,color=HomeMuted,maxLines=1,overflow=TextOverflow.Ellipsis)}
                    }
                    PaperIconButton("close","收起阅读菜单",toggleMenu)
                }
            }
            Surface(Modifier.align(Alignment.BottomCenter).fillMaxWidth().testTag("paper-reader-toolbar"),
                color=MaterialTheme.colorScheme.surface.copy(alpha=.94f),contentColor=HomeInk,
                shape=RoundedCornerShape(topStart=20.dp,topEnd=20.dp),shadowElevation=5.dp) {
                Column(Modifier.padding(horizontal=14.dp,vertical=8.dp)) {
                    val pdf=state.book?.format=="PDF"
                    Row(Modifier.fillMaxWidth(),verticalAlignment=Alignment.CenterVertically) {
                        ReaderTool("prev",if(pdf)"上一页"else"上一章"){vm.boundary(-1)}
                        Column(Modifier.weight(1f).padding(horizontal=5.dp),horizontalAlignment=Alignment.CenterHorizontally) {
                            menuProgress?.let{PaperProgressTrack(it,Modifier.fillMaxWidth().testTag("reader-menu-progress-track"))}
                            DisplayText(menuProgressLabel,fontSize=12.sp,color=HomeInk,modifier=Modifier.padding(top=6.dp).testTag("reader-menu-progress-label"),maxLines=1)
                        }
                        ReaderTool("next",if(pdf)"下一页"else"下一章"){vm.boundary(1)}
                    }
                    HorizontalDivider(color=HomeLine)
                    FlowRow(Modifier.fillMaxWidth(),horizontalArrangement=Arrangement.SpaceEvenly) {
                        ReaderTool("toc","目录"){sheet("toc")}
                        if(!pdf) {
                            ReaderTool("font","字体版式"){sheet("settings")}
                            ReaderTool("paper","纸张"){sheet("paper")}
                            ReaderTool("moon",if(state.settings.palette==3)"退出夜读"else"夜读",click=nightToggle)
                        }
                    }
                }
            }
        }
        if (state.loading) CircularProgressIndicator(Modifier.align(Alignment.Center), color = Vermilion)
        if (state.error != null) Column(Modifier.align(Alignment.Center)) {
            DisplayText("${state.book?.title.orEmpty()} · ${state.book?.format.orEmpty()}", modifier = Modifier.align(Alignment.CenterHorizontally).padding(horizontal = 24.dp), fontSize = 13.sp, color = Muted)
            ErrorPanel(vm::retry, vm::backToShelf, state.error)
            if(state.canReturnPage)TextButton(onClick=vm::returnReadablePage,modifier=Modifier.align(Alignment.CenterHorizontally).testTag("return-readable-page")){DisplayText("返回刚才那页")}
            if(state.error.contains("BH_VERSION"))TextButton(onClick=vm::recoverFromStart,modifier=Modifier.align(Alignment.CenterHorizontally)){DisplayText("从首个可读页恢复（保留旧记录）")}
            if(state.error.contains("BH_VERSION") && vm.hasPreservedPosition())TextButton(onClick=vm::restorePreservedPosition,modifier=Modifier.align(Alignment.CenterHorizontally)){DisplayText("恢复保留的旧记录并重试")}
            TextButton(onClick = { sheet("toc") }, modifier = Modifier.align(Alignment.CenterHorizontally)) { DisplayText("主动打开目录") }
        }
    }
}

@Composable
private fun ErrorPanel(retry: () -> Unit, back: () -> Unit, message: String = "请重试。已保存的进度会保留。") {
    Column(Modifier.padding(24.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        DisplayText("这一页，暂时没有打开", fontSize = 20.sp)
        DisplayText(message, color = Muted, modifier = Modifier.padding(vertical = 16.dp))
        Button(shape=androidx.compose.foundation.shape.RoundedCornerShape(PaperSpec.ButtonRadius), onClick = retry) { DisplayText("重试") }
        TextButton(onClick = back) { DisplayText("返回书架") }
    }
}
