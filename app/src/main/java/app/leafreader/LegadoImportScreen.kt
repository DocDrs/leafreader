package app.leafreader

import android.content.ContentResolver
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.leafreader.data.LegadoRules
import kotlinx.coroutines.*

internal fun readLegadoDocument(resolver: ContentResolver, uri: Uri): String {
    val bytes = resolver.openInputStream(uri)?.use { input ->
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(8192)
        while (true) {
            val n = input.read(buffer)
            if (n < 0) break
            if (out.size() + n > LegadoRules.MAX_IMPORT) throw IllegalArgumentException("JSON 超过 1 MB")
            out.write(buffer, 0, n)
        }
        out.toByteArray()
    } ?: throw IllegalArgumentException("无法读取所选 JSON")
    return try {
        Charsets.UTF_8.newDecoder().decode(java.nio.ByteBuffer.wrap(bytes)).toString()
    } catch (_: java.nio.charset.CharacterCodingException) {
        throw IllegalArgumentException("请选择 UTF-8 JSON 文件")
    }
}

@Composable
internal fun LegadoImportScreen(state: ReaderState, vm: ReaderViewModel, dismiss: () -> Unit) {
    val c = glassColors()
    var draft by remember { mutableStateOf("") }
    var rights by remember { mutableStateOf(false) }
    var fileError by remember { mutableStateOf<String?>(null) }
    var reading by remember { mutableStateOf(false) }
    val context = LocalContext.current
    val coroutine = rememberCoroutineScope()
    val focus = androidx.compose.ui.platform.LocalFocusManager.current
    val keyboard = androidx.compose.ui.platform.LocalSoftwareKeyboardController.current
    val picker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri != null) coroutine.launch {
            reading = true; fileError = null; vm.clearCatalogImportResult()
            try {
                draft = withContext(Dispatchers.IO) { readLegadoDocument(context.contentResolver, uri) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                fileError = if (e is IllegalArgumentException) e.message else "文件读取失败，请重选"
            } finally {
                reading = false
            }
        }
    }
    val close = { vm.cancelAddCatalog(); dismiss() }

    SourceDialogScaffold(
        title = "导入 Legado 基础规则",
        tag = "legado-import-dialog",
        dismiss = close,
        subtitle = "TERMINAL POD // 声明式 CSS / JSON 编译器",
        actions = {
            Button(
                enabled = (state.catalogImportedCount > 0 || draft.isNotBlank() && rights) && !reading && !state.addingCatalog,
                onClick = {
                    focus.clearFocus(); keyboard?.hide()
                    if (state.catalogImportedCount > 0) close() else vm.importLegado(draft, rights, dismiss)
                },
                shape = RoundedCornerShape(20.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
                modifier = Modifier.weight(1f).heightIn(min = 52.dp).testTag("legado-import-confirm")
            ) {
                DisplayText(if (state.catalogImportedCount > 0) "完成" else "导入", fontWeight = FontWeight.ExtraBold)
            }
        }
    ) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).testTag("legado-import-scroll"),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            // Hacker Terminal JSON Pod
            Column(
                Modifier.fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .background(Color(0xFF090B12))
                    .dotMatrix()
                    .border(1.2.dp, Color.White.copy(alpha = .16f), RoundedCornerShape(24.dp))
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.SpaceBetween) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        Box(Modifier.size(10.dp).clip(CircleShape).background(Color(0xFFFF5F56)))
                        Box(Modifier.size(10.dp).clip(CircleShape).background(Color(0xFFFFBD2E)))
                        Box(Modifier.size(10.dp).clip(CircleShape).background(Color(0xFF27C93F)))
                        Text("rules.json", fontFamily = FontFamily.Monospace, fontSize = 11.sp, color = Color.White.copy(alpha = .6f), modifier = Modifier.padding(start = 4.dp))
                    }
                    Button(
                        onClick = {
                            focus.clearFocus(); keyboard?.hide()
                            picker.launch(arrayOf("application/json", "text/plain", "application/octet-stream"))
                        },
                        enabled = !reading && !state.addingCatalog,
                        shape = RoundedCornerShape(12.dp),
                        colors = ButtonDefaults.buttonColors(
                            containerColor = c.heroAccent,
                            contentColor = c.heroAccentFg
                        ),
                        contentPadding = PaddingValues(horizontal = 12.dp, vertical = 6.dp),
                        modifier = Modifier.testTag("legado-pick-file")
                    ) {
                        DisplayText("选择本地 JSON", fontSize = 12.sp, fontWeight = FontWeight.ExtraBold)
                    }
                }
                DisplayText("CSS / 简单 JSON 路径 · 不执行脚本或登录", fontSize = 11.sp, color = Color.White.copy(alpha = .68f))
                OutlinedTextField(
                    draft,
                    {
                        if (it.toByteArray().size <= LegadoRules.MAX_IMPORT) {
                            draft = it; fileError = null; vm.clearCatalogImportResult()
                        } else fileError = "JSON 超过 1 MB"
                    },
                    label = { DisplayText("或粘贴 JSON", color = Color.White.copy(alpha = .7f)) },
                    textStyle = LocalTextStyle.current.copy(
                        fontFamily = FontFamily.Monospace,
                        fontSize = 12.sp,
                        color = c.heroAccent
                    ),
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = Color(0xFF05060A),
                        unfocusedContainerColor = Color(0xFF05060A),
                        focusedBorderColor = c.heroAccent,
                        unfocusedBorderColor = Color.White.copy(alpha = .18f)
                    ),
                    shape = RoundedCornerShape(16.dp),
                    minLines = 4,
                    maxLines = 8,
                    enabled = !reading && !state.addingCatalog,
                    modifier = Modifier.fillMaxWidth().testTag("legado-json")
                )
            }

            Column(
                Modifier.fillMaxWidth()
                    .editorialCard(c, corner = 20.dp)
                    .padding(14.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(rights, { rights = it }, modifier = Modifier.testTag("legado-rights"))
                    DisplayText("我有权访问并离线保留来源内容", fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                }
            }

            (fileError ?: state.catalogAddError)?.let {
                DisplayText(it, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold, modifier = Modifier.testTag("legado-import-error"))
            }
            if (state.catalogImportErrors.isNotEmpty()) {
                Column(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(20.dp))
                        .background(c.coral.copy(alpha = .14f))
                        .border(1.2.dp, c.coral.copy(alpha = .35f), RoundedCornerShape(20.dp))
                        .padding(14.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Text("SECURITY AUDIT // 规则安全诊断", fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = c.coral)
                    DisplayText(
                        if (state.catalogImportedCount > 0) "已导入 ${state.catalogImportedCount} · 未导入 ${state.catalogImportErrors.size}"
                        else "未导入 ${state.catalogImportErrors.size}",
                        fontSize = 13.sp,
                        fontWeight = FontWeight.ExtraBold,
                        modifier = Modifier.testTag("legado-import-summary")
                    )
                    state.catalogImportErrors.forEachIndexed { index, error ->
                        DisplayText(
                            error.name + " · " + error.reason,
                            fontSize = 12.sp,
                            fontWeight = FontWeight.Bold,
                            color = c.coral,
                            modifier = Modifier.testTag("legado-rejection-$index")
                        )
                    }
                }
            }
            if (reading || state.addingCatalog) LinearProgressIndicator(Modifier.fillMaxWidth(), color = c.accent)
            Spacer(Modifier.height(12.dp))
        }
    }
}
