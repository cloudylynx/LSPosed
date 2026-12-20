package com.sukisu.nova.ui.screen.install

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Error
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.sukisu.nova.lsposed.LsposedInstaller
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val BANNER = "刷机有风险，ROOT需谨慎。\n数据不备份，机主两行泪。"
private const val DISCLAIMER = "我已了解刷入模块可能导致数据丢失或设备损坏，由此产生的一切后果由本人自行承担，与作者无关。"

private enum class Phase { CHECKING, NO_ROOT, READY, WORKING, DONE, FAILED }

/**
 * Install LSPosed + ZygiskNext: root check -> disclaimer gate -> download -> flash -> reboot.
 */
@Composable
fun LsposedInstallScreen() {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    val phase = remember { mutableStateOf(Phase.CHECKING) }
    val rootKind = remember { mutableStateOf(LsposedInstaller.RootKind.UNKNOWN) }
    val log = remember { mutableStateOf("") }

    // Disclaimer gate state
    val showDisclaimer = remember { mutableStateOf(false) }
    val typed = remember { mutableStateOf("") }
    val secondsLeft = remember { mutableStateOf(5) }

    LaunchedEffect(Unit) {
        if (!LsposedInstaller.hasRoot()) {
            phase.value = Phase.NO_ROOT
        } else {
            rootKind.value = LsposedInstaller.detectRoot()
            phase.value = Phase.READY
        }
    }

    // 5-second cooldown whenever the disclaimer dialog is open
    LaunchedEffect(showDisclaimer.value) {
        if (showDisclaimer.value) {
            secondsLeft.value = 5
            while (secondsLeft.value > 0) {
                delay(1000)
                secondsLeft.value--
            }
        }
    }

    fun startInstall() {
        phase.value = Phase.WORKING
        log.value = ""
        scope.launch {
            try {
                append(log) { "Downloading LSPosed...\n" }
                val lsp = LsposedInstaller.download(context, LsposedInstaller.LSPOSED_URL, "lsposed.zip")
                append(log) { "Downloading ZygiskNext...\n" }
                val zygisk = LsposedInstaller.download(context, LsposedInstaller.ZYGISK_NEXT_URL, "zygisk-next.zip")
                val kind = rootKind.value
                append(log) { "Root: ${kind.label}\nFlashing ZygiskNext...\n" }
                val r1 = LsposedInstaller.flash(kind, zygisk)
                append(log) { r1.getOrElse { "ERR: ${it.message}" } + "\n" }
                r1.exceptionOrNull()?.let { throw it }
                append(log) { "Flashing LSPosed...\n" }
                val r2 = LsposedInstaller.flash(kind, lsp)
                append(log) { r2.getOrElse { "ERR: ${it.message}" } + "\n" }
                r2.exceptionOrNull()?.let { throw it }
                phase.value = Phase.DONE
            } catch (e: Exception) {
                append(log) { "FAILED: ${e.message}\n" }
                phase.value = Phase.FAILED
            }
        }
    }

    val accepted = typed.value.trim() == DISCLAIMER && secondsLeft.value == 0

    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.surface).verticalScroll(rememberScrollState()).padding(20.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        Text("Install LSPosed", style = MaterialTheme.typography.headlineMedium, fontWeight = FontWeight.Bold)

        Card(
            Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp),
            colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLowest),
        ) {
            Column(Modifier.padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                when (phase.value) {
                    Phase.CHECKING -> {
                        CircularProgressIndicator(Modifier.size(24.dp))
                        Text("Checking root access...")
                    }
                    Phase.NO_ROOT -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Error, null, tint = MaterialTheme.colorScheme.error)
                            Spacer(Modifier.size(10.dp))
                            Text("请授予 root 权限", fontWeight = FontWeight.Bold)
                        }
                        Text("请在 root 管理器里授予 LSPosed NEXT root 权限后重新打开此页。")
                    }
                    Phase.READY -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.size(10.dp))
                            Text("Root: ${rootKind.value.label}", fontWeight = FontWeight.Bold)
                        }
                        Text(BANNER, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Medium)
                        Text("将下载并刷入官方 LSPosed + ZygiskNext 模块。")
                        Button(
                            onClick = { typed.value = ""; showDisclaimer.value = true },
                            Modifier.fillMaxWidth(),
                        ) { Text("安装") }
                    }
                    Phase.WORKING -> {
                        CircularProgressIndicator(Modifier.size(24.dp))
                        Text("正在安装，请稍候…")
                    }
                    Phase.DONE -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.CheckCircle, null, tint = MaterialTheme.colorScheme.primary)
                            Spacer(Modifier.size(10.dp))
                            Text("安装完成，请重启", fontWeight = FontWeight.Bold)
                        }
                        Button(
                            onClick = { scope.launch { LsposedInstaller.reboot() } },
                            Modifier.fillMaxWidth(),
                        ) {
                            Icon(Icons.Filled.Refresh, null); Spacer(Modifier.size(8.dp)); Text("重启")
                        }
                    }
                    Phase.FAILED -> {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            Icon(Icons.Filled.Error, null, tint = MaterialTheme.colorScheme.error)
                            Spacer(Modifier.size(10.dp))
                            Text("安装失败", fontWeight = FontWeight.Bold)
                        }
                        Button(onClick = { startInstall() }, Modifier.fillMaxWidth()) { Text("重试") }
                    }
                }
            }
        }

        if (log.value.isNotBlank()) {
            Card(Modifier.fillMaxWidth(), shape = RoundedCornerShape(20.dp)) {
                Text(log.value, Modifier.padding(16.dp), style = MaterialTheme.typography.bodySmall)
            }
        }
        Spacer(Modifier.height(20.dp))
    }

    if (showDisclaimer.value) {
        AlertDialog(
            onDismissRequest = { showDisclaimer.value = false },
            title = { Text("免责声明") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(DISCLAIMER, color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.Bold)
                    Text("请在下方完整输入上面的免责文本以确认你已阅读并同意：", style = MaterialTheme.typography.bodySmall)
                    OutlinedTextField(
                        value = typed.value,
                        onValueChange = { typed.value = it },
                        label = { Text("输入免责文本") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 3,
                    )
                    Text(
                        if (secondsLeft.value > 0) "请等待 ${secondsLeft.value} 秒" else "已可确认",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (secondsLeft.value > 0) MaterialTheme.colorScheme.onSurfaceVariant
                        else MaterialTheme.colorScheme.primary,
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = accepted,
                    onClick = {
                        showDisclaimer.value = false
                        startInstall()
                    },
                ) { Text("我同意并安装") }
            },
            dismissButton = { TextButton(onClick = { showDisclaimer.value = false }) { Text("取消") } },
        )
    }
}

private fun append(state: androidx.compose.runtime.MutableState<String>, block: () -> String) {
    state.value += block()
}
