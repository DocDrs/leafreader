package app.leafreader

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import app.leafreader.data.*

@Composable
fun SourceConnectionDialog(
    state: ReaderState,
    ownOrigin: String,
    dismiss: () -> Unit,
    connect: (String, String, String) -> Unit,
    signOut: () -> Unit,
    buildOrigin: String = BookHubBuildDefaults.origin()
) {
    val c = glassColors()
    val initial = remember { BookHubBuildDefaults.initial(ownOrigin, buildOrigin) }
    var usingBuildDefault by remember { mutableStateOf(ownOrigin.isBlank() && initial.isNotBlank()) }
    var selected by remember { mutableStateOf(initial) }
    var editing by remember { mutableStateOf(initial.isBlank()) }
    var draft by remember { mutableStateOf(initial) }
    var reviewed by remember { mutableStateOf<String?>(initial.takeIf { usingBuildDefault }) }
    var username by remember { mutableStateOf("") }
    var password by remember { mutableStateOf("") }
    var authorized by remember { mutableStateOf(false) }
    fun target(value: String) = runCatching { ServiceOrigin(value) }.getOrNull()?.takeIf { it.uri.scheme == "https" }
    val draftTarget = target(draft)
    val selectedTarget = target(selected)
    val canConnect = selectedTarget != null && reviewed == selectedTarget.value && authorized

    SourceDialogScaffold(
        title = if (editing) "编辑书源地址" else "BookHub 登录",
        tag = "bookhub-source-dialog",
        dismiss = { password = ""; dismiss() },
        subtitle = "ZERO-TRUST AUTH // 硬件级加密会话舱",
        actions = {
            if (editing) {
                Button(
                    onClick = {
                        selected = draft.trim()
                        usingBuildDefault = false
                        reviewed = draftTarget?.value
                        password = ""
                        authorized = false
                        editing = false
                    },
                    shape = RoundedCornerShape(20.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp).testTag("confirm-source-target"),
                    enabled = draftTarget != null && !state.connecting
                ) {
                    DisplayText("确认目标，返回登录", fontWeight = FontWeight.ExtraBold)
                }
            } else {
                Button(
                    onClick = { connect(selected, username, password); password = "" },
                    shape = RoundedCornerShape(20.dp),
                    colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
                    modifier = Modifier.weight(1f).heightIn(min = 52.dp).testTag("bookhub-login-submit"),
                    enabled = canConnect && username.isNotBlank() && password.isNotEmpty() && !state.connecting
                ) {
                    DisplayText("登录 BookHub", fontWeight = FontWeight.ExtraBold)
                }
            }
        }
    ) {
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                StatusPill(
                    when {
                        state.sourceLabel.contains("重新登录") -> "BookHub · 会话需重新登录"
                        state.remote -> "BookHub · 已连接"
                        else -> "BookHub · 未登录"
                    },
                    jade = state.remote && !state.sourceLabel.contains("重新登录"),
                    coral = state.sourceLabel.contains("重新登录")
                )
                StatusPill("KEYSTORE AES")
            }
            state.retentionNote?.let {
                Box(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .background(c.ink.copy(alpha = .06f))
                        .padding(14.dp)
                ) {
                    DisplayText(it, fontSize = 12.sp, lineHeight = 18.sp, color = HomeMuted)
                }
            }

            if (editing) {
                Column(
                    Modifier.fillMaxWidth()
                        .editorialCard(c, corner = 24.dp)
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    DisplayText("此页显示连接目标，请确认服务归属。首次使用须填写你获准使用的 HTTPS 服务地址。", fontSize = 13.sp, lineHeight = 20.sp, fontWeight = FontWeight.SemiBold)
                    OutlinedTextField(
                        value = draft,
                        onValueChange = {
                            draft = it; password = ""; authorized = false; reviewed = null
                        },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        label = { DisplayText("我的服务地址（HTTPS）") },
                        modifier = Modifier.fillMaxWidth().testTag("source-address-editor"),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                        enabled = !state.connecting
                    )
                    DisplayText(
                        "确认登录成功后才切换服务；取消或登录失败将保留当前会话和记录。账号密码只发往核对过的 HTTPS 目标，不跟随跨域跳转。",
                        fontSize = 11.sp,
                        lineHeight = 17.sp,
                        color = HomeMuted
                    )
                    if (selected.isNotBlank()) {
                        TextButton(
                            onClick = {
                                editing = false; draft = selected; reviewed = null; password = ""; authorized = false
                            }
                        ) {
                            DisplayText("取消编辑，返回登录", fontWeight = FontWeight.ExtraBold)
                        }
                    }
                }
            } else {
                // Zero-Trust Dark Dot-Matrix Endpoint Pod
                Column(
                    Modifier.fillMaxWidth()
                        .clip(RoundedCornerShape(24.dp))
                        .background(Color(0xFF0B0D14))
                        .dotMatrix()
                        .border(1.4.dp, c.heroAccent.copy(alpha = .75f), RoundedCornerShape(24.dp))
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
                        Text("● ENDPOINT GUARD", fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.ExtraBold, color = c.heroAccent)
                        Text("TLS / HTTPS", fontFamily = FontFamily.Monospace, fontSize = 10.sp, fontWeight = FontWeight.Bold, color = Color.White.copy(alpha = .6f))
                    }
                    if (usingBuildDefault) {
                        DisplayText("编译默认书源 · 连接目标", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold, color = Color.White)
                        Text(
                            selectedTarget?.uri?.let { it.host + if (it.port == -1) "" else ":${it.port}" }.orEmpty(),
                            fontFamily = FontFamily.Monospace,
                            fontSize = 14.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = c.heroAccent,
                            modifier = Modifier.testTag("build-default-destination")
                        )
                        DisplayText("请核对服务归属。账号密码仅发往此 HTTPS 目标；也可编辑地址使用自己的服务。", fontSize = 12.sp, color = Color.White.copy(alpha = .72f))
                    } else {
                        DisplayText(
                            if (selected.isBlank()) "尚未配置书源" else "目标书源已配置 · 地址已隐藏",
                            fontSize = 15.sp,
                            fontWeight = FontWeight.ExtraBold,
                            color = Color.White
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = {
                                editing = true; draft = selected; reviewed = null; password = ""; authorized = false
                            },
                            shape = RoundedCornerShape(14.dp),
                            colors = ButtonDefaults.buttonColors(
                                containerColor = c.heroAccent,
                                contentColor = c.heroAccentFg
                            ),
                            modifier = Modifier.testTag("edit-source-address"),
                            enabled = !state.connecting
                        ) {
                            DisplayText("编辑书源地址", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                        }
                    }
                    if (reviewed == null) {
                        DisplayText("登录前请进入编辑页核对目标；已有会话不受影响。", fontSize = 12.sp, color = Color.White.copy(alpha = .70f))
                    }
                }

                Column(
                    Modifier.fillMaxWidth()
                        .editorialCard(c, corner = 24.dp)
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    OutlinedTextField(
                        value = username,
                        onValueChange = { username = it },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        label = { DisplayText("服务账号") },
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !state.connecting
                    )
                    OutlinedTextField(
                        value = password,
                        onValueChange = { password = it },
                        singleLine = true,
                        shape = RoundedCornerShape(16.dp),
                        label = { DisplayText("服务密码") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        modifier = Modifier.fillMaxWidth(),
                        enabled = !state.connecting
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(checked = authorized, onCheckedChange = { authorized = it }, enabled = reviewed != null && !state.connecting)
                        DisplayText("我已核对目标，并管理此服务或已获书籍读取许可。", fontSize = 12.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
                    }
                    DisplayText("密码不保存。会话令牌由设备 Keystore 加密保存以恢复登录；退出或切换账号时清除。", fontSize = 11.sp, lineHeight = 17.sp, color = HomeMuted)
                    if (state.remote) {
                        OutlinedButton(
                            onClick = { password = ""; signOut() },
                            shape = RoundedCornerShape(16.dp),
                            enabled = !state.connecting,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            DisplayText("退出 BookHub，保留本机记录", fontWeight = FontWeight.ExtraBold)
                        }
                    }
                    if (state.connectionError != null) {
                        DisplayText(state.connectionError, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                    }
                }
            }
            if (state.connecting) LinearProgressIndicator(Modifier.fillMaxWidth(), color = c.accent)
            Spacer(Modifier.height(20.dp))
        }
    }
}
