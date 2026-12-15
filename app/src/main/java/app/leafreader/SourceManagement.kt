package app.leafreader

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.leafreader.data.IndependentBookSource

@Composable
internal fun SourceSettingsRow(
    title: String,
    subtitle: String,
    tag: String,
    enabled: Boolean = true,
    showDivider: Boolean = true,
    open: () -> Unit
) {
    val arrowColor = HomeMuted
    val iconKind = when {
        tag.contains("gutenberg") -> 1
        tag.contains("opds") -> 2
        tag.contains("legado") -> 3
        else -> 0
    }
    val badgeBrush = when (iconKind) {
        0 -> Brush.linearGradient(listOf(Color(0xFF0038FF), Color(0xFF3A0CA3)))
        1 -> Brush.linearGradient(listOf(Color(0xFF00B87C), Color(0xFF064E3B)))
        2 -> Brush.linearGradient(listOf(Color(0xFFFF3B1D), Color(0xFF9A031E)))
        else -> Brush.linearGradient(listOf(Color(0xFF9D4EDD), Color(0xFF480CA8)))
    }
    val badgeTagText = when (iconKind) {
        0 -> "HTTPS"
        1 -> "443"
        2 -> "ATOM"
        else -> "JSON"
    }
    Row(
        Modifier.fillMaxWidth()
            .heightIn(min = 68.dp)
            .clickable(enabled = enabled, role = Role.Button, onClick = open)
            .testTag(tag)
            .padding(vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        Box(
            Modifier.size(44.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(badgeBrush)
                .border(1.dp, Color.White.copy(alpha = .24f), RoundedCornerShape(14.dp)),
            contentAlignment = Alignment.Center
        ) {
            Text(
                badgeTagText,
                fontFamily = FontFamily.Monospace,
                fontSize = 9.sp,
                fontWeight = FontWeight.Black,
                color = Color.White
            )
        }
        Column(Modifier.weight(1f)) {
            DisplayText(
                title,
                fontSize = 15.sp,
                lineHeight = 21.sp,
                fontWeight = FontWeight.ExtraBold,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            if (subtitle.isNotBlank()) {
                DisplayText(
                    subtitle,
                    fontSize = 12.sp,
                    lineHeight = 17.sp,
                    fontWeight = FontWeight.SemiBold,
                    color = HomeMuted,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 2.dp)
                )
            }
        }
        Canvas(Modifier.size(20.dp).testTag("$tag-arrow")) {
            drawLine(arrowColor, Offset(size.width * .35f, size.height * .22f), Offset(size.width * .65f, size.height * .5f), 2.1.dp.toPx(), StrokeCap.Round)
            drawLine(arrowColor, Offset(size.width * .65f, size.height * .5f), Offset(size.width * .35f, size.height * .78f), 2.1.dp.toPx(), StrokeCap.Round)
        }
    }
    if (showDivider) HorizontalDivider(color = HomeLine)
}

@Composable
internal fun SourceManagement(
    kind: String,
    providers: List<IndependentBookSource>,
    dismiss: () -> Unit,
    add: () -> Unit,
    open: (String) -> Unit
) {
    val c = glassColors()
    val opds = kind == "opds"
    SourceDialogScaffold(
        title = if (opds) "OPDS 订阅" else "Legado 书源",
        tag = "source-manager-$kind",
        dismiss = dismiss,
        subtitle = if (opds) "OPDS 1 // 免登录公开或自有目录" else "DECLARATIVE // 声明式基础规则",
        actions = {
            Button(
                onClick = add,
                shape = RoundedCornerShape(20.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
                modifier = Modifier.weight(1f).heightIn(min = 52.dp).testTag(if (opds) "add-opds-subscription" else "import-legado")
            ) {
                DisplayText(if (opds) "添加 OPDS 订阅" else "导入 Legado 书源", fontWeight = FontWeight.ExtraBold)
            }
        }
    ) {
        LazyColumn(Modifier.weight(1f).fillMaxWidth().testTag("source-manager-list-$kind")) {
            if (providers.isEmpty()) {
                item {
                    Column(
                        Modifier.fillMaxWidth()
                            .padding(vertical = 16.dp)
                            .clip(RoundedCornerShape(26.dp))
                            .background(Color(0xFF0B0D14))
                            .dotMatrix()
                            .border(1.2.dp, Color.White.copy(alpha = .16f), RoundedCornerShape(26.dp))
                            .padding(26.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Text(
                            "00",
                            fontFamily = FontFamily.Monospace,
                            fontSize = 42.sp,
                            fontWeight = FontWeight.Black,
                            color = c.heroAccent
                        )
                        DisplayText(
                            if (opds) "暂无订阅" else "暂无导入书源",
                            fontWeight = FontWeight.ExtraBold,
                            fontSize = 16.sp,
                            color = Color.White,
                            modifier = Modifier.padding(top = 6.dp)
                        )
                        DisplayText(
                            if (opds) "点击下方按钮挂载 HTTPS 目录地址，支持找书页极速浏览与离线阅读。"
                            else "仅编译 CSS / 简单 JSON 路径的声明式嵌套规则，自动拦截危险脚本与登录。",
                            color = Color.White.copy(alpha = .70f),
                            fontSize = 12.sp,
                            lineHeight = 19.sp,
                            modifier = Modifier.padding(top = 8.dp)
                        )
                    }
                }
            } else {
                itemsIndexed(providers, key = { _, p -> p.id }) { _, provider ->
                    Column(
                        Modifier.fillMaxWidth()
                            .padding(vertical = 5.dp)
                            .editorialCard(c, corner = 22.dp)
                            .padding(horizontal = 14.dp)
                    ) {
                        SourceSettingsRow(
                            provider.label,
                            if (opds) "OPDS 1" else "基础规则",
                            "settings-source-${provider.id}",
                            showDivider = false
                        ) { open(provider.id) }
                    }
                }
            }
        }
    }
}
