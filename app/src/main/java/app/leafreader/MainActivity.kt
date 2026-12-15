package app.leafreader

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.runtime.*
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.testTag as coverSemanticsTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.leafreader.data.*
import app.leafreader.offline.OfflineEvents
import app.leafreader.offline.OfflineStatus
import app.leafreader.offline.OfflineUsageFormatting
import app.leafreader.reader.*
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay

internal val SavedBookIdentity = androidx.compose.ui.semantics.SemanticsPropertyKey<String>("SavedBookIdentity")

private val GalleryPaper = Color(0xFFF2F1EC)
private val ObsidianVoid = Color(0xFF05060A)
private val PitchInk = Color(0xFF090B10)
private val SlateMuted = Color(0xFF5A6070)
private val AcidVolt = Color(0xFFD4FF00)
private val CyberFlame = Color(0xFFFF3B1D)

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            MaterialTheme(
                colorScheme = if (isSystemInDarkTheme()) {
                    darkColorScheme(
                        primary = AcidVolt,
                        onPrimary = ObsidianVoid,
                        background = ObsidianVoid,
                        surface = Color(0xFF0F111A),
                        onBackground = Color(0xFFF7F8FA),
                        onSurface = Color(0xFFF7F8FA),
                        surfaceContainer = Color(0xFF171A27)
                    )
                } else {
                    lightColorScheme(
                        primary = CyberFlame,
                        onPrimary = Color.White,
                        background = GalleryPaper,
                        surface = GalleryPaper,
                        onBackground = PitchInk,
                        onSurface = PitchInk,
                        surfaceContainer = Color(0xFFEAE8E1)
                    )
                }
            ) {
                val vm: ReaderViewModel = viewModel(factory = object : androidx.lifecycle.ViewModelProvider.Factory {
                    @Suppress("UNCHECKED_CAST")
                    override fun <T : androidx.lifecycle.ViewModel> create(modelClass: Class<T>): T =
                        app.leafreader.sync.ShelfSyncRuntime.get(application).let { runtime ->
                            ReaderViewModel(
                                application,
                                sessionVault = runtime.vault,
                                offlineRuntime = runtime.downloads,
                                automaticShelfSync = runtime,
                                independentSources = listOf(GutenbergSource(application))
                            )
                        } as T
                })
                ReaderApp(vm) { immersive, dark ->
                    WindowCompat.getInsetsController(window, window.decorView).apply {
                        systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                        isAppearanceLightStatusBars = !dark
                        isAppearanceLightNavigationBars = !dark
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
    val visualContext = LocalContext.current
    val visualPrefs = remember(visualContext) { visualContext.getSharedPreferences("visual-effects-v1", android.content.Context.MODE_PRIVATE) }
    var navRefraction by remember(visualPrefs) { mutableStateOf(visualPrefs.getBoolean("nav-refraction", true)) }
    var hyperSkin by remember(visualPrefs) { mutableStateOf(HyperSkin.fromId(visualPrefs.getString("hyper-skin", HyperSkin.ACID.id))) }
    var detailId by rememberSaveable { mutableStateOf<String?>(null) }
    var directoryId by rememberSaveable { mutableStateOf<String?>(null) }
    var menu by rememberSaveable { mutableStateOf(false) }
    var sheet by rememberSaveable { mutableStateOf<String?>(null) }
    var hiddenCleaner by rememberSaveable { mutableStateOf(false) }
    val offlineEnabled = vm.offlineSourceEnabled()
    var hiddenClearTarget by remember(state.connectionRevision, offlineEnabled) { mutableStateOf<Book?>(null) }
    var addOpds by rememberSaveable { mutableStateOf(false) }
    var addLegado by rememberSaveable { mutableStateOf(false) }
    var sourceManager by rememberSaveable { mutableStateOf<String?>(null) }
    var sourceInfo by rememberSaveable { mutableStateOf(false) }
    var downloadId by rememberSaveable { mutableStateOf<String?>(null) }
    var clearDownloadId by rememberSaveable { mutableStateOf<String?>(null) }
    val shelfListState = rememberLazyListState()
    val findListState = rememberLazyListState()
    val settingsScrollState = rememberScrollState()
    var findSearch by rememberSaveable(state.connectionRevision, state.catalogId) { mutableStateOf(state.query) }
    var displayedConnectionRevision by rememberSaveable { mutableIntStateOf(state.connectionRevision) }
    LaunchedEffect(state.connectionRevision) {
        if (state.connectionRevision > 0) {
            sourceInfo = false; detailId = null; directoryId = null; downloadId = null; clearDownloadId = null
        }
        if (displayedConnectionRevision != state.connectionRevision) {
            shelfListState.scrollToItem(0); findListState.scrollToItem(0); displayedConnectionRevision = state.connectionRevision
        }
    }
    val reading = state.book != null
    val managing = state.shelfManaging
    val selectedKeys = state.shelfSelection
    var batchDownloadKeys by rememberSaveable(state.connectionRevision, state.topTab, reading) { mutableStateOf<List<String>?>(null) }
    var removeKeys by rememberSaveable(state.connectionRevision, state.topTab, reading) { mutableStateOf<List<String>?>(null) }
    val selected = state.shelfBooks.filter { it.key in selectedKeys }
    val snackbar = remember { SnackbarHostState() }
    val localPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) vm.importLocalBook(uri)
    }
    LaunchedEffect(state.localImportFeedback) {
        state.localImportFeedback?.let { message -> snackbar.showSnackbar(message); vm.consumeLocalImportFeedback(message) }
    }
    LaunchedEffect(state.membershipFeedback) {
        state.membershipFeedback?.let { message -> snackbar.showSnackbar(message); vm.consumeMembershipFeedback(message) }
    }
    var shelfActionId by remember(state.connectionRevision, state.topTab, reading) { mutableStateOf<String?>(null) }
    val offlineRevision by OfflineEvents.revision.collectAsStateWithLifecycle()
    LaunchedEffect(state.connectionRevision, offlineEnabled, state.topTab, reading) {
        if (!offlineEnabled || state.topTab != "settings" || reading) {
            hiddenCleaner = false; hiddenClearTarget = null
        }
    }
    val allBooks = (state.shelfBooks + state.books).distinctBy { it.key }
    val detail = allBooks.find { it.key == detailId }
    val directory = allBooks.find { it.key == directoryId }
    val read: (Book, DirectoryEntry?) -> Unit = { book, entry ->
        detailId = null; directoryId = null; sheet = null; menu = false
        vm.open(book, entry?.chapterId, chapterOffset = entry?.offset)
    }

    CompositionLocalProvider(LocalHyperSkin provides hyperSkin) {
        val homeDark = glassColors().dark
        LaunchedEffect(reading, menu, sheet, state.settings.palette, homeDark) {
            bars(reading && !menu && sheet == null, if (reading) state.settings.palette == 3 else homeDark)
        }
        BackHandler(managing || reading || detail != null || directory != null || state.topTab != "shelf") {
            when {
                managing -> vm.endShelfManagement()
                sheet != null -> sheet = null
                menu -> menu = false
                reading -> vm.backToShelf()
                directory != null -> directoryId = null
                detail != null -> detailId = null
                state.topTab == "find" && state.catalogCanBack -> vm.catalogBack()
                else -> vm.selectTab("shelf")
            }
        }
        val glassFrame: () -> Long = {
            shelfListState.firstVisibleItemIndex.toLong() * 1000003 + shelfListState.firstVisibleItemScrollOffset +
                findListState.firstVisibleItemIndex.toLong() * 1000033 + findListState.firstVisibleItemScrollOffset +
                settingsScrollState.value
        }
        GlassScene(
            navRefraction && !reading && detail == null && directory == null,
            glassFrame,
            motionSample = {
                when (state.topTab) {
                    "shelf" -> glassMotionSample("shelf", shelfListState)
                    "find" -> glassMotionSample("find", findListState)
                    else -> glassMotionSample("settings", settingsScrollState)
                }
            }
        ) {
            Surface(Modifier.fillMaxSize(), color = HomeCanvas, contentColor = HomeInk) {
                when {
                    reading -> ReadingScreen(state, vm, menu, { menu = !menu }, { sheet = it }, sheet != null)
                    directory != null -> DirectoryScreen(directory, vm, { directoryId = null }) { id -> read(directory, id) }
                    detail != null -> BookDetails(detail, vm, { detailId = null }, { directoryId = detail.key }, { downloadId = it.key }, { clearDownloadId = it.key }) { read(detail, null) }
                    else -> RefractionHomeScaffold(
                        state.topTab,
                        vm::selectTab,
                        navRefraction,
                        frameSignal = glassFrame,
                        snackbar = { SnackbarHost(snackbar) }
                    ) { padding ->
                        val direction = androidx.compose.ui.platform.LocalLayoutDirection.current
                        val body = Modifier.padding(
                            start = padding.calculateStartPadding(direction),
                            top = padding.calculateTopPadding(),
                            end = padding.calculateEndPadding(direction)
                        )
                        val bottom = padding.calculateBottomPadding()
                        when (state.topTab) {
                            "settings" -> HomeSettings(
                                state, vm, body, settingsScrollState,
                                downloads = { hiddenCleaner = true },
                                source = { sourceInfo = true },
                                addCatalog = { sourceManager = "opds" },
                                addRules = { sourceManager = "legado" },
                                bottomSpace = bottom,
                                refraction = navRefraction,
                                refractionChange = { navRefraction = it; visualPrefs.edit().putBoolean("nav-refraction", it).apply() },
                                skin = hyperSkin,
                                skinChange = { hyperSkin = it; visualPrefs.edit().putString("hyper-skin", it.id).apply() }
                            )
                            "find" -> FindBooks(
                                state, vm, body, findListState, findSearch,
                                searchChange = { findSearch = it; vm.clearSearch() },
                                detail = { detailId = it.key },
                                read = { read(it, null) },
                                directory = { directoryId = it.key },
                                add = { vm.addToShelf(it) },
                                bottomSpace = bottom
                            )
                            else -> Shelf(
                                state, vm, body, shelfListState,
                                read = { read(it, null) },
                                actions = { shelfActionId = it.key },
                                managing = managing,
                                selected = selected.map { it.key }.toSet(),
                                manage = vm::manageShelf,
                                exit = vm::endShelfManagement,
                                toggle = vm::toggleShelfSelection,
                                selectAll = vm::selectAllShelf,
                                download = { batchDownloadKeys = selected.map { it.key } },
                                remove = { removeKeys = selected.map { it.key } },
                                importLocal = { localPicker.launch(arrayOf("application/epub+zip", "application/pdf")) },
                                bottomSpace = bottom
                            )
                        }
                    }
                }
            }
            val cSheet = glassColors()
            if (sheet == "toc" && state.book != null) {
                ModalBottomSheet(
                    onDismissRequest = { sheet = null },
                    shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
                    containerColor = cSheet.card,
                    contentColor = HomeInk
                ) {
                    DirectoryContent(state.book!!, vm, Modifier.fillMaxWidth().heightIn(max = 520.dp)) { id -> read(state.book!!, id) }
                }
            }
            if (sheet == "settings") {
                ModalBottomSheet(
                    onDismissRequest = { sheet = null },
                    shape = RoundedCornerShape(topStart = 32.dp, topEnd = 32.dp),
                    containerColor = Color(0xFF0C0E16),
                    contentColor = Color.White,
                    dragHandle = null
                ) {
                    ReaderControls(state.settings, vm::settings)
                }
            }
            if (hiddenCleaner && offlineEnabled) HiddenCopyCleaner(state, vm, { hiddenCleaner = false }) { hiddenClearTarget = it }
            if (addOpds) OpdsSubscriptionDialog(state, vm) { addOpds = false }
            sourceManager?.let { kind ->
                val providers = vm.publicSources().filter { if (kind == "opds") it is OpdsSource else it is LegadoSource }
                SourceManagement(
                    kind, providers, { sourceManager = null },
                    add = { sourceManager = null; if (kind == "opds") addOpds = true else addLegado = true },
                    open = { id -> sourceManager = null; vm.selectCatalog(id); vm.selectTab("find") }
                )
            }
            if (addLegado) LegadoImportScreen(state, vm) { addLegado = false }
            if (sourceInfo) SourceConnectionDialog(state, vm.ownOrigin(), { vm.cancelConnection(); sourceInfo = false }, vm::connect, vm::signOut)
            allBooks.firstOrNull { it.key == shelfActionId }?.let { book ->
                ShelfBookActions(
                    book, state, vm,
                    dismiss = { shelfActionId = null },
                    remove = { shelfActionId = null; removeKeys = listOf(book.key) },
                    download = { shelfActionId = null; downloadId = book.key },
                    cancel = { vm.cancelDownload(book) },
                    clear = { clearDownloadId = book.key }
                )
            }
            allBooks.firstOrNull { it.key == downloadId }?.let { book ->
                var metered by remember(book.key) { mutableStateOf(false) }
                AlertDialog(
                    onDismissRequest = { downloadId = null },
                    shape = RoundedCornerShape(28.dp),
                    containerColor = cSheet.card,
                    title = { DisplayText("下载整本", fontWeight = FontWeight.ExtraBold) },
                    text = {
                        Column(
                            Modifier.heightIn(max = minOf(360.dp, androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp * .5f))
                                .verticalScroll(rememberScrollState())
                        ) {
                            DisplayText(book.title, fontWeight = FontWeight.Bold)
                            DisplayText(
                                if (vm.isPublicBook(book)) "按当前书源下载整本，完成后可离线阅读。"
                                else "默认只在不计费 Wi-Fi 下下载。任务由系统后台安排，已校验内容可在中断后继续使用。",
                                fontSize = 13.sp,
                                lineHeight = 20.sp,
                                color = HomeMuted,
                                modifier = Modifier.padding(vertical = 12.dp)
                            )
                            DownloadNetworkChoice(metered) { metered = it }
                        }
                    },
                    confirmButton = {
                        Button(
                            onClick = { vm.download(book, metered); downloadId = null },
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = cSheet.accent, contentColor = cSheet.onAccent)
                        ) {
                            DisplayText(if (vm.isPublicBook(book)) "下载" else "加入下载队列", fontWeight = FontWeight.ExtraBold)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { downloadId = null }) { DisplayText("取消", color = HomeMuted) }
                    }
                )
            }
            batchDownloadKeys?.let { keys ->
                val targets = state.shelfBooks.filter { it.key in keys && vm.downloadsAvailable(it) }
                var metered by remember(keys) { mutableStateOf(false) }
                val revision = state.connectionRevision
                AlertDialog(
                    onDismissRequest = { batchDownloadKeys = null },
                    shape = RoundedCornerShape(28.dp),
                    containerColor = cSheet.card,
                    modifier = Modifier.testTag("batch-download-dialog"),
                    title = { DisplayText("批量下载", fontWeight = FontWeight.ExtraBold) },
                    text = {
                        Column(
                            Modifier.heightIn(max = minOf(360.dp, androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp * .5f))
                                .verticalScroll(rememberScrollState())
                        ) {
                            DisplayText(
                                if (targets.any { vm.isPublicBook(it) }) "选中 ${keys.size} 本，可下载 ${targets.size} 本。已有完整副本或在途任务会跳过。"
                                else "选中 ${keys.size} 本，当前账号可下载 ${targets.size} 本。已有完整下载或在途任务会跳过。",
                                fontSize = 14.sp,
                                lineHeight = 20.sp
                            )
                            DisplayText(
                                targets.joinToString("、") { it.title },
                                fontSize = 12.sp,
                                color = HomeMuted,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(vertical = 12.dp)
                            )
                            DownloadNetworkChoice(metered) { metered = it }
                        }
                    },
                    confirmButton = {
                        Button(
                            enabled = targets.isNotEmpty(),
                            onClick = { vm.downloadSelection(keys.toSet(), revision, metered); batchDownloadKeys = null },
                            shape = RoundedCornerShape(16.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = cSheet.accent, contentColor = cSheet.onAccent)
                        ) {
                            DisplayText(if (targets.any { vm.isPublicBook(it) }) "开始下载" else "加入下载队列", fontWeight = FontWeight.ExtraBold)
                        }
                    },
                    dismissButton = {
                        TextButton(onClick = { batchDownloadKeys = null }) { DisplayText("取消", color = HomeMuted) }
                    }
                )
            }
            removeKeys?.let { keys ->
                val targets = state.shelfBooks.filter { it.key in keys }
                val revision = state.connectionRevision
                GlassRemoveConfirmation(
                    targets.isNotEmpty() && targets.none { vm.membershipBusy(it) },
                    dismiss = { removeKeys = null },
                    remove = { vm.removeFromShelf(keys.toSet(), revision); removeKeys = null }
                )
            }
            (hiddenClearTarget ?: allBooks.firstOrNull { it.key == clearDownloadId })?.let { book ->
                val hidden = hiddenClearTarget != null
                val revision = state.connectionRevision
                val close = { hiddenClearTarget = null; clearDownloadId = null }
                AlertDialog(
                    onDismissRequest = close,
                    shape = RoundedCornerShape(28.dp),
                    containerColor = cSheet.card,
                    title = { DisplayText("清除下载", fontWeight = FontWeight.ExtraBold) },
                    text = {
                        Column(
                            Modifier.heightIn(max = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp * .5f)
                                .verticalScroll(rememberScrollState())
                        ) {
                            DisplayText(book.title, fontWeight = FontWeight.Bold, modifier = Modifier.padding(bottom = 12.dp))
                            DisplayText(
                                if (hidden) "清除当前账号这本已移出书架的书的缓存、当前进度和历史恢复位置，并取消下载任务。保持已移出状态，不影响登录和其他书。"
                                else "清除此书的本机缓存、当前阅读进度和历史恢复位置，并取消下载任务。保留书架项和登录，下次从头阅读。",
                                fontSize = 13.sp,
                                lineHeight = 20.sp,
                                color = HomeMuted
                            )
                        }
                    },
                    confirmButton = {
                        TextButton(
                            onClick = { if (hidden) vm.clearHiddenDownload(book, revision) else vm.clearDownload(book); close() },
                            colors = ButtonDefaults.textButtonColors(contentColor = cSheet.coral)
                        ) {
                            DisplayText("清除缓存与进度", fontWeight = FontWeight.ExtraBold)
                        }
                    },
                    dismissButton = { TextButton(onClick = close) { DisplayText("取消", color = HomeMuted) } }
                )
            }
            var confirmLocalChoice by remember(state.connectionRevision, state.shelfDifference?.token) { mutableStateOf(false) }
            state.shelfDifference?.takeIf { state.showShelfChoice }?.let { difference ->
                val enabled = !state.shelfChoiceBusy && vm.bookHubConnected() && !state.offline
                if (!confirmLocalChoice) {
                    AlertDialog(
                        onDismissRequest = vm::postponeShelfDifference,
                        shape = RoundedCornerShape(28.dp),
                        containerColor = cSheet.card,
                        modifier = Modifier.testTag("shelf-difference"),
                        title = { DisplayText("书架不一致", fontWeight = FontWeight.ExtraBold) },
                        text = {
                            Column(
                                Modifier.heightIn(max = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp * .5f)
                                    .verticalScroll(rememberScrollState()),
                                verticalArrangement = Arrangement.spacedBy(8.dp)
                            ) {
                                DisplayText("本机多 ${difference.addRemote.size} 本 · BookHub 多 ${difference.removeRemote.size} 本", fontSize = 13.sp, color = HomeMuted)
                                if (difference.skipped.isNotEmpty()) DisplayText("${difference.skipped.size} 本无法识别，将跳过", fontSize = 12.sp, color = HomeMuted)
                                FilledTonalButton(
                                    onClick = { if (difference.removeRemote.isNotEmpty()) confirmLocalChoice = true else vm.chooseShelfDifference(difference.token, true) },
                                    enabled = enabled,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth().testTag("shelf-choice-local")
                                ) { DisplayText("以本机为准", fontWeight = FontWeight.Bold) }
                                OutlinedButton(
                                    onClick = { vm.chooseShelfDifference(difference.token, false) },
                                    enabled = enabled,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.fillMaxWidth().testTag("shelf-choice-merge")
                                ) { DisplayText("从 BookHub 补到本机") }
                            }
                        },
                        confirmButton = { TextButton(onClick = vm::postponeShelfDifference, modifier = Modifier.testTag("shelf-choice-later")) { DisplayText("暂不") } }
                    )
                }
                if (confirmLocalChoice) {
                    AlertDialog(
                        onDismissRequest = { confirmLocalChoice = false },
                        shape = RoundedCornerShape(28.dp),
                        containerColor = cSheet.card,
                        modifier = Modifier.testTag("shelf-local-confirm"),
                        title = { DisplayText("从 BookHub 移出 ${difference.removeRemote.size} 本？", fontWeight = FontWeight.ExtraBold) },
                        text = {
                            Column(
                                Modifier.heightIn(max = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp * .5f)
                                    .verticalScroll(rememberScrollState())
                            ) {
                                DisplayText("仅改书架名单，保留本机缓存和进度。", fontSize = 12.sp, color = HomeMuted, modifier = Modifier.padding(bottom = 12.dp))
                                difference.removeRemote.forEach { DisplayText(it.title, fontSize = 14.sp, modifier = Modifier.padding(vertical = 4.dp)) }
                            }
                        },
                        confirmButton = {
                            TextButton(
                                enabled = enabled,
                                onClick = { confirmLocalChoice = false; vm.chooseShelfDifference(difference.token, true) },
                                colors = ButtonDefaults.textButtonColors(contentColor = cSheet.coral),
                                modifier = Modifier.testTag("shelf-local-execute")
                            ) { DisplayText("移出并同步", fontWeight = FontWeight.ExtraBold) }
                        },
                        dismissButton = { TextButton(onClick = { confirmLocalChoice = false }) { DisplayText("返回", color = HomeMuted) } }
                    )
                }
            }
            if (state.notice != null) {
                AlertDialog(
                    onDismissRequest = vm::dismissNotice,
                    shape = RoundedCornerShape(26.dp),
                    containerColor = cSheet.card,
                    text = { DisplayText(state.notice!!, lineHeight = 22.sp) },
                    confirmButton = { TextButton(onClick = vm::dismissNotice) { DisplayText("知道了", fontWeight = FontWeight.ExtraBold) } }
                )
            }
        }
    }
}

@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class, ExperimentalLayoutApi::class)
@Composable
private fun Shelf(
    state: ReaderState,
    vm: ReaderViewModel,
    modifier: Modifier,
    listState: LazyListState,
    read: (Book) -> Unit,
    actions: (Book) -> Unit,
    managing: Boolean,
    selected: Set<String>,
    manage: () -> Unit,
    exit: () -> Unit,
    toggle: (String) -> Unit,
    selectAll: () -> Unit,
    download: () -> Unit,
    remove: () -> Unit,
    importLocal: () -> Unit,
    bottomSpace: Dp = 0.dp
) {
    val c = glassColors()
    PullToRefreshBox(
        isRefreshing = state.shelfLoading || state.syncingShelf,
        onRefresh = vm::refreshShelf,
        modifier = modifier.fillMaxSize().testTag("shelf-refresh").semantics {
            customActions = listOf(CustomAccessibilityAction("刷新书架") { vm.refreshShelf(); true })
        }
    ) {
        LazyColumn(
            Modifier.fillMaxSize()
                .padding(horizontal = 18.dp)
                .testTag("shelf-list")
                .semantics { this[GlassMotionObservation] = glassMotionSample("shelf", listState) },
            state = listState,
            contentPadding = PaddingValues(bottom = bottomSpace + 14.dp)
        ) {
            item {
                Column(Modifier.padding(top = 16.dp, bottom = 10.dp)) {
                    // Kinetic Header
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        StatusPill(if (state.remote && state.offline) "● OFFLINE" else "● LIVE SYNC", accent = true)
                        Text(
                            "${state.shelfBooks.size}".padStart(2, '0') + " VOLS",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 11.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = HomeMuted
                        )
                    }
                    Row(
                        Modifier.fillMaxWidth().padding(top = 6.dp),
                        verticalAlignment = Alignment.Bottom
                    ) {
                        Row(
                            Modifier.weight(1f),
                            verticalAlignment = Alignment.Bottom,
                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                        ) {
                            DisplayText(
                                "书架",
                                fontSize = 34.sp,
                                lineHeight = 38.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                            Text(
                                "SHELF",
                                fontFamily = FontFamily.Monospace,
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = HomeInk.copy(alpha = .35f),
                                modifier = Modifier.padding(bottom = 4.dp)
                            )
                        }
                        if (!managing) {
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                                TextButton(
                                    onClick = importLocal,
                                    enabled = !state.localImportBusy,
                                    shape = RoundedCornerShape(999.dp),
                                    colors = ButtonDefaults.textButtonColors(
                                        containerColor = c.accent,
                                        contentColor = c.onAccent
                                    ),
                                    contentPadding = PaddingValues(horizontal = 13.dp, vertical = 6.dp),
                                    modifier = Modifier.heightIn(min = 36.dp).testTag("shelf-import-local")
                                ) {
                                    DisplayText(if (state.localImportBusy) "导入中…" else "+ 导入本地", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                                }
                                TextButton(
                                    onClick = manage,
                                    shape = RoundedCornerShape(999.dp),
                                    colors = ButtonDefaults.textButtonColors(
                                        containerColor = c.card,
                                        contentColor = c.ink
                                    ),
                                    contentPadding = PaddingValues(horizontal = 13.dp, vertical = 6.dp),
                                    modifier = Modifier.heightIn(min = 36.dp)
                                        .border(1.2.dp, c.ink.copy(alpha = .12f), RoundedCornerShape(999.dp))
                                        .testTag("shelf-manage")
                                ) {
                                    DisplayText("管理", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                                }
                            }
                        }
                    }

                    if (managing) {
                        // Cyber Dot-Matrix Batch Command Pod
                        Column(
                            Modifier.fillMaxWidth()
                                .padding(top = 12.dp)
                                .shadow(16.dp, RoundedCornerShape(24.dp), clip = false)
                                .clip(RoundedCornerShape(24.dp))
                                .background(Color(0xFF0B0D14))
                                .dotMatrix()
                                .border(1.5.dp, c.heroAccent, RoundedCornerShape(24.dp))
                                .padding(horizontal = 16.dp, vertical = 14.dp)
                        ) {
                            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                                DisplayText(
                                    "已选 ${selected.size} 本",
                                    fontSize = 16.sp,
                                    fontWeight = FontWeight.ExtraBold,
                                    color = c.heroAccent,
                                    modifier = Modifier.weight(1f).testTag("shelf-selected-count")
                                )
                                TextButton(onClick = exit, modifier = Modifier.testTag("shelf-manage-exit")) {
                                    DisplayText("退出管理", fontWeight = FontWeight.ExtraBold, color = Color.White)
                                }
                            }
                            FlowRow(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                TextButton(
                                    onClick = selectAll,
                                    enabled = state.shelfBooks.isNotEmpty(),
                                    shape = RoundedCornerShape(14.dp),
                                    colors = ButtonDefaults.textButtonColors(
                                        containerColor = Color.White.copy(alpha = .12f),
                                        contentColor = Color.White
                                    ),
                                    modifier = Modifier.testTag("shelf-select-all")
                                ) {
                                    DisplayText(
                                        if (selected.size == state.shelfBooks.size && selected.isNotEmpty()) "取消全选" else "全选当前列表",
                                        fontWeight = FontWeight.ExtraBold
                                    )
                                }
                                Button(
                                    colors = ButtonDefaults.buttonColors(containerColor = c.heroAccent, contentColor = c.heroAccentFg),
                                    shape = RoundedCornerShape(14.dp),
                                    onClick = download,
                                    enabled = state.shelfBooks.any { it.key in selected && vm.downloadsAvailable(it) },
                                    modifier = Modifier.testTag("shelf-batch-download")
                                ) {
                                    DisplayText("下载选中", fontWeight = FontWeight.ExtraBold)
                                }
                                TextButton(
                                    onClick = remove,
                                    enabled = selected.isNotEmpty(),
                                    colors = ButtonDefaults.textButtonColors(
                                        containerColor = c.coral.copy(alpha = .20f),
                                        contentColor = Color(0xFFFF4D7D)
                                    ),
                                    shape = RoundedCornerShape(14.dp),
                                    modifier = Modifier.testTag("shelf-batch-remove")
                                ) {
                                    DisplayText("移出书架", fontWeight = FontWeight.ExtraBold)
                                }
                            }
                            DisplayText(
                                "${state.shelfBooks.size} 本 · 点书籍选择，可多选",
                                color = Color.White.copy(alpha = .65f),
                                fontSize = 11.sp,
                                lineHeight = 16.sp,
                                modifier = Modifier.padding(top = 6.dp)
                            )
                        }
                    } else {
                        DisplayText(
                            "${state.shelfBooks.size} 本 · 最近阅读排序" + if (state.remote && state.offline) " · 离线" else "",
                            color = HomeMuted,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.SemiBold,
                            lineHeight = 17.sp,
                            modifier = Modifier.padding(top = 4.dp).testTag("shelf-book-count")
                        )

                        // Asymmetric 2-Tile Mini Bento Strip when books exist
                        if (state.shelfBooks.isNotEmpty()) {
                            val activeReads = state.shelfBooks.count { vm.positionOf(it) != null }
                            Row(
                                Modifier.fillMaxWidth().padding(top = 12.dp),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                Column(
                                    Modifier.weight(1f)
                                        .editorialCard(c, corner = 22.dp)
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("PULSE · 在读", fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = HomeMuted)
                                        Text("ACTIVE", fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = c.jade)
                                    }
                                    Row(
                                        Modifier.fillMaxWidth().padding(top = 10.dp),
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        verticalAlignment = Alignment.Bottom
                                    ) {
                                        Row(verticalAlignment = Alignment.Bottom, horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                                            Text("$activeReads", fontFamily = FontFamily.Monospace, fontSize = 22.sp, fontWeight = FontWeight.ExtraBold, color = HomeInk)
                                            Text("/ ${state.shelfBooks.size}", fontFamily = FontFamily.Monospace, fontSize = 11.sp, fontWeight = FontWeight.Bold, color = HomeMuted)
                                        }
                                        Row(horizontalArrangement = Arrangement.spacedBy(3.dp), verticalAlignment = Alignment.Bottom, modifier = Modifier.height(22.dp)) {
                                            listOf(0.4f, 0.68f, 0.52f, 1.0f).forEachIndexed { idx, h ->
                                                Box(
                                                    Modifier.width(4.dp)
                                                        .fillMaxHeight(h)
                                                        .clip(RoundedCornerShape(2.dp))
                                                        .background(if (idx == 3) c.accent else HomeMuted.copy(alpha = .4f))
                                                )
                                            }
                                        }
                                    }
                                }

                                Column(
                                    Modifier.weight(1f)
                                        .clip(RoundedCornerShape(22.dp))
                                        .background(c.accent)
                                        .clickable(enabled = !state.localImportBusy, onClick = importLocal)
                                        .padding(14.dp),
                                    verticalArrangement = Arrangement.SpaceBetween
                                ) {
                                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween) {
                                        Text("LOCAL DROP", fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = c.onAccent)
                                        Text("↗", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = c.onAccent)
                                    }
                                    Column(Modifier.padding(top = 10.dp)) {
                                        DisplayText("秒传原本", fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = c.onAccent)
                                        Text("EPUB / PDF", fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = c.onAccent.copy(alpha = .8f))
                                    }
                                }
                            }
                        }
                    }
                }
            }

            itemsIndexed(state.shelfBooks, key = { _, b -> b.key }) { index, book ->
                val isSelected = book.key in selected
                val hasProgress = vm.positionOf(book) != null
                val isHero = index == 0 && !managing && state.shelfBooks.size >= 2
                val touch = if (managing) {
                    Modifier.toggleable(value = isSelected, role = Role.Checkbox, onValueChange = { toggle(book.key) })
                } else {
                    Modifier.combinedClickable(
                        role = Role.Button,
                        onClickLabel = "阅读或继续阅读",
                        onClick = { read(book) },
                        onLongClickLabel = "书籍操作",
                        onLongClick = { actions(book) }
                    )
                }

                if (isHero) {
                    // Holographic Dot-Matrix Dark Hero Poster Card with Tilted 3D Cover & Equalizer Bars
                    Box(
                        Modifier.fillMaxWidth()
                            .padding(vertical = 7.dp)
                            .shadow(20.dp, RoundedCornerShape(28.dp), clip = false, spotColor = c.heroAccent.copy(alpha = .28f))
                            .clip(RoundedCornerShape(28.dp))
                            .background(heroGradient(c))
                            .dotMatrix()
                            .border(1.4.dp, Color.White.copy(alpha = .18f), RoundedCornerShape(28.dp))
                            .then(touch)
                            .padding(18.dp)
                            .testTag("shelf-book-${book.id}")
                            .semantics { this[SavedBookIdentity] = book.key }
                    ) {
                        Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.SpaceBetween,
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Box(
                                    Modifier.clip(RoundedCornerShape(999.dp))
                                        .background(Color.White.copy(alpha = .12f))
                                        .padding(horizontal = 10.dp, vertical = 4.dp)
                                ) {
                                    Text(
                                        if (hasProgress) "▶ NOW READING" else "★ FEATURED DROP",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 10.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = c.heroAccent
                                    )
                                }
                                Box(
                                    Modifier.clip(RoundedCornerShape(999.dp))
                                        .background(c.heroAccent)
                                        .padding(horizontal = 14.dp, vertical = 6.dp)
                                ) {
                                    Text(
                                        if (hasProgress) "RESUME ↗" else "READ NOW ↗",
                                        fontFamily = FontFamily.Monospace,
                                        fontSize = 11.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        color = c.heroAccentFg
                                    )
                                }
                            }
                            CompositionLocalProvider(LocalContentColor provides Color.White) {
                                CompactBookRow(
                                    book = book,
                                    state = state,
                                    vm = vm,
                                    modifier = Modifier,
                                    summary = if (hasProgress) "从上次位置继续阅读" else book.description.ifBlank { "尚未开始阅读" },
                                    badge = if (hasProgress) "续读" else null,
                                    forceDarkCard = true,
                                    tiltedCover = true
                                )
                            }
                            EqualizerBars(
                                fraction = if (hasProgress) 0.64f else 0.14f,
                                activeColor = c.heroAccent
                            )
                        }
                    }
                } else {
                    Box(
                        Modifier.fillMaxWidth()
                            .padding(vertical = 5.dp)
                            .editorialCard(c, corner = 22.dp)
                            .then(
                                if (managing && isSelected) Modifier.border(2.2.dp, c.accent, RoundedCornerShape(22.dp))
                                else Modifier
                            )
                            .then(touch)
                            .padding(horizontal = 14.dp, vertical = 8.dp)
                            .testTag("shelf-book-${book.id}")
                            .semantics { this[SavedBookIdentity] = book.key }
                    ) {
                        CompactBookRow(
                            book = book,
                            state = state,
                            vm = vm,
                            modifier = Modifier,
                            summary = if (hasProgress) "从上次位置继续阅读" else book.description.ifBlank { "尚未开始阅读" },
                            badge = if (hasProgress) "续读" else null
                        ) {
                            if (managing) {
                                Checkbox(checked = isSelected, onCheckedChange = null)
                            }
                        }
                    }
                }
            }

            if (state.shelfHasMore && !state.shelfLoading) {
                item {
                    OutlinedButton(
                        onClick = vm::loadMoreShelf,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp)
                    ) {
                        DisplayText("加载更多书架", fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
            if (state.localShelfWarning != null) {
                item {
                    DisplayText(state.localShelfWarning, color = MaterialTheme.colorScheme.error, fontSize = 12.sp, modifier = Modifier.padding(top = 8.dp))
                }
            }
            if (state.shelfError != null) {
                item {
                    Column(
                        Modifier.fillMaxWidth()
                            .padding(vertical = 12.dp)
                            .editorialCard(c, corner = 22.dp)
                            .padding(16.dp)
                    ) {
                        DisplayText(state.shelfError, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                        TextButton(onClick = vm::refreshShelf, modifier = Modifier.padding(top = 4.dp)) { DisplayText("重试", fontWeight = FontWeight.ExtraBold) }
                    }
                }
            }
            if (!state.shelfLoading && state.shelfBooks.isEmpty() && state.shelfError == null) {
                item {
                    // Brutalist Kinetic "00" Poster Empty State
                    Column(
                        Modifier.fillMaxWidth()
                            .padding(top = 18.dp)
                            .shadow(20.dp, RoundedCornerShape(30.dp), clip = false)
                            .clip(RoundedCornerShape(30.dp))
                            .background(heroGradient(c))
                            .dotMatrix()
                            .border(1.4.dp, Color.White.copy(alpha = .16f), RoundedCornerShape(30.dp))
                            .padding(horizontal = 24.dp, vertical = 32.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            "00",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 72.sp,
                            lineHeight = 72.sp,
                            fontWeight = FontWeight.Black,
                            color = Color.White.copy(alpha = .10f)
                        )
                        Box(
                            Modifier.offset(y = (-14).dp)
                                .size(58.dp)
                                .graphicsLayer { rotationZ = -6f }
                                .clip(RoundedCornerShape(18.dp))
                                .background(c.heroAccent),
                            contentAlignment = Alignment.Center
                        ) {
                            Text("✦", fontSize = 24.sp, fontWeight = FontWeight.Black, color = c.heroAccentFg)
                        }
                        DisplayText(
                            "书架还是空的，可以找书或导入本地 EPUB、PDF。",
                            color = Color.White.copy(alpha = .78f),
                            textAlign = TextAlign.Center,
                            fontSize = 14.sp,
                            lineHeight = 22.sp,
                            modifier = Modifier.padding(bottom = 18.dp)
                        )
                        Button(
                            onClick = { vm.selectTab("find") },
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = c.heroAccent, contentColor = c.heroAccentFg),
                            contentPadding = PaddingValues(horizontal = 28.dp, vertical = 12.dp),
                            modifier = Modifier.testTag("empty-shelf-find")
                        ) {
                            DisplayText("去找书", fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
            }
            item { Spacer(Modifier.height(20.dp)) }
        }
    }
}

@Composable
private fun CompactBookRow(
    book: Book,
    state: ReaderState,
    vm: ReaderViewModel,
    modifier: Modifier,
    summary: String,
    displayTitle: String = book.title,
    badge: String? = null,
    forceDarkCard: Boolean = false,
    tiltedCover: Boolean = false,
    trailing: @Composable RowScope.() -> Unit = {}
) {
    val c = glassColors()
    val titleColor = if (forceDarkCard) Color.White else c.ink
    val subColor = if (forceDarkCard) Color(0xFFA0A8BA) else HomeMuted
    val pillAccent = if (forceDarkCard) c.heroAccent else c.accent
    val pillAccentFg = if (forceDarkCard) c.heroAccentFg else c.onAccent
    Row(
        modifier.fillMaxWidth().padding(vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        val cover by produceState<android.graphics.Bitmap?>(
            null, book.key, vm, state.connectionRevision, state.shelfRevision, state.downloadRevision
        ) {
            value = null
            value = vm.shelfCover(book)
        }
        ShelfCover(book, cover, displayTitle, tilted = tiltedCover)
        Column(Modifier.weight(1f)) {
            DisplayText(
                displayTitle,
                color = titleColor,
                fontSize = 16.sp,
                lineHeight = 22.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.testTag("book-title-${book.id}")
            )
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                modifier = Modifier.padding(top = 4.dp)
            ) {
                DisplayText(
                    book.author.ifBlank { "作者未提供" },
                    color = subColor,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.SemiBold,
                    lineHeight = 16.sp,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f, fill = false)
                )
                if (book.format.isNotBlank()) {
                    Box(
                        Modifier.clip(RoundedCornerShape(6.dp))
                            .background(if (forceDarkCard) Color.White.copy(alpha = .14f) else c.ink.copy(alpha = if (c.dark) .12f else .07f))
                            .padding(horizontal = 6.dp, vertical = 1.dp)
                    ) {
                        Text(
                            book.format,
                            fontFamily = FontFamily.Monospace,
                            fontSize = 9.sp,
                            lineHeight = 13.sp,
                            color = subColor,
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }
                if (badge != null) {
                    Box(
                        Modifier.clip(RoundedCornerShape(6.dp))
                            .background(pillAccent)
                            .padding(horizontal = 6.dp, vertical = 1.dp)
                    ) {
                        DisplayText(badge, fontSize = 9.sp, lineHeight = 13.sp, color = pillAccentFg, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
            DisplayText(
                summary.replace(Regex("\\s+"), " ").trim(),
                color = subColor.copy(alpha = .92f),
                fontSize = 12.sp,
                lineHeight = 17.sp,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(top = 4.dp)
            )
        }
        trailing()
    }
}

@Composable
private fun DownloadNetworkChoice(metered: Boolean, change: (Boolean) -> Unit) {
    val c = glassColors()
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(
            Modifier.fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (!metered) c.accent.copy(alpha = .15f) else c.ink.copy(alpha = .04f))
                .testTag("download-wifi")
                .selectable(selected = !metered, onClick = { change(false) }, role = Role.RadioButton)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(selected = !metered, onClick = null)
            DisplayText("仅不计费 Wi-Fi", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
        Row(
            Modifier.fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(if (metered) c.accent.copy(alpha = .15f) else c.ink.copy(alpha = .04f))
                .testTag("download-metered")
                .selectable(selected = metered, onClick = { change(true) }, role = Role.RadioButton)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RadioButton(selected = metered, onClick = null)
            DisplayText("允许本次使用流量或其他网络", fontSize = 14.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

/** Magazine-Brutalist graphic poster cover with oversized cropped glyph watermark & corner format sticker. */
@Composable
private fun ShelfCover(book: Book, image: android.graphics.Bitmap?, displayTitle: String = book.title, tilted: Boolean = false) {
    val seed = book.color.takeIf { it ushr 24 != 0L } ?: 0xFFFF2E93
    val baseColor = Color(seed)
    val shape = RoundedCornerShape(14.dp)
    val converted = app.leafreader.text.ChineseDisplay.text(LocalContext.current, displayTitle)
    Box(
        Modifier.size(56.dp, 76.dp)
            .then(if (tilted) Modifier.graphicsLayer { rotationZ = -4f } else Modifier)
            .glassPart()
            .shadow(10.dp, shape, clip = false, spotColor = baseColor.copy(alpha = .48f))
            .clearAndSetSemantics {
                coverSemanticsTag = if (image == null) "shelf-placeholder-${book.id}" else "shelf-real-cover-${book.id}"
            }
            .clip(shape)
            .background(Brush.linearGradient(listOf(baseColor, Color(0xFF0A0C14))))
            .border(1.1.dp, Color.White.copy(alpha = .34f), shape)
    ) {
        Text(
            converted.take(1),
            fontWeight = FontWeight.Black,
            color = Color.White.copy(alpha = .20f),
            fontSize = 46.sp,
            lineHeight = 46.sp,
            maxLines = 1,
            modifier = Modifier.align(Alignment.BottomEnd).offset(x = 6.dp, y = 8.dp)
        )
        Canvas(Modifier.fillMaxSize()) {
            drawLine(Color.White.copy(alpha = .28f), Offset(6.dp.toPx(), 0f), Offset(6.dp.toPx(), size.height), 1.dp.toPx())
        }
        Text(
            converted.take(6).chunked(3).joinToString("\n"),
            fontWeight = FontWeight.ExtraBold,
            color = Color.White,
            fontSize = 10.sp,
            lineHeight = 13.sp,
            maxLines = if (androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.8f) 1 else 2,
            modifier = Modifier.align(Alignment.TopStart).padding(start = 10.dp, top = 8.dp, end = 4.dp)
        )
        if (book.format.isNotBlank() && androidx.compose.ui.platform.LocalDensity.current.fontScale < 1.5f) {
            Box(
                Modifier.align(Alignment.BottomStart)
                    .padding(start = 9.dp, bottom = 6.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Color.Black.copy(alpha = .38f))
                    .padding(horizontal = 4.dp, vertical = 1.dp)
            ) {
                Text(book.format, fontFamily = FontFamily.Monospace, fontSize = 7.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
            }
        }
        if (image != null) {
            Image(
                image.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier.fillMaxSize().background(Color(0xFFE5EAF3))
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun HomeSettings(
    state: ReaderState,
    vm: ReaderViewModel,
    modifier: Modifier,
    scroll: androidx.compose.foundation.ScrollState,
    downloads: () -> Unit,
    source: () -> Unit,
    addCatalog: () -> Unit = {},
    addRules: () -> Unit = {},
    bottomSpace: Dp = 0.dp,
    refraction: Boolean = true,
    refractionChange: (Boolean) -> Unit = {},
    skin: HyperSkin = HyperSkin.ACID,
    skinChange: (HyperSkin) -> Unit = {}
) {
    val c = glassColors()
    val versionContext = LocalContext.current
    val installedVersion = remember(versionContext) {
        runCatching { versionContext.packageManager.getPackageInfo(versionContext.packageName, 0).versionName?.takeIf { it.isNotBlank() } }.getOrNull() ?: "—"
    }
    val revision by OfflineEvents.revision.collectAsStateWithLifecycle()
    val enabled = vm.offlineSourceEnabled()
    var reload by remember { mutableIntStateOf(0) }
    var loading by remember(state.connectionRevision, enabled) { mutableStateOf(false) }
    var error by remember(state.connectionRevision, enabled) { mutableStateOf(false) }
    var usage by remember(state.connectionRevision, enabled) { mutableStateOf(OfflineManagementSnapshot()) }
    LaunchedEffect(state.connectionRevision, enabled, revision, state.shelfRevision, state.downloadRevision, reload) {
        loading = true; error = false
        try {
            delay(250); usage = vm.offlineUsage()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            error = true
        } finally {
            loading = false
        }
    }
    Column(
        modifier.fillMaxSize()
            .verticalScroll(scroll)
            .padding(horizontal = 18.dp)
            .padding(bottom = bottomSpace + 14.dp)
            .testTag("settings-page")
    ) {
        StatusPill("SYSTEM MATRIX", accent = true, modifier = Modifier.padding(top = 16.dp))
        Row(
            Modifier.padding(top = 6.dp, bottom = 14.dp),
            verticalAlignment = Alignment.Bottom,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            DisplayText("设置", fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.ExtraBold)
            Text(
                "CONTROL",
                fontFamily = FontFamily.Monospace,
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                color = HomeInk.copy(alpha = .35f),
                modifier = Modifier.padding(bottom = 4.dp)
            )
        }

        // Live 3-Skin Avant-Garde Switcher Bar
        Column(
            Modifier.fillMaxWidth()
                .padding(bottom = 18.dp)
                .editorialCard(c, corner = 22.dp)
                .padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            SectionEyebrow("HYPER SKIN // 潮流皮肤")
            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(6.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                HyperSkin.entries.forEach { preset ->
                    val active = skin == preset
                    Box(
                        Modifier.clip(RoundedCornerShape(14.dp))
                            .background(if (active) preset.accentDark else c.ink.copy(alpha = .06f))
                            .clickable { skinChange(preset) }
                            .padding(horizontal = 12.dp, vertical = 8.dp)
                    ) {
                        Text(
                            preset.label,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = if (active) preset.accentDarkFg else c.ink
                        )
                    }
                }
            }
        }

        // Group 1: 书源矩阵 (keeps uniform right-aligned `$tag-arrow` contract)
        SectionEyebrow("书源", Modifier.padding(start = 4.dp, bottom = 10.dp))
        Column(Modifier.fillMaxWidth().editorialCard(c, corner = 24.dp).padding(horizontal = 16.dp, vertical = 6.dp)) {
            SourceSettingsRow("BookHub", vm.bookHubConnectionLabel(), "settings-source", open = source)
            val gutenberg = vm.publicSources().firstOrNull { it.id == GutenbergSource.SOURCE }
            SourceSettingsRow("古登堡计划", "中文公版书", "settings-gutenberg", enabled = gutenberg != null) {
                gutenberg?.let { vm.selectCatalog(it.id); vm.selectTab("find") }
            }
            SourceSettingsRow("OPDS 订阅", "${vm.publicSources().count { it is OpdsSource }} 个订阅", "settings-opds", open = addCatalog)
            SourceSettingsRow("Legado 书源", "${vm.publicSources().count { it is LegadoSource }} 个书源", "settings-legado", showDivider = false, open = addRules)
        }

        Spacer(Modifier.height(20.dp))

        // Group 2: Cyber Storage Vault & Auto-Download Pod
        SectionEyebrow("LOCAL VAULT // 离线与存储", Modifier.padding(start = 4.dp, bottom = 10.dp))
        Column(
            Modifier.fillMaxWidth()
                .shadow(16.dp, RoundedCornerShape(26.dp), clip = false)
                .clip(RoundedCornerShape(26.dp))
                .background(Color(0xFF0B0D14))
                .dotMatrix()
                .border(1.2.dp, Color.White.copy(alpha = .14f), RoundedCornerShape(26.dp))
                .padding(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            if (usage.available) {
                DisplayText(
                    "下载与缓存：" + OfflineUsageFormatting.bytes(usage.totalBytes),
                    fontSize = 17.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = c.heroAccent,
                    modifier = Modifier.testTag("offline-total-bytes")
                )
                EqualizerBars(
                    fraction = if (usage.totalBytes > 0L) 0.72f else 0.08f,
                    activeColor = c.heroAccent
                )
                DisplayText(
                    "本地导入：" + OfflineUsageFormatting.bytes(usage.importedBytes),
                    fontSize = 12.sp,
                    lineHeight = 18.sp,
                    color = Color.White.copy(alpha = .72f),
                    modifier = Modifier.testTag("offline-local-import-bytes")
                )
            } else if (!loading && !error) {
                DisplayText("登录原账号后可查看离线副本", fontSize = 12.sp, color = Color.White.copy(alpha = .72f))
            }
            if (error) {
                DisplayText("占用统计失败，请重试", fontSize = 12.sp, color = c.coral)
            }

            FlowRow(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Button(
                    onClick = { reload++ },
                    enabled = !loading,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = c.heroAccent, contentColor = c.heroAccentFg),
                    modifier = Modifier.testTag("offline-refresh-usage")
                ) {
                    DisplayText(if (loading) "正在统计本机占用…" else "刷新本机占用", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                }
                TextButton(
                    onClick = downloads,
                    enabled = enabled,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.textButtonColors(
                        containerColor = Color.White.copy(alpha = .10f),
                        contentColor = Color.White
                    ),
                    modifier = Modifier.testTag("offline-management")
                ) {
                    DisplayText("清理已移出书架的副本", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
        }

        Spacer(Modifier.height(14.dp))

        // Group 3: Toggles & Build Version Pod
        Column(Modifier.fillMaxWidth().editorialCard(c, corner = 24.dp).padding(horizontal = 16.dp, vertical = 8.dp)) {
            DownloadPreferenceRow("加书后自动下载", state.automaticWifi, true, "automatic-wifi", vm::automaticWifi)
            HorizontalDivider(color = HomeLine)
            DownloadPreferenceRow("仅在不计费 Wi-Fi 下自动下载", state.automaticWifiOnly, state.automaticWifi, "automatic-wifi-only", vm::automaticWifiOnly)
            HorizontalDivider(color = HomeLine)
            Row(Modifier.fillMaxWidth().heightIn(min = 54.dp), verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    DisplayText("玻璃效果", fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                    Text("AGSL PRISM REFRACTION · API 33+", fontFamily = FontFamily.Monospace, fontSize = 10.sp, color = HomeMuted)
                }
                Switch(
                    checked = refraction,
                    onCheckedChange = refractionChange,
                    enabled = android.os.Build.VERSION.SDK_INT >= 33,
                    modifier = Modifier.testTag("nav-refraction-toggle").semantics { contentDescription = "玻璃效果" }
                )
            }
            HorizontalDivider(color = HomeLine)
            Row(
                Modifier.fillMaxWidth().padding(vertical = 14.dp),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                DisplayText("版本", fontSize = 13.sp, fontWeight = FontWeight.Bold, color = HomeMuted)
                StatusPill(installedVersion, accent = true, modifier = Modifier.testTag("settings-version-value"))
            }
        }
        Spacer(Modifier.height(28.dp))
    }
}

@Composable
private fun HiddenCopyCleaner(state: ReaderState, vm: ReaderViewModel, dismiss: () -> Unit, clear: (Book) -> Unit) {
    val c = glassColors()
    val revision by OfflineEvents.revision.collectAsStateWithLifecycle()
    var reload by remember { mutableIntStateOf(0) }
    var loading by remember(state.connectionRevision) { mutableStateOf(true) }
    var error by remember(state.connectionRevision) { mutableStateOf(false) }
    var snapshot by remember(state.connectionRevision) { mutableStateOf(OfflineManagementSnapshot()) }
    LaunchedEffect(state.connectionRevision, revision, state.shelfRevision, reload) {
        loading = true; error = false
        try {
            delay(150); snapshot = vm.hiddenCopiesSnapshot()
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            error = true
        } finally {
            loading = false
        }
    }
    AlertDialog(
        onDismissRequest = dismiss,
        shape = RoundedCornerShape(28.dp),
        containerColor = c.card,
        modifier = Modifier.testTag("hidden-copy-cleaner"),
        title = { DisplayText("清理已移出书架的副本", fontWeight = FontWeight.ExtraBold) },
        text = {
            LazyColumn(Modifier.fillMaxWidth().heightIn(max = 440.dp).testTag("hidden-copy-list")) {
                item {
                    DisplayText(
                        "仅当前启用服务与账号中已移出的书。按文件大小列出，不逐本校验正文；清除会单独确认，同时删除该书缓存和进度，保持已移出状态。",
                        fontSize = 12.sp,
                        lineHeight = 19.sp,
                        color = HomeMuted,
                        modifier = Modifier.padding(bottom = 10.dp)
                    )
                }
                items(snapshot.books, key = { it.key }) { book ->
                    Column(
                        Modifier.fillMaxWidth()
                            .padding(vertical = 6.dp)
                            .clip(RoundedCornerShape(16.dp))
                            .background(c.ink.copy(alpha = .05f))
                            .padding(12.dp)
                    ) {
                        DisplayText(book.title, fontWeight = FontWeight.ExtraBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
                        DisplayText(
                            "占用：" + OfflineUsageFormatting.bytes(snapshot.bytesByBook[book.key] ?: 0L),
                            fontSize = 12.sp,
                            color = HomeMuted,
                            modifier = Modifier.padding(top = 4.dp).testTag("offline-book-bytes-${book.id}")
                        )
                        vm.downloadTaskLabel(book)?.let { DisplayText(it, fontSize = 12.sp, color = HomeMuted) }
                        TextButton(
                            onClick = { clear(book) },
                            enabled = !loading && !error,
                            colors = ButtonDefaults.textButtonColors(contentColor = c.coral),
                            modifier = Modifier.testTag("hidden-clear-${book.id}")
                        ) {
                            DisplayText("清除副本…", fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
                if (loading) {
                    item { DisplayText("正在读取已移出项目的本机占用…", fontSize = 12.sp, color = HomeMuted) }
                } else if (error) {
                    item {
                        DisplayText("读取失败，原文件与进度保留；已有项目为上次快照。", fontSize = 12.sp, color = MaterialTheme.colorScheme.error)
                        TextButton(onClick = { reload++ }) { DisplayText("重试") }
                    }
                } else if (snapshot.books.isEmpty()) {
                    item {
                        DisplayText(
                            "没有当前账号已移出书架的副本或待取消任务。",
                            fontSize = 12.sp,
                            color = HomeMuted,
                            modifier = Modifier.padding(vertical = 12.dp).testTag("hidden-copy-empty")
                        )
                    }
                }
            }
        },
        confirmButton = { TextButton(onClick = dismiss) { DisplayText("关闭", fontWeight = FontWeight.ExtraBold) } }
    )
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun ShelfBookActions(
    book: Book,
    state: ReaderState,
    vm: ReaderViewModel,
    dismiss: () -> Unit,
    remove: () -> Unit,
    download: () -> Unit,
    cancel: () -> Unit,
    clear: () -> Unit
) {
    val contentRevision by OfflineEvents.revision.collectAsStateWithLifecycle()
    val imported = vm.isImportedBook(book)
    val localPresent by produceState<Boolean?>(null, book.key, state.shelfRevision, state.downloadRevision) {
        value = null
        if (imported) {
            try { value = vm.localCopyPresent(book) }
            catch (e: CancellationException) { throw e }
            catch (_: Exception) {}
        }
    }
    val available = vm.downloadsAvailable(book)
    val busy = vm.downloadBusy(book)
    var recheck by remember(book.key) { mutableIntStateOf(0) }
    var inspectionError by remember(book.key) { mutableStateOf(false) }
    val copy by produceState<OfflineStatus?>(null, book.key, state.connectionRevision, contentRevision, recheck) {
        value = null; inspectionError = false
        if (imported) return@produceState
        delay(180)
        try { value = vm.inspectDownload(book) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { inspectionError = true }
    }
    val task = vm.downloadTaskLabel(book)
    val clearing = book.key in state.clearingBooks
    val memberBusy = vm.membershipBusy(book)
    val pendingCleanup = vm.cleanupPending(book)
    val content = copy?.let { if (it.complete) "完整缓存" else if (it.saved > 0) "部分缓存" else "未缓存" }
    val headline = when {
        clearing -> "正在清理"
        pendingCleanup -> "清理未完成"
        imported -> if (localPresent == false) "本地副本缺失 · 请重新导入" else "本地文件"
        copy?.complete == true -> "完整缓存"
        task != null -> task.substringBefore(" · ")
        inspectionError -> "状态暂不可用"
        copy == null -> "缓存状态…"
        else -> content.orEmpty()
    }
    val c = glassColors()
    val tint = when {
        copy?.complete == true -> c.jade
        inspectionError || task?.startsWith("下载失败") == true -> c.coral
        else -> HomeMuted
    }
    val maxHeight = androidx.compose.ui.platform.LocalConfiguration.current.screenHeightDp.dp * .86f
    val glassBackdrop = LocalGlassBackdrop.current
    val readability = remember { GlassReadability() }
    ModalBottomSheet(
        onDismissRequest = dismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Color.Transparent,
        contentColor = HomeInk,
        shape = RoundedCornerShape(30.dp),
        contentWindowInsets = { WindowInsets.safeDrawing },
        dragHandle = null,
        modifier = Modifier.padding(horizontal = 12.dp).padding(bottom = 8.dp).testTag("shelf-book-actions")
    ) {
        CompositionLocalProvider(LocalGlassReadability provides readability) {
            Column(
                Modifier.fillMaxWidth()
                    .heightIn(max = maxHeight)
                    .softGlass(RoundedCornerShape(30.dp), c, paintBackground = glassBackdrop == null)
                    .refractNav(glassBackdrop, c, glassBackdrop?.frameSignal ?: { 0L }, cornerDp = 30f, clear = true, readability = readability)
                    .testTag("book-actions-glass")
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 20.dp)
                    .padding(bottom = 18.dp)
            ) {
                Box(Modifier.fillMaxWidth().padding(top = 10.dp, bottom = 12.dp), contentAlignment = Alignment.Center) {
                    Box(Modifier.size(40.dp, 4.dp).clip(RoundedCornerShape(2.dp)).background(HomeMuted.copy(alpha = .35f)))
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.Top) {
                    Column(Modifier.weight(1f).padding(end = 8.dp)) {
                        DisplayText(
                            book.title,
                            fontSize = 20.sp,
                            lineHeight = 26.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = if (androidx.compose.ui.platform.LocalDensity.current.fontScale >= 1.4f) 2 else 3,
                            overflow = TextOverflow.Ellipsis,
                            modifier = Modifier.testTag("book-actions-title").glassReadable()
                        )
                        if (book.author.isNotBlank()) {
                            DisplayText(book.author, fontSize = 12.sp, fontWeight = FontWeight.SemiBold, color = HomeMuted, modifier = Modifier.padding(top = 3.dp).glassReadable())
                        }
                    }
                    TextButton(
                        onClick = dismiss,
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.textButtonColors(containerColor = c.ink.copy(alpha = .08f), contentColor = HomeInk),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 5.dp)
                    ) {
                        DisplayText("关闭", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = HomeInk, maxLines = 1, modifier = Modifier.glassReadable())
                    }
                }
                Column(
                    Modifier.padding(top = 12.dp, bottom = 12.dp)
                        .then(if (recheck > 0) Modifier.testTag("download-check-result-${book.id}") else Modifier)
                        .semantics { liveRegion = androidx.compose.ui.semantics.LiveRegionMode.Polite }
                ) {
                    Row(
                        Modifier.clip(RoundedCornerShape(999.dp))
                            .background(tint.copy(alpha = .16f))
                            .padding(horizontal = 12.dp, vertical = 5.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Canvas(Modifier.size(7.dp)) { drawCircle(tint) }
                        DisplayText(
                            headline,
                            fontSize = 13.sp,
                            lineHeight = 18.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = HomeInk,
                            modifier = Modifier.padding(start = 7.dp).testTag("download-status-${book.id}").glassReadable()
                        )
                    }
                }
                if (vm.canManageOffline(book)) {
                    if (!clearing && busy) {
                        BookActionRow("取消下载", 2, Modifier.testTag("cancel-download-${book.id}"), onClick = cancel, highlight = true)
                    } else if (!clearing && !pendingCleanup && available && copy != null && copy?.complete != true) {
                        BookActionRow(
                            if (task?.startsWith("下载失败") == true) "重试下载" else if (copy!!.saved > 0) "继续下载" else "下载整本",
                            0,
                            Modifier.testTag("download-book-${book.id}"),
                            onClick = download,
                            highlight = true
                        )
                    }
                }
                if (vm.canManageOffline(book) || vm.isOnShelf(book)) {
                    HorizontalDivider(color = HomeLine, modifier = Modifier.padding(vertical = 10.dp).testTag("book-actions-separator"))
                    if (vm.canManageOffline(book)) {
                        BookActionRow("清除下载", null, Modifier.testTag("clear-download-${book.id}"), enabled = !clearing, onClick = clear)
                    }
                    if (vm.isOnShelf(book)) {
                        if (vm.pendingShelfRemoval(book)) {
                            BookActionRow("取消移除", null, Modifier.testTag("cancel-remove-${book.id}"), enabled = !clearing, onClick = { vm.cancelShelfRemoval(book) })
                        } else {
                            BookActionRow("移出书架", null, Modifier.testTag("remove-book-${book.id}"), enabled = !clearing && !memberBusy, destructive = true, onClick = remove)
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun BookActionRow(
    label: String,
    icon: Int?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    highlight: Boolean = false,
    destructive: Boolean = false,
    onClick: () -> Unit
) {
    val c = glassColors()
    val bg = when {
        highlight -> c.accent
        destructive -> c.coral.copy(alpha = .14f)
        else -> Color.Transparent
    }
    val fg = when {
        !enabled -> HomeMuted.copy(alpha = .50f)
        highlight -> c.onAccent
        destructive -> c.coral
        else -> HomeInk
    }
    Row(
        modifier.fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(bg)
            .clickable(enabled = enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 52.dp)
            .padding(horizontal = 14.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) {
            Canvas(Modifier.size(21.dp).glassReadable()) {
                val w = size.width; val h = size.height; val stroke = 1.9.dp.toPx()
                fun line(x1: Float, y1: Float, x2: Float, y2: Float) =
                    drawLine(fg, Offset(w * x1, h * y1), Offset(w * x2, h * y2), strokeWidth = stroke, cap = StrokeCap.Round)
                when (icon) {
                    0 -> {
                        line(.5f, .12f, .5f, .62f); line(.3f, .43f, .5f, .63f); line(.7f, .43f, .5f, .63f)
                        line(.2f, .72f, .2f, .85f); line(.2f, .85f, .8f, .85f); line(.8f, .85f, .8f, .72f)
                    }
                    1 -> {
                        drawCircle(fg, radius = w * .37f, style = Stroke(stroke))
                        line(.3f, .5f, .44f, .63f); line(.44f, .63f, .7f, .36f)
                    }
                    else -> drawRoundRect(fg, Offset(w * .26f, h * .26f), Size(w * .48f, h * .48f), CornerRadius(3.dp.toPx()))
                }
            }
            Spacer(Modifier.width(14.dp))
        }
        Column(Modifier.weight(1f)) {
            DisplayText(
                label,
                fontSize = 15.sp,
                lineHeight = 22.sp,
                color = fg,
                fontWeight = FontWeight.ExtraBold,
                modifier = Modifier.glassReadable()
            )
        }
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun FindBooks(
    state: ReaderState,
    vm: ReaderViewModel,
    modifier: Modifier,
    listState: LazyListState,
    search: String,
    searchChange: (String) -> Unit,
    detail: (Book) -> Unit,
    read: (Book) -> Unit,
    directory: (Book) -> Unit,
    add: (Book) -> Unit,
    bottomSpace: Dp = 0.dp
) {
    val c = glassColors()
    val keyboard = LocalSoftwareKeyboardController.current
    val submit = { if (search.isNotBlank()) { keyboard?.hide(); vm.search(search) } }
    LazyColumn(
        modifier.fillMaxSize()
            .padding(horizontal = 18.dp)
            .testTag("find-list")
            .semantics { this[GlassMotionObservation] = glassMotionSample("find", listState) },
        state = listState,
        contentPadding = PaddingValues(bottom = bottomSpace + 14.dp)
    ) {
        item {
            StatusPill("DISCOVERY RADAR", accent = true, modifier = Modifier.padding(top = 16.dp))
            Row(
                Modifier.padding(top = 6.dp, bottom = 14.dp),
                verticalAlignment = Alignment.Bottom,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                DisplayText("找书", fontSize = 34.sp, lineHeight = 38.sp, fontWeight = FontWeight.ExtraBold)
                Text(
                    "EXPLORE",
                    fontFamily = FontFamily.Monospace,
                    fontSize = 12.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = HomeInk.copy(alpha = .35f),
                    modifier = Modifier.padding(bottom = 4.dp)
                )
            }
        }
        if (vm.publicSources().isNotEmpty()) {
            item {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(bottom = 16.dp)) {
                    FilterChip(
                        selected = state.catalogId == "bookhub",
                        onClick = { vm.selectCatalog("bookhub") },
                        shape = RoundedCornerShape(999.dp),
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = c.ink,
                            selectedLabelColor = c.canvas
                        ),
                        label = { DisplayText("BookHub", fontWeight = FontWeight.ExtraBold) },
                        modifier = Modifier.testTag("source-bookhub")
                    )
                    for (provider in vm.publicSources()) {
                        FilterChip(
                            selected = state.catalogId == provider.id,
                            onClick = { vm.selectCatalog(provider.id) },
                            shape = RoundedCornerShape(999.dp),
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = c.ink,
                                selectedLabelColor = c.canvas
                            ),
                            label = { DisplayText(provider.label, fontWeight = FontWeight.ExtraBold) },
                            modifier = Modifier.testTag(if (provider.id == GutenbergSource.SOURCE) "source-gutenberg" else "source-${provider.id}")
                        )
                    }
                }
            }
        }
        if (!state.remote && !state.publicCatalog) {
            item {
                Column(
                    Modifier.fillMaxWidth()
                        .editorialCard(c, corner = 26.dp)
                        .padding(22.dp)
                ) {
                    DisplayText(
                        "登录 BookHub，搜索并添加书籍到书架。",
                        color = HomeMuted,
                        fontSize = if (c.dark) 15.sp else 14.sp,
                        lineHeight = 22.sp,
                        modifier = Modifier.padding(bottom = 16.dp)
                    )
                    Button(
                        onClick = { vm.selectTab("settings") },
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
                        modifier = Modifier.testTag("find-login")
                    ) {
                        DisplayText("前往设置登录", fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
        }
        if (state.remote || state.publicCatalog) {
            item {
                SectionEyebrow(
                    if (state.catalogId == GutenbergSource.SOURCE) "中文公版书"
                    else if (state.publicCatalog) state.catalogLabel else "在我的服务中找书",
                    Modifier.padding(bottom = 10.dp)
                )
                OutlinedTextField(
                    value = search,
                    onValueChange = searchChange,
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                        .testTag("find-search-input")
                        .semantics { contentDescription = "书名或作者" },
                    placeholder = { DisplayText("输入书名或作者", fontSize = 14.sp, fontWeight = FontWeight.SemiBold) },
                    shape = RoundedCornerShape(22.dp),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = c.card,
                        unfocusedContainerColor = c.card,
                        focusedBorderColor = c.ink,
                        unfocusedBorderColor = c.ink.copy(alpha = .35f)
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search),
                    keyboardActions = KeyboardActions(onSearch = { submit() }),
                    trailingIcon = {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (search.isNotEmpty()) {
                                IconButton(
                                    onClick = { searchChange("") },
                                    modifier = Modifier.testTag("find-search-clear").semantics { contentDescription = "清空搜索" }
                                ) {
                                    DisplayText("×", fontSize = 22.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                            IconButton(
                                onClick = submit,
                                enabled = search.isNotBlank() && !state.findLoading,
                                modifier = Modifier.testTag("find-search-submit").semantics { contentDescription = "搜索" }
                            ) {
                                if (c.dark) DisplayText("⌕", fontSize = 24.sp) else HomeSearchGlyph()
                            }
                        }
                    }
                )
                Spacer(Modifier.height(16.dp))
            }
        }
        if ((state.remote || state.publicCatalog) && state.query.isBlank() && !state.catalogBrowsing) {
            item {
                Column(
                    Modifier.fillMaxWidth()
                        .editorialCard(c, corner = 24.dp)
                        .padding(20.dp)
                ) {
                    if (state.publicCatalog && vm.catalogCanBrowse()) {
                        Button(
                            onClick = { vm.browsePublic() },
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
                            modifier = Modifier.padding(bottom = 12.dp).testTag("browse-gutenberg")
                        ) {
                            DisplayText(if (state.catalogId == GutenbergSource.SOURCE) "浏览中文书目" else "浏览目录", fontWeight = FontWeight.ExtraBold)
                        }
                    }
                    DisplayText(
                        "输入关键词并搜索，结果会显示在这里。",
                        color = HomeMuted,
                        fontSize = if (c.dark) 13.sp else 14.sp,
                        lineHeight = if (c.dark) TextUnit.Unspecified else 22.sp,
                        modifier = Modifier.testTag("find-unsubmitted")
                    )
                }
            }
        }
        if ((state.remote || state.publicCatalog) && (state.query.isNotBlank() || state.catalogBrowsing)) {
            if (state.catalogCanBack) {
                item {
                    TextButton(onClick = vm::catalogBack, modifier = Modifier.padding(bottom = 4.dp).testTag("catalog-back")) {
                        DisplayText("← 返回上级", fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
            items(state.catalogSections, key = { it.href }) { section ->
                Row(
                    Modifier.fillMaxWidth()
                        .padding(vertical = 4.dp)
                        .editorialCard(c, corner = 18.dp)
                        .clickable { vm.navigateCatalog(section) }
                        .padding(horizontal = 16.dp, vertical = 14.dp)
                        .testTag("catalog-section-${section.title}"),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    DisplayText(section.title, fontWeight = FontWeight.ExtraBold, modifier = Modifier.weight(1f))
                    Text("↗", fontFamily = FontFamily.Monospace, color = HomeInk, fontSize = 15.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
            if (state.books.isNotEmpty()) {
                item {
                    SectionEyebrow(if (state.catalogBrowsing) "书目" else "搜索结果", Modifier.padding(top = 6.dp, bottom = 10.dp))
                }
            }
            items(state.books, key = { it.key }) { book ->
                Column(
                    Modifier.fillMaxWidth()
                        .padding(vertical = 6.dp)
                        .editorialCard(c, corner = 24.dp)
                        .padding(horizontal = 14.dp, vertical = 10.dp)
                ) {
                    CompactBookRow(
                        book, state, vm,
                        Modifier.clickable { detail(book) }.testTag("find-book-${book.id}"),
                        book.description.ifBlank { "暂无简介" },
                        displayTitle = book.title
                    )
                    HorizontalDivider(color = HomeLine, thickness = .8.dp, modifier = Modifier.padding(top = 6.dp).glassPart())
                    FlowRow(Modifier.fillMaxWidth().padding(top = 6.dp), horizontalArrangement = Arrangement.End) {
                        TextButton(
                            onClick = { directory(book) },
                            modifier = Modifier.testTag("find-directory-${book.id}")
                        ) { DisplayText("目录", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold) }
                        TextButton(
                            onClick = { read(book) },
                            modifier = Modifier.testTag("find-read-${book.id}")
                        ) { DisplayText(if (vm.positionOf(book) == null) "阅读" else "继续阅读", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold) }
                        Button(
                            enabled = vm.canAddBook(book),
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
                            onClick = { add(book) },
                            modifier = Modifier.padding(start = 4.dp).testTag("add-shelf-${book.id}")
                        ) {
                            DisplayText(
                                if (vm.membershipBusy(book)) "正在加入…" else if (vm.canAddBook(book)) "加入书架" else "正在确认书架状态",
                                fontSize = 12.sp,
                                fontWeight = FontWeight.ExtraBold
                            )
                        }
                    }
                }
            }
            state.catalogNote?.let { note ->
                item { DisplayText(note, color = HomeMuted, fontSize = 11.sp, modifier = Modifier.padding(top = 8.dp).testTag("catalog-note")) }
            }
            if (state.findLoading) {
                item {
                    Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                        CircularProgressIndicator(color = c.accent)
                    }
                }
            }
            if (state.hasMore && !state.findLoading) {
                item {
                    OutlinedButton(
                        onClick = vm::loadMore,
                        shape = RoundedCornerShape(18.dp),
                        modifier = Modifier.fillMaxWidth().padding(top = 8.dp).testTag("find-load-more")
                    ) {
                        DisplayText("加载更多", fontWeight = FontWeight.ExtraBold)
                    }
                }
            }
            if (state.findError != null) {
                item {
                    Column(Modifier.padding(vertical = 16.dp)) {
                        DisplayText(state.findError, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                        TextButton(onClick = vm::retrySearch) { DisplayText("重试搜索", fontWeight = FontWeight.ExtraBold) }
                    }
                }
            }
            if (!state.findLoading && state.books.isEmpty() && state.catalogSections.isEmpty() && state.findError == null) {
                item {
                    DisplayText(
                        if (state.hasMore) "这一页没有可添加的书籍，可继续加载。" else "没有可添加的书籍：可能已在书架，或没有匹配结果。",
                        color = HomeMuted,
                        fontSize = if (c.dark) 13.sp else 14.sp,
                        lineHeight = if (c.dark) TextUnit.Unspecified else 22.sp,
                        modifier = Modifier.padding(top = 8.dp).testTag("find-empty")
                    )
                }
            }
            item {
                DisplayText(
                    if (state.publicCatalog) "仅加入本机书架" else "加入书架保存在当前服务与账号的本机书架。",
                    color = HomeMuted,
                    fontSize = 11.sp,
                    modifier = Modifier.padding(top = 14.dp, bottom = 25.dp)
                )
            }
        }
    }
}

@Composable
private fun BookCover(book: Book, modifier: Modifier, tilted: Boolean = false) {
    val base = Color(book.color.takeIf { it ushr 24 != 0L } ?: 0xFFFF2E93)
    val shape = RoundedCornerShape(18.dp)
    val titleStr = app.leafreader.text.ChineseDisplay.text(LocalContext.current, book.title)
    BoxWithConstraints(
        modifier
            .then(if (tilted) Modifier.graphicsLayer { rotationZ = -4f } else Modifier)
            .shadow(18.dp, shape, clip = false, spotColor = base.copy(alpha = .50f))
            .clip(shape)
            .background(Brush.linearGradient(listOf(base, Color(0xFF0A0C14))))
            .border(1.2.dp, Color.White.copy(alpha = .34f), shape)
    ) {
        val compact = maxWidth < 80.dp
        Text(
            titleStr.take(1),
            fontWeight = FontWeight.Black,
            color = Color.White.copy(alpha = .20f),
            fontSize = if (compact) 42.sp else 80.sp,
            lineHeight = if (compact) 42.sp else 80.sp,
            maxLines = 1,
            modifier = Modifier.align(Alignment.BottomEnd).offset(x = 8.dp, y = 10.dp)
        )
        Canvas(Modifier.fillMaxSize()) {
            drawLine(Color.White.copy(alpha = .26f), Offset(9.dp.toPx(), 0f), Offset(9.dp.toPx(), size.height), 1.dp.toPx())
        }
        Text(
            if (compact) titleStr.take(2) else titleStr.chunked(3).joinToString("\n"),
            color = Color.White,
            fontSize = if (compact) 14.sp else 18.sp,
            lineHeight = if (compact) 20.sp else 24.sp,
            maxLines = if (compact) 1 else 4,
            overflow = TextOverflow.Ellipsis,
            fontWeight = FontWeight.ExtraBold,
            modifier = Modifier.align(Alignment.TopStart).padding(if (compact) 8.dp else 16.dp, if (compact) 12.dp else 16.dp)
        )
        Box(
            Modifier.align(Alignment.BottomStart)
                .padding(start = 15.dp, bottom = 11.dp)
                .clip(RoundedCornerShape(5.dp))
                .background(Color.Black.copy(alpha = .40f))
                .padding(horizontal = 6.dp, vertical = 2.dp)
        ) {
            Text(
                book.format.ifBlank { "LEAF" },
                fontFamily = FontFamily.Monospace,
                color = Color.White,
                fontSize = 8.sp,
                fontWeight = FontWeight.ExtraBold
            )
        }
    }
}

@Composable
private fun DownloadPreferenceRow(label: String, checked: Boolean, enabled: Boolean, tag: String, change: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 56.dp)
            .toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = change)
            .testTag(tag)
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        DisplayText(
            label,
            fontSize = 15.sp,
            lineHeight = 22.sp,
            fontWeight = FontWeight.ExtraBold,
            color = if (enabled) HomeInk else HomeMuted,
            modifier = Modifier.weight(1f)
        )
        Switch(checked = checked, onCheckedChange = null, enabled = enabled)
    }
}

@Composable
private fun BookDetails(
    book: Book,
    vm: ReaderViewModel,
    back: () -> Unit,
    directory: () -> Unit,
    download: (Book) -> Unit,
    clear: (Book) -> Unit,
    read: () -> Unit
) {
    var display by remember(book.key) { mutableStateOf(book) }
    var error by remember(book.key) { mutableStateOf<String?>(null) }
    var reload by remember(book.key) { mutableIntStateOf(0) }
    LaunchedEffect(book.key, reload) {
        error = null
        try { display = vm.bookDetails(book) }
        catch (e: CancellationException) { throw e }
        catch (e: Exception) { error = if (e is SourceProblem) e.message else "详情读取失败" }
    }
    HomeBackdrop(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize()) {
            error?.let {
                DisplayText(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.padding(16.dp))
                TextButton(onClick = { reload++ }) { DisplayText("重试详情", fontWeight = FontWeight.ExtraBold) }
            }
            Box(Modifier.weight(1f)) { BookDetailsBody(display, vm, back, directory, download, clear, read) }
        }
    }
}

@Composable
private fun BookDetailsBody(
    book: Book,
    vm: ReaderViewModel,
    back: () -> Unit,
    directory: () -> Unit,
    download: (Book) -> Unit,
    clear: (Book) -> Unit,
    read: () -> Unit
) {
    val c = glassColors()
    val state by vm.ui.collectAsStateWithLifecycle()
    LazyColumn(Modifier.fillMaxSize()) {
        item {
            // Full-Bleed Ambient Dot-Matrix Dark Poster Header
            Column(
                Modifier.fillMaxWidth()
                    .background(heroGradient(c))
                    .dotMatrix()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Top + WindowInsetsSides.Horizontal))
                    .padding(horizontal = 20.dp, vertical = 14.dp)
            ) {
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                    TextButton(
                        onClick = back,
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.textButtonColors(
                            containerColor = Color.White.copy(alpha = .14f),
                            contentColor = Color.White
                        ),
                        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp)
                    ) {
                        DisplayText("←  返回", fontWeight = FontWeight.ExtraBold, color = Color.White)
                    }
                    Box(
                        Modifier.clip(RoundedCornerShape(999.dp))
                            .background(Color(0xFF00E599).copy(alpha = .20f))
                            .padding(horizontal = 10.dp, vertical = 4.dp)
                    ) {
                        Text("● VERIFIED", fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = Color(0xFF00E599))
                    }
                }

                Row(
                    Modifier.fillMaxWidth().padding(top = 18.dp, bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(20.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    var cover by remember(book.key, state.connectionRevision) { mutableStateOf<android.graphics.Bitmap?>(null) }
                    LaunchedEffect(book, state.shelfRevision, state.connectionRevision) { cover = vm.shelfCover(book) }
                    if (cover != null) {
                        Image(
                            cover!!.asImageBitmap(),
                            null,
                            Modifier.size(110.dp, 156.dp)
                                .graphicsLayer { rotationZ = -4f }
                                .clip(RoundedCornerShape(16.dp)),
                            contentScale = ContentScale.Crop
                        )
                    } else {
                        BookCover(book, Modifier.size(110.dp, 156.dp), tilted = true)
                    }
                    Column(Modifier.weight(1f)) {
                        Box(
                            Modifier.clip(RoundedCornerShape(6.dp))
                                .background(c.heroAccent)
                                .padding(horizontal = 8.dp, vertical = 2.dp)
                        ) {
                            DisplayText(
                                if (vm.isPublicBook(book)) vm.sourceCaption(book) else state.sourceLabel,
                                fontSize = 10.sp,
                                fontWeight = FontWeight.ExtraBold,
                                color = c.heroAccentFg
                            )
                        }
                        DisplayText(
                            book.title,
                            fontSize = 24.sp,
                            lineHeight = 30.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White,
                            modifier = Modifier.padding(top = 10.dp)
                        )
                        DisplayText(
                            book.author.ifBlank { "作者未提供" },
                            color = Color.White.copy(alpha = .76f),
                            fontSize = 13.sp,
                            fontWeight = FontWeight.SemiBold,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                }
            }

            Column(
                Modifier.fillMaxWidth()
                    .windowInsetsPadding(WindowInsets.safeDrawing.only(WindowInsetsSides.Horizontal + WindowInsetsSides.Bottom))
                    .padding(horizontal = 20.dp, vertical = 18.dp),
                verticalArrangement = Arrangement.spacedBy(14.dp)
            ) {
                // 3-Column Spec Bento Strip
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f).editorialCard(c, corner = 18.dp).padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("FORMAT", fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = HomeMuted)
                        DisplayText(book.format.ifBlank { "EPUB" }, fontFamily = FontFamily.Monospace, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 2.dp))
                    }
                    Column(Modifier.weight(1f).editorialCard(c, corner = 18.dp).padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("CACHE", fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = HomeMuted)
                        Text(if (vm.isOnShelf(book)) "SHELF" else "READY", fontFamily = FontFamily.Monospace, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, color = c.jade, modifier = Modifier.padding(top = 2.dp))
                    }
                    Column(Modifier.weight(1f).editorialCard(c, corner = 18.dp).padding(vertical = 10.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Text("SCRIPT", fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = HomeMuted)
                        Text("OPENCC", fontFamily = FontFamily.Monospace, fontSize = 14.sp, fontWeight = FontWeight.ExtraBold, modifier = Modifier.padding(top = 2.dp))
                    }
                }

                Button(
                    onClick = read,
                    shape = RoundedCornerShape(20.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
                    modifier = Modifier.fillMaxWidth().heightIn(min = 54.dp).testTag("detail-read")
                ) {
                    DisplayText(if (vm.positionOf(book) == null) "阅读" else "继续阅读", fontSize = 16.sp, fontWeight = FontWeight.ExtraBold)
                }

                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedButton(
                        onClick = directory,
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp).testTag("detail-directory")
                    ) {
                        DisplayText("目录", fontWeight = FontWeight.ExtraBold)
                    }
                    OutlinedButton(
                        onClick = { vm.addToShelf(book) },
                        enabled = !vm.isOnShelf(book) && vm.canAddBook(book),
                        shape = RoundedCornerShape(16.dp),
                        modifier = Modifier.weight(1f).heightIn(min = 48.dp)
                    ) {
                        DisplayText(
                            if (vm.isOnShelf(book)) "已在书架" else if (vm.membershipBusy(book)) "正在加入…" else "加入书架",
                            fontWeight = FontWeight.ExtraBold
                        )
                    }
                }

                if (vm.isOnShelf(book) && vm.downloadsAvailable(book)) {
                    Column(Modifier.fillMaxWidth().editorialCard(c, corner = 20.dp).padding(14.dp)) {
                        DownloadControls(book, vm, download, clear)
                    }
                }

                if (book.description.isNotBlank()) {
                    Column(Modifier.fillMaxWidth().editorialCard(c, corner = 24.dp).padding(20.dp)) {
                        SectionEyebrow("SYNOPSIS // 内容简介", Modifier.padding(bottom = 10.dp))
                        DisplayText(book.description, color = HomeInk.copy(alpha = .90f), lineHeight = 25.sp, fontSize = 14.sp)
                    }
                }
                Spacer(Modifier.height(20.dp))
            }
        }
    }
}

@Composable
private fun DownloadControls(book: Book, vm: ReaderViewModel, download: (Book) -> Unit, clear: (Book) -> Unit) {
    val c = glassColors()
    val state by vm.ui.collectAsStateWithLifecycle()
    val revision by OfflineEvents.revision.collectAsStateWithLifecycle()
    var recheck by remember(book.key) { mutableIntStateOf(0) }
    var verifyError by remember(book.key) { mutableStateOf(false) }
    val verified by produceState<OfflineStatus?>(null, book.key, state.connectionRevision, revision, recheck) {
        value = null; verifyError = false
        try { value = vm.inspectDownload(book) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { verifyError = true }
    }
    Column(Modifier.fillMaxWidth()) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Canvas(Modifier.size(8.dp)) {
                drawCircle(if (verified?.complete == true) c.jade else c.muted)
            }
            DisplayText(
                verified?.let {
                    if (it.complete) "完整缓存" else if (it.saved > 0) "部分缓存 · 可用章节见目录" else "未缓存"
                } ?: if (verifyError) "状态暂不可用" else "缓存状态…",
                fontSize = 12.sp,
                fontWeight = FontWeight.ExtraBold,
                color = HomeInk,
                modifier = Modifier.testTag("download-status-${book.id}")
            )
        }
        Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth().padding(top = 4.dp)) {
            if (vm.downloadBusy(book)) {
                TextButton(onClick = { vm.cancelDownload(book) }) { DisplayText("取消下载", fontWeight = FontWeight.ExtraBold) }
            } else if (verified != null && verified?.complete != true && !vm.cleanupPending(book)) {
                TextButton(onClick = { download(book) }, modifier = Modifier.testTag("download-book-${book.id}")) {
                    DisplayText("下载整本 / 重试", color = HomeInk, fontWeight = FontWeight.ExtraBold)
                }
            }
            TextButton(
                onClick = { clear(book) },
                enabled = book.key !in state.clearingBooks,
                modifier = Modifier.testTag("clear-download-${book.id}")
            ) {
                DisplayText("清除下载", color = HomeMuted, fontWeight = FontWeight.Bold)
            }
        }
    }
}

@Composable
private fun DirectoryScreen(book: Book, vm: ReaderViewModel, back: () -> Unit, read: (DirectoryEntry) -> Unit) {
    val c = glassColors()
    HomeBackdrop(Modifier.fillMaxSize()) {
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 18.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
                TextButton(
                    onClick = back,
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.textButtonColors(containerColor = c.card, contentColor = HomeInk),
                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 7.dp),
                    modifier = Modifier.border(1.2.dp, c.ink.copy(alpha = .12f), RoundedCornerShape(999.dp))
                ) {
                    DisplayText("←  返回", fontWeight = FontWeight.ExtraBold)
                }
            }
            DirectoryContent(book, vm, Modifier.weight(1f), read)
        }
    }
}

@Composable
private fun DirectoryContent(book: Book, vm: ReaderViewModel, modifier: Modifier, read: (DirectoryEntry) -> Unit) {
    val c = glassColors()
    val imported = vm.isImportedBook(book)
    var chapters by remember(book.key) { mutableStateOf<List<DirectoryEntry>>(emptyList()) }
    var error by remember(book.key) { mutableStateOf<String?>(null) }
    var loading by remember(book.key) { mutableStateOf(true) }
    var reload by remember { mutableIntStateOf(0) }
    LaunchedEffect(book.key, reload) {
        loading = true; error = null
        try {
            chapters = vm.directoryEntries(book, refresh = reload > 0)
        } catch (e: Exception) {
            if (e is CancellationException) throw e
            if (imported) chapters = emptyList()
            error = if (e is SourceProblem) e.message else "目录读取失败，请重试"
        } finally {
            loading = false
        }
    }
    val state by vm.ui.collectAsStateWithLifecycle()
    val cacheRevision by OfflineEvents.revision.collectAsStateWithLifecycle()
    val copy by produceState<OfflineStatus?>(null, book.key, chapters, state.connectionRevision, cacheRevision) {
        try { value = if (imported || chapters.isEmpty()) null else vm.inspectDownload(book, chapters.first().chapterId) }
        catch (e: CancellationException) { throw e }
        catch (_: Exception) { value = OfflineStatus() }
    }
    val listState = rememberLazyListState()
    val current = vm.positionOf(book)?.let { position ->
        chapters.filter { it.chapterId == position.chapterId && (it.offset ?: 0) <= position.offset }
            .maxByOrNull { it.offset ?: 0 }
    }
    LaunchedEffect(chapters) {
        val index = chapters.indexOf(current)
        if (index >= 0) listState.scrollToItem(index + 1)
    }
    LazyColumn(modifier.fillMaxWidth().testTag("directory-list"), state = listState) {
        item {
            Row(
                Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column(Modifier.weight(1f)) {
                    Text("ALBUM TRACKLIST // CHAPTERS", fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = HomeMuted)
                    DisplayText("目录", fontSize = 28.sp, fontWeight = FontWeight.ExtraBold)
                    DisplayText(book.title, color = HomeMuted, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.padding(top = 2.dp))
                }
                TextButton(
                    enabled = !loading,
                    onClick = { reload++ },
                    shape = RoundedCornerShape(999.dp),
                    colors = ButtonDefaults.textButtonColors(containerColor = c.accent, contentColor = c.onAccent)
                ) {
                    DisplayText("刷新目录", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                }
            }
            DisplayText(
                if (imported) "本地文件" else if (copy?.complete == true) "完整缓存" else "各章状态只检查本机资源；未缓存完整的章节需联网。",
                fontSize = 12.sp,
                fontWeight = FontWeight.Bold,
                color = if (copy?.complete == true) c.jade else HomeMuted,
                modifier = Modifier.padding(horizontal = 20.dp, vertical = 8.dp).testTag("directory-cache-state")
            )
        }
        itemsIndexed(chapters, key = { _, ch -> ch.key }) { idx, chapter ->
            val active = chapter.key == current?.key
            val cached = if (imported) "" else {
                val status by produceState("读取状态…", book.key, chapter.chapterId, state.connectionRevision, cacheRevision, copy?.complete) {
                    value = vm.chapterOfflineStatus(book, chapter.chapterId)
                }
                status
            }
            // Vinyl Album Tracklist Card
            Row(
                Modifier.fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 4.dp)
                    .clip(RoundedCornerShape(20.dp))
                    .background(if (active) Color(0xFF0B0D14) else c.card)
                    .border(
                        width = if (active) 1.5.dp else 1.dp,
                        color = if (active) c.heroAccent else c.ink.copy(alpha = .10f),
                        shape = RoundedCornerShape(20.dp)
                    )
                    .clickable(enabled = !loading) { read(chapter) }
                    .padding(horizontal = 14.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "${idx + 1}".padStart(2, '0'),
                    fontFamily = FontFamily.Monospace,
                    fontSize = 15.sp,
                    fontWeight = FontWeight.ExtraBold,
                    color = if (active) c.heroAccent else HomeMuted.copy(alpha = .7f),
                    modifier = Modifier.width(34.dp)
                )
                Column(Modifier.weight(1f)) {
                    DisplayText(
                        chapter.title,
                        color = if (active) Color.White else HomeInk,
                        fontWeight = FontWeight.ExtraBold,
                        fontSize = 14.sp
                    )
                    if (active) {
                        Text("▶ PLAYING", fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = c.heroAccent, modifier = Modifier.padding(top = 3.dp))
                    }
                    if (cached.isNotBlank() && !(copy?.complete == true && cached == "可离线读")) {
                        DisplayText(
                            cached,
                            fontSize = 11.sp,
                            color = if (active) Color.White.copy(alpha = .7f) else HomeMuted,
                            modifier = Modifier.padding(top = 3.dp).testTag("chapter-cache-${chapter.key}")
                        )
                    }
                }
                Text("→", fontFamily = FontFamily.Monospace, color = if (active) c.heroAccent else HomeMuted, fontWeight = FontWeight.ExtraBold)
            }
        }
        if (loading) {
            item {
                Box(Modifier.fillMaxWidth().padding(24.dp), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator(color = c.accent)
                }
            }
        }
        if (!loading && chapters.isEmpty() && error == null) {
            item { DisplayText("暂无可读章节。", Modifier.padding(24.dp), color = HomeMuted) }
        }
        if (error != null) {
            item {
                Column(Modifier.padding(24.dp)) {
                    DisplayText(error!!, color = c.coral)
                    TextButton(onClick = { reload++ }) { DisplayText("重试目录", fontWeight = FontWeight.ExtraBold) }
                }
            }
        }
        item { Spacer(Modifier.height(30.dp)) }
    }
}

@Composable
private fun ReadingScreen(
    state: ReaderState,
    vm: ReaderViewModel,
    menu: Boolean,
    toggleMenu: () -> Unit,
    sheet: (String) -> Unit,
    overlayOpen: Boolean = false
) {
    val c = glassColors()
    val paper = papers[state.settings.palette]
    // Always use high-contrast Pitch-Black Dynamic Island Chrome for dramatic Avant-Garde contrast
    val chromeBg = Color(0xF2090B10)
    val chromeInk = Color.White
    val chromeMuted = Color(0xFF949CB0)
    val chromeAccent = c.heroAccent
    val chromeAccentFg = c.heroAccentFg

    Box(Modifier.fillMaxSize().background(Color(paper.background)).safeDrawingPadding()) {
        val chapter = state.chapter
        val originalText = remember(chapter) { chapter?.text.orEmpty() }
        if (chapter != null && !state.loading && state.error == null) {
            AndroidView(
                factory = { context -> NativeReaderView(context) },
                modifier = Modifier.fillMaxSize().testTag("native-reader"),
                update = { view ->
                    view.setReadingInput(!menu && !overlayOpen, !overlayOpen)
                    view.onBeforeTurn = vm::allowPageTurn
                    view.onBoundary = vm::boundary
                    view.onMenu = toggleMenu
                    view.onPosition = vm::position
                    view.onVisualPosition = vm::visualPosition
                    view.bind(
                        originalText,
                        "${state.book!!.title} · ${chapter.title}",
                        state.offset,
                        state.revision,
                        state.settings,
                        if (vm.isImportedBook(state.book!!)) "本地文件 · 本机进度" else "BookHub · 本机进度",
                        chapter.graphics,
                        state.graphicId,
                        chapter.paragraphs.isEmpty() && chapter.graphics.isNotEmpty(),
                        pdfPage = state.book?.format == "PDF"
                    )
                    view.updateProgressContext(
                        state.chapters.indexOfFirst { it.id == chapter.id },
                        state.chapters.size,
                        state.chaptersComplete && state.progressOrderReliable,
                        state.chapterLengths
                    )
                }
            )
        }
        if (menu) {
            // Pitch-Black Dynamic Island Top Capsule
            Surface(
                Modifier.align(Alignment.TopCenter)
                    .padding(horizontal = 14.dp, vertical = 10.dp)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(999.dp),
                color = chromeBg,
                contentColor = chromeInk,
                shadowElevation = 20.dp
            ) {
                Row(
                    Modifier.border(1.dp, Color.White.copy(alpha = .16f), RoundedCornerShape(999.dp))
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    TextButton(onClick = vm::backToShelf) {
                        DisplayText("←  书架", color = chromeInk, fontWeight = FontWeight.ExtraBold)
                    }
                    Column(Modifier.weight(1f).padding(horizontal = 6.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        DisplayText(
                            state.book!!.title,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            color = chromeInk
                        )
                    }
                    TextButton(
                        onClick = toggleMenu,
                        shape = RoundedCornerShape(999.dp),
                        colors = ButtonDefaults.textButtonColors(containerColor = chromeAccent, contentColor = chromeAccentFg),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)
                    ) {
                        DisplayText("收起", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
            }

            // Pitch-Black Spatial Floating Bottom Dock
            Surface(
                Modifier.align(Alignment.BottomCenter)
                    .padding(horizontal = 14.dp, vertical = 12.dp)
                    .fillMaxWidth(),
                shape = RoundedCornerShape(28.dp),
                color = chromeBg,
                contentColor = chromeInk,
                shadowElevation = 22.dp
            ) {
                Column(
                    Modifier.border(1.dp, Color.White.copy(alpha = .16f), RoundedCornerShape(28.dp))
                        .padding(horizontal = 14.dp, vertical = 14.dp)
                ) {
                    DisplayText(
                        if (state.book?.format == "PDF") "未放大时滑动翻页 · 放大后拖动查看"
                        else "左滑下一页 · 右滑上一页 · 点中间收起菜单",
                        color = chromeMuted,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.align(Alignment.CenterHorizontally)
                    )
                    Row(
                        Modifier.fillMaxWidth().padding(top = 10.dp),
                        horizontalArrangement = Arrangement.SpaceEvenly,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        TextButton(onClick = { vm.boundary(-1) }) {
                            DisplayText(if (state.book?.format == "PDF") "上一页" else "上一章", color = chromeInk, fontWeight = FontWeight.ExtraBold)
                        }
                        TextButton(
                            onClick = { sheet("toc") },
                            shape = RoundedCornerShape(999.dp),
                            colors = ButtonDefaults.textButtonColors(
                                containerColor = Color.White.copy(alpha = .12f),
                                contentColor = chromeInk
                            ),
                            contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                        ) {
                            DisplayText("目录", fontWeight = FontWeight.ExtraBold)
                        }
                        if (state.book?.format != "PDF") {
                            Button(
                                onClick = { sheet("settings") },
                                shape = RoundedCornerShape(999.dp),
                                colors = ButtonDefaults.buttonColors(
                                    containerColor = chromeAccent,
                                    contentColor = chromeAccentFg
                                ),
                                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 8.dp)
                            ) {
                                DisplayText("阅读设置", fontWeight = FontWeight.ExtraBold)
                            }
                        }
                        TextButton(onClick = { vm.boundary(1) }) {
                            DisplayText(if (state.book?.format == "PDF") "下一页" else "下一章", color = chromeInk, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
            }
        }
        if (state.loading) CircularProgressIndicator(Modifier.align(Alignment.Center), color = chromeAccent)
        if (state.error != null) {
            Column(
                Modifier.align(Alignment.Center)
                    .padding(horizontal = 24.dp)
                    .clip(RoundedCornerShape(28.dp))
                    .background(chromeBg)
                    .border(1.2.dp, Color.White.copy(alpha = .16f), RoundedCornerShape(28.dp))
                    .padding(vertical = 16.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                DisplayText(
                    "${state.book?.title.orEmpty()} · ${state.book?.format.orEmpty()}",
                    modifier = Modifier.padding(horizontal = 24.dp, vertical = 4.dp),
                    fontSize = 12.sp,
                    color = chromeMuted
                )
                ErrorPanel(vm::retry, vm::backToShelf, state.error, chromeInk, chromeMuted, chromeAccent, chromeAccentFg)
                if (state.canReturnPage) {
                    TextButton(onClick = vm::returnReadablePage, modifier = Modifier.testTag("return-readable-page")) {
                        DisplayText("返回刚才那页", color = chromeAccent, fontWeight = FontWeight.ExtraBold)
                    }
                }
                if (state.error.contains("BH_VERSION")) {
                    TextButton(onClick = vm::recoverFromStart) { DisplayText("从首个可读页恢复（保留旧记录）", color = chromeInk) }
                }
                if (state.error.contains("BH_VERSION") && vm.hasPreservedPosition()) {
                    TextButton(onClick = vm::restorePreservedPosition) { DisplayText("恢复保留的旧记录并重试", color = chromeInk) }
                }
                TextButton(onClick = { sheet("toc") }) { DisplayText("主动打开目录", color = chromeMuted) }
            }
        }
    }
}

@Composable
private fun ErrorPanel(
    retry: () -> Unit,
    back: () -> Unit,
    message: String = "请重试。已保存的进度会保留。",
    inkColor: Color = Color.White,
    mutedColor: Color = SlateMuted,
    accentColor: Color = AcidVolt,
    accentFg: Color = ObsidianVoid
) {
    Column(Modifier.padding(horizontal = 24.dp, vertical = 12.dp), horizontalAlignment = Alignment.CenterHorizontally) {
        DisplayText("这一页，暂时没有打开", fontWeight = FontWeight.ExtraBold, fontSize = 20.sp, color = inkColor)
        DisplayText(message, color = mutedColor, textAlign = TextAlign.Center, lineHeight = 21.sp, modifier = Modifier.padding(vertical = 14.dp))
        Button(
            onClick = retry,
            shape = RoundedCornerShape(999.dp),
            colors = ButtonDefaults.buttonColors(containerColor = accentColor, contentColor = accentFg)
        ) {
            DisplayText("重试", fontWeight = FontWeight.ExtraBold)
        }
        TextButton(onClick = back) { DisplayText("返回书架", color = mutedColor) }
    }
}
