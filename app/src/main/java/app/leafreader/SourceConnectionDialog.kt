package app.leafreader

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.semantics.Role
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.Alignment
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import app.leafreader.data.*

@Composable
fun SourceConnectionDialog(state: ReaderState, ownOrigin: String, dismiss: () -> Unit,
                           connect: (String, String, String) -> Unit, signOut: () -> Unit,
                           buildOrigin: String = BookHubBuildDefaults.origin()) {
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
    SourceDialogScaffold("连接 BookHub", "bookhub-source-dialog", {password="";dismiss()},paperForm=true, actions={
                if (editing) Button(shape=androidx.compose.foundation.shape.RoundedCornerShape(PaperSpec.ButtonRadius), onClick = {
                    selected = draft.trim(); usingBuildDefault = false; reviewed = draftTarget?.value; password = ""; authorized = false; editing = false
                }, modifier = Modifier.weight(1f).heightIn(min=48.dp).testTag("confirm-source-target"),
                    enabled = draftTarget != null && !state.connecting) { DisplayText("确认目标，返回登录") }
                else Button(shape=androidx.compose.foundation.shape.RoundedCornerShape(PaperSpec.ButtonRadius), onClick = { connect(selected, username, password); password = "" },
                    modifier = Modifier.weight(1f).heightIn(min=48.dp).testTag("bookhub-login-submit"),
                    enabled = canConnect && username.isNotBlank() && password.isNotEmpty() && !state.connecting) { DisplayText("登录并连接") }
    }) {
                Column(Modifier.weight(1f).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if(state.remote || state.sourceLabel.contains("重新登录"))DisplayText(when {
                        state.sourceLabel.contains("重新登录") -> "BookHub · 会话需重新登录"
                        state.remote -> "BookHub · 已连接"
                        else -> "BookHub · 未登录"
                    }, fontSize = 14.sp)
                    state.retentionNote?.let { DisplayText(it, fontSize = 12.sp) }
                    if (editing) {
                        DisplayText("填写你管理或获准使用的 HTTPS 地址。密码只发送到核对过的地址，不保存。",fontSize=PaperSpec.Supporting,color=HomeMuted)
                        OutlinedTextField(value = draft, onValueChange = {
                            draft = it; password = ""; authorized = false; reviewed = null
                        }, singleLine = true, label = { PaperSourceLabel("我的服务地址（HTTPS）") },
                            shape=RoundedCornerShape(PaperSpec.SmallRadius),colors=paperSourceFieldColors(),textStyle=MaterialTheme.typography.bodyMedium,
                            modifier = Modifier.fillMaxWidth().testTag("source-address-editor"),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri), enabled = !state.connecting)
                        DisplayText("登录成功后才切换服务。密码不会跟随跨域跳转。",fontSize=PaperSpec.Caption,color=HomeMuted)
                        if (selected.isNotBlank()) TextButton(onClick = {
                            editing = false; draft = selected; reviewed = null; password = ""; authorized = false
                        }) { DisplayText("取消编辑，返回登录") }
                    } else {
                        if (usingBuildDefault) {
                            DisplayText("编译默认书源 · 连接目标", fontSize = 14.sp)
                            androidx.compose.material3.Text(selectedTarget?.uri?.let { it.host + if (it.port == -1) "" else ":${it.port}" }.orEmpty(),
                                fontSize = 14.sp, modifier = Modifier.testTag("build-default-destination"))
                            DisplayText("请核对服务归属。账号密码仅发往此 HTTPS 目标；也可编辑地址使用自己的服务。", fontSize = 12.sp)
                        } else DisplayText(if (selected.isBlank()) "尚未配置书源" else "目标书源已配置 · 地址已隐藏", fontSize = PaperSpec.Supporting,color=HomeMuted)
                        TextButton(onClick = {
                            editing = true; draft = selected; reviewed = null; password = ""; authorized = false
                        }, modifier = Modifier.testTag("edit-source-address"), enabled = !state.connecting) { DisplayText("编辑书源地址") }
                        if (reviewed == null) DisplayText("登录前请进入编辑页核对目标；已有会话不受影响。", fontSize = 12.sp)
                    OutlinedTextField(value = username, onValueChange = { username = it }, singleLine = true,
                        label = { PaperSourceLabel("服务账号") },modifier=Modifier.fillMaxWidth(),enabled = !state.connecting,
                        shape=RoundedCornerShape(PaperSpec.SmallRadius),colors=paperSourceFieldColors(),textStyle=MaterialTheme.typography.bodyMedium)
                    OutlinedTextField(value = password, onValueChange = { password = it }, singleLine = true,
                        label = { PaperSourceLabel("服务密码") }, visualTransformation = PasswordVisualTransformation(),
                        modifier=Modifier.fillMaxWidth(),shape=RoundedCornerShape(PaperSpec.SmallRadius),colors=paperSourceFieldColors(),
                        textStyle=MaterialTheme.typography.bodyMedium,keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password), enabled = !state.connecting)
                    Surface(shape=RoundedCornerShape(PaperSpec.SmallRadius),
                        color=if(authorized)glassColors().accent.copy(alpha=.07f) else MaterialTheme.colorScheme.surface,
                        border=androidx.compose.foundation.BorderStroke(1.dp,if(authorized)glassColors().accent else HomeLine)) {
                        Row(Modifier.fillMaxWidth().heightIn(min=48.dp).toggleable(authorized,
                            enabled=reviewed!=null && !state.connecting,role=Role.Checkbox,onValueChange={authorized=it})
                            .padding(horizontal=10.dp,vertical=6.dp),verticalAlignment=Alignment.CenterVertically,
                            horizontalArrangement=Arrangement.spacedBy(8.dp)) {
                            Checkbox(checked=authorized,onCheckedChange=null,enabled=reviewed!=null && !state.connecting)
                            DisplayText("我已核对目标，并有权读取该服务中的内容。",Modifier.weight(1f),fontSize=PaperSpec.Supporting,color=HomeInk)
                        }
                    }
                    DisplayText("密码不保存。会话令牌在设备加密保存，退出或切换账号时清除。",fontSize=PaperSpec.Caption,color=HomeMuted)
                    if (state.remote) OutlinedButton(shape=androidx.compose.foundation.shape.RoundedCornerShape(PaperSpec.ButtonRadius), onClick = { password = ""; signOut() }, enabled = !state.connecting) { DisplayText("退出 BookHub，保留本机记录") }
                    if (state.connectionError != null) DisplayText(state.connectionError, color = MaterialTheme.colorScheme.error, fontSize = 12.sp)
                    }
                    if (state.connecting) LinearProgressIndicator(Modifier.fillMaxWidth())
                    Spacer(Modifier.height(20.dp))
                }
    }
}


@Composable
private fun PaperSourceLabel(text:String)=DisplayText(text,fontSize=PaperSpec.Supporting,color=HomeMuted)

@Composable
private fun paperSourceFieldColors()=OutlinedTextFieldDefaults.colors(
    focusedContainerColor=MaterialTheme.colorScheme.surfaceContainer,
    unfocusedContainerColor=MaterialTheme.colorScheme.surfaceContainer,
    focusedBorderColor=glassColors().accent,
    unfocusedBorderColor=HomeLine
)
