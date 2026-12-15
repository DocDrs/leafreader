package app.leafreader

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

@Composable
internal fun OpdsSubscriptionDialog(state: ReaderState, vm: ReaderViewModel, dismiss: () -> Unit) {
    val c = glassColors()
    var name by remember { mutableStateOf("") }
    var url by remember { mutableStateOf("") }
    var rights by remember { mutableStateOf(false) }
    val close = { vm.cancelAddCatalog(); dismiss() }

    SourceDialogScaffold(
        title = "添加 OPDS 订阅",
        tag = "opds-add-dialog",
        dismiss = close,
        subtitle = "OPDS 1 ATOM // 公开或自有免登录目录",
        actions = {
            Button(
                enabled = name.isNotBlank() && url.isNotBlank() && rights && !state.addingCatalog,
                onClick = { vm.addOpds(name, url, rights, dismiss) },
                shape = RoundedCornerShape(20.dp),
                colors = ButtonDefaults.buttonColors(containerColor = c.accent, contentColor = c.onAccent),
                modifier = Modifier.weight(1f).heightIn(min = 52.dp).testTag("opds-add-confirm")
            ) {
                DisplayText("添加", fontWeight = FontWeight.ExtraBold)
            }
        }
    ) {
        Column(
            Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Column(
                Modifier.fillMaxWidth()
                    .editorialCard(c, corner = 24.dp)
                    .padding(18.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                OutlinedTextField(
                    name,
                    { name = it },
                    label = { DisplayText("名称") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    modifier = Modifier.fillMaxWidth().testTag("opds-name")
                )
                OutlinedTextField(
                    url,
                    { url = it },
                    label = { DisplayText("HTTPS 目录地址") },
                    singleLine = true,
                    shape = RoundedCornerShape(16.dp),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri),
                    modifier = Modifier.fillMaxWidth().testTag("opds-url")
                )
                Button(
                    onClick = { name = "Wolne Lektury"; url = "https://wolnelektury.pl/opds/" },
                    enabled = !state.addingCatalog,
                    shape = RoundedCornerShape(14.dp),
                    colors = ButtonDefaults.buttonColors(
                        containerColor = c.accent,
                        contentColor = c.onAccent
                    ),
                    modifier = Modifier.testTag("opds-public-example")
                ) {
                    DisplayText("填入已核实公开示例", fontSize = 13.sp, fontWeight = FontWeight.ExtraBold)
                }
            }

            Column(
                Modifier.fillMaxWidth()
                    .editorialCard(c, corner = 20.dp)
                    .padding(14.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Checkbox(checked = rights, onCheckedChange = { rights = it }, modifier = Modifier.testTag("opds-rights"))
                    DisplayText("我有权下载并离线保留此源内容", fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                }
                DisplayText("OPDS 1 · 公开或自有免登录目录", color = HomeMuted, fontSize = 12.sp, modifier = Modifier.padding(start = 12.dp))
            }

            state.catalogAddError?.let {
                DisplayText(it, color = MaterialTheme.colorScheme.error, modifier = Modifier.testTag("opds-add-error"))
            }
            if (state.addingCatalog) LinearProgressIndicator(Modifier.fillMaxWidth(), color = c.accent)
            Spacer(Modifier.height(16.dp))
        }
    }
}
