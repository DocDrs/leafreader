package app.leafreader

import android.os.Build
import android.view.RoundedCorner
import android.view.ViewTreeObserver
import android.view.WindowManager
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.paneTitle
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat

/** Full-window forms own their insets once; only the middle is allowed to scroll. */
@Composable internal fun SourceDialogScaffold(
    title: String,
    tag: String,
    dismiss: () -> Unit,
    subtitle: String? = null,
    actions: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Dialog(onDismissRequest = dismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        val view = LocalView.current
        val c = glassColors()
        val dark = c.dark
        DisposableEffect(view, dark) {
            (view.parent as? DialogWindowProvider)?.window?.let { window ->
                WindowCompat.setDecorFitsSystemWindows(window, false)
                window.setSoftInputMode(
                    if (Build.VERSION.SDK_INT >= 31) WindowManager.LayoutParams.SOFT_INPUT_ADJUST_NOTHING
                    else WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE
                )
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !dark
                    isAppearanceLightNavigationBars = !dark
                }
            }
            onDispose {}
        }
        val rounded = sourceDialogRoundedInsets()
        HomeBackdrop(Modifier.fillMaxSize()) {
            Surface(Modifier.fillMaxSize(), color = Color.Transparent, contentColor = HomeInk) {
                BoxWithConstraints(
                    Modifier.fillMaxSize()
                        .windowInsetsPadding(WindowInsets.safeDrawing.union(WindowInsets.ime).union(rounded))
                        .padding(horizontal = 20.dp)
                        .testTag(tag)
                        .semantics { paneTitle = title }
                ) {
                    val compact = maxHeight < 220.dp
                    Column(Modifier.fillMaxSize()) {
                        if (!compact) {
                            Row(
                                Modifier.fillMaxWidth().padding(top = 12.dp, bottom = 12.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Column(Modifier.weight(1f).padding(end = 12.dp)) {
                                    DisplayText(
                                        title,
                                        fontSize = 24.sp,
                                        lineHeight = 30.sp,
                                        fontWeight = FontWeight.ExtraBold,
                                        maxLines = 2,
                                        overflow = TextOverflow.Ellipsis
                                    )
                                    if (!subtitle.isNullOrBlank()) {
                                        DisplayText(
                                            subtitle,
                                            fontSize = 12.sp,
                                            lineHeight = 17.sp,
                                            color = HomeMuted,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.padding(top = 3.dp)
                                        )
                                    }
                                }
                                TextButton(
                                    onClick = dismiss,
                                    shape = RoundedCornerShape(999.dp),
                                    colors = ButtonDefaults.textButtonColors(
                                        containerColor = c.ink.copy(alpha = if (c.dark) .10f else .06f),
                                        contentColor = c.ink
                                    ),
                                    contentPadding = PaddingValues(horizontal = 16.dp, vertical = 6.dp),
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("$tag-close")
                                ) {
                                    DisplayText("关闭", fontSize = 13.sp, fontWeight = FontWeight.Bold)
                                }
                            }
                        }
                        content()
                        Row(
                            Modifier.fillMaxWidth().padding(vertical = 12.dp).testTag("$tag-actions"),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            if (compact) {
                                TextButton(
                                    onClick = dismiss,
                                    shape = RoundedCornerShape(16.dp),
                                    modifier = Modifier.heightIn(min = 48.dp).testTag("$tag-close")
                                ) {
                                    DisplayText("关闭", fontWeight = FontWeight.Bold)
                                }
                            }
                            actions()
                        }
                    }
                }
            }
        }
    }
}

internal data class SourceCornerPadding(val left: Int = 0, val top: Int = 0, val right: Int = 0, val bottom: Int = 0)
internal fun sourceCornerPadding(topLeft: Int, topRight: Int, bottomLeft: Int, bottomRight: Int) = SourceCornerPadding(
    maxOf(topLeft, bottomLeft, 0), maxOf(topLeft, topRight, 0), maxOf(topRight, bottomRight, 0), maxOf(bottomLeft, bottomRight, 0)
)

@Composable private fun sourceDialogRoundedInsets(): WindowInsets {
    val view = LocalView.current
    var corners by remember(view) { mutableStateOf(SourceCornerPadding()) }
    DisposableEffect(view) {
        fun update() {
            corners = if (Build.VERSION.SDK_INT >= 31) {
                val insets = view.rootWindowInsets
                sourceCornerPadding(
                    insets?.getRoundedCorner(RoundedCorner.POSITION_TOP_LEFT)?.radius ?: 0,
                    insets?.getRoundedCorner(RoundedCorner.POSITION_TOP_RIGHT)?.radius ?: 0,
                    insets?.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_LEFT)?.radius ?: 0,
                    insets?.getRoundedCorner(RoundedCorner.POSITION_BOTTOM_RIGHT)?.radius ?: 0
                )
            } else SourceCornerPadding()
        }
        val observer = view.viewTreeObserver
        val listener = ViewTreeObserver.OnGlobalLayoutListener { update() }
        observer.addOnGlobalLayoutListener(listener)
        update()
        onDispose { if (observer.isAlive) observer.removeOnGlobalLayoutListener(listener) }
    }
    return WindowInsets(corners.left, corners.top, corners.right, corners.bottom)
}
