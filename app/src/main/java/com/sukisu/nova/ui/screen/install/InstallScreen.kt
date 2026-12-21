@file:Suppress("RETURN_VALUE_NOT_USED", "RETURN_VALUE_NOT_USED_COERCION")

package com.sukisu.nova.ui.screen.install

import android.app.Activity
import android.content.Intent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.dropUnlessResumed
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import com.sukisu.nova.R
import com.sukisu.nova.getKernelRelease
import com.sukisu.nova.getKernelVersion
import com.sukisu.nova.ksuApp
import com.sukisu.nova.lsposed.LsposedInstaller
import com.sukisu.nova.ui.LocalUiMode
import com.sukisu.nova.ui.UiMode
import com.sukisu.nova.ui.component.choosekmidialog.ChooseKmiDialog
import com.sukisu.nova.ui.kernelFlash.KpmPatchOption
import com.sukisu.nova.ui.kernelFlash.component.SlotSelectionDialog
import com.sukisu.nova.ui.component.dialog.ConfirmResult
import com.sukisu.nova.ui.component.dialog.rememberConfirmDialog
import com.sukisu.nova.ui.component.dialog.rememberLoadingDialog
import com.sukisu.nova.ui.kernelFlash.rememberAnyKernel3State
import com.sukisu.nova.ui.navigation3.LocalNavigator
import com.sukisu.nova.ui.navigation3.Route
import com.sukisu.nova.ui.screen.flash.FlashIt
import com.sukisu.nova.ui.screen.susfs.util.SuSFSManager
import com.sukisu.nova.ui.util.LkmSelection
import com.sukisu.nova.ui.util.getAvailablePartitions
import com.sukisu.nova.ui.util.getCurrentKmi
import com.sukisu.nova.ui.util.getDefaultPartition
import com.sukisu.nova.ui.util.getLoadedBlockableModules
import com.sukisu.nova.ui.util.KNOWN_BLOCKABLE_MODULES
import com.sukisu.nova.ui.util.isBlockModulesValid
import com.sukisu.nova.ui.util.parseBlockModules
import com.sukisu.nova.ui.util.getSlotSuffix
import com.sukisu.nova.ui.util.isAbDevice
import android.net.Uri
import androidx.compose.material3.SnackbarHostState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.platform.LocalResources
import com.sukisu.nova.ui.component.dialog.DownloadDialog
import com.sukisu.nova.ui.util.*
import top.yukonga.miuix.kmp.basic.SnackbarHostState as MiuixSnackbarHostState
import androidx.compose.ui.unit.dp

private const val LSPOSED_BANNER = "刷机有风险，ROOT需谨慎。\n数据不备份，机主两行泪。"
private const val LSPOSED_DISCLAIMER =
    "我已了解刷入模块可能导致数据丢失或设备损坏，由此产生的一切后果由本人自行承担，与作者无关。"

@Composable
fun InstallScreen(
    preselectedKernelUri: Uri? = null
) {
    val navigator = LocalNavigator.current
    val context = LocalContext.current
    val snackbarHost = remember { SnackbarHostState() }
    val miuixSnackbarHost = remember { MiuixSnackbarHostState() }
    val uiMode = LocalUiMode.current
    val scope = rememberCoroutineScope()
    val resources = LocalResources.current
    var probeJob by remember { mutableStateOf<Job?>(null) }
    val loadingDialog = rememberLoadingDialog()
    val confirmDialog = rememberConfirmDialog()
    var showLsposedDisclaimer by rememberSaveable { mutableStateOf(false) }
    var lsposedDisclaimerText by rememberSaveable { mutableStateOf("") }
    var lsposedDisclaimerSeconds by rememberSaveable { mutableIntStateOf(5) }
    var lsposedBusy by rememberSaveable { mutableStateOf(false) }
    var lsposedDone by rememberSaveable { mutableStateOf(false) }
    var lsposedSummary by rememberSaveable {
        mutableStateOf("官方 LSPosed + ZygiskNext")
    }

    LaunchedEffect(showLsposedDisclaimer) {
        if (showLsposedDisclaimer) {
            lsposedDisclaimerSeconds = 5
            while (lsposedDisclaimerSeconds > 0) {
                delay(1000)
                lsposedDisclaimerSeconds--
            }
        }
    }

    val installMethodState = rememberSaveable { mutableStateOf<InstallMethod?>(null) }
    var installMethod by installMethodState
    var downloadDialogShown by rememberSaveable { mutableStateOf(false) }
    var remotePartitions by rememberSaveable { mutableStateOf(emptyList<String>()) }
    var remotePartitionSelectionIndex by rememberSaveable { mutableIntStateOf(0) }
    var lkmSelection by rememberSaveable { mutableStateOf<LkmSelection>(LkmSelection.KmiNone) }
    var partitionSelectionIndex by rememberSaveable { mutableIntStateOf(0) }
    var hasCustomSelected by rememberSaveable { mutableStateOf(false) }
    val showChooseKmiDialog = rememberSaveable { mutableStateOf(false) }
    var advancedOptionsShown by rememberSaveable { mutableStateOf(false) }
    var allowShell by rememberSaveable { mutableStateOf(false) }
    var enableAdb by rememberSaveable { mutableStateOf(false) }
    var forceBackup by rememberSaveable { mutableStateOf(false) }
    var kpmPatchOption by rememberSaveable { mutableStateOf(KpmPatchOption.FOLLOW_KERNEL) }
    val kpmEnabled = kpmPatchOption.enabled
    val kpmUndo = kpmPatchOption.undo
    val canPatchKpm = android.os.Build.SUPPORTED_ABIS.contains("arm64-v8a")
    val rootAvailable by produceState(initialValue = false) { value = rootAvailable() }
    var kpmKernelModuleEnabled by rememberSaveable { mutableStateOf(false) }
    var kpmKernelModuleUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    val isStandaloneKpm = installMethod == null && canPatchKpm && kpmEnabled
    val isStandaloneKpmModule =
        installMethod == null && canPatchKpm && rootAvailable && kpmKernelModuleEnabled
    var kpmBootExpanded by rememberSaveable { mutableStateOf(false) }
    var kpmBootUri by rememberSaveable { mutableStateOf<Uri?>(null) }
    var blockModulesEnabled by rememberSaveable { mutableStateOf(false) }
    var blockModules by rememberSaveable { mutableStateOf("") }
    var blockModulesPrefilled by rememberSaveable { mutableStateOf(false) }
    // Blocking a module the device needs can bootloop it, so nothing is
    // blocked unless the user explicitly opts in.
    val effectiveBlockModules = if (blockModulesEnabled) blockModules else ""

    // Pre-fill the block list with the known anti-root modules actually loaded
    // on this device, once. It only takes effect once the user opts in.
    LaunchedEffect(Unit) {
        if (!blockModulesPrefilled) {
            blockModulesPrefilled = true
            val detected = getLoadedBlockableModules()
            if (detected.isNotEmpty() && blockModules.isBlank()) {
                blockModules = detected.joinToString(",")
            }
        }
    }

    val bootConfig by produceState(initialValue = BootConfig()) { value = getBootConfig() }
    var spoofEnabled by rememberSaveable { mutableStateOf(false) }
    var spoofRelease by rememberSaveable { mutableStateOf("") }
    var spoofVersion by rememberSaveable { mutableStateOf("") }
    var spoofPrefilled by rememberSaveable { mutableStateOf(false) }

    LaunchedEffect(Unit) {
        if (!spoofPrefilled) {
            spoofPrefilled = true
            val (release, version) = withContext(Dispatchers.IO) {
                SuSFSManager.getKernelSpoofRelease() to SuSFSManager.getKernelSpoofVersion()
            }
            if (spoofRelease.isEmpty()) spoofRelease = release
            if (spoofVersion.isEmpty()) spoofVersion = version
        }
    }

    val effectiveSpoofRelease = if (spoofEnabled) spoofRelease else ""
    val effectiveSpoofVersion = if (spoofEnabled) spoofVersion else ""

    LaunchedEffect(bootConfig) {
        // boot 镜像里已有伪装配置时，默认打开开关，避免静默覆盖
        if (bootConfig.spoofRelease.isNotEmpty() || bootConfig.spoofVersion.isNotEmpty()) {
            spoofEnabled = true
        }
        spoofRelease = bootConfig.spoofRelease.ifEmpty { spoofRelease }
        spoofVersion = bootConfig.spoofVersion.ifEmpty { spoofVersion }
    }

    val currentKmi by produceState(initialValue = "") { value = getCurrentKmi() }
    val kpmBundledModuleAvailable by produceState(initialValue = false, currentKmi) {
        value = currentKmi.isNotBlank() && runCatching {
            ksuApp.assets.open("kpm/modules/kpm-$currentKmi.ko").close()
        }.isSuccess
    }
    // A boot image that already carries kpimg serves KPM from the kernel
    // itself, so loading a separate kpm.ko is unnecessary and confusing.
    // Unknown results fail closed and hide the module area as well.
    val kpmHost by produceState(initialValue = KpmHost.Unknown, rootAvailable, canPatchKpm) {
        value = if (rootAvailable && canPatchKpm) getKpmHost() else KpmHost.Unknown
    }
    val kpmKernelModuleAvailable =
        kpmHost == KpmHost.Module || kpmHost == KpmHost.None
    // A custom kpm.ko is built against one kernel; show the release recorded in
    // its .modinfo so a wrong download is visible before installing.
    val kpmKernelRelease = remember { getKernelRelease() }
    val kpmModuleVermagic by produceState(initialValue = null as String?, kpmKernelModuleUri) {
        value = kpmKernelModuleUri?.let { uri ->
            withContext(Dispatchers.IO) { readKoVermagic(context, uri) }
        }
    }
    LaunchedEffect(kpmHost) {
        // The boot kernel serves KPM itself; a persisted module toggle from
        // an earlier boot would no longer make sense.
        if (kpmHost == KpmHost.BootImage) kpmKernelModuleEnabled = false
    }
    val partitions by produceState(initialValue = emptyList()) { value = getAvailablePartitions() }
    val defaultPartition by produceState(initialValue = "") { value = getDefaultPartition() }
    val isAbDevice by produceState(initialValue = false) { value = isAbDevice() }
    val isGkiDevice by produceState(initialValue = false) { value = getKernelVersion().isGKI() }

    val selectFileTip = stringResource(id = R.string.select_file_tip, defaultPartition)

    val downloadFileMsg = stringResource(id = R.string.download_dialog_msg)

    val horizonKernelSummary = stringResource(R.string.horizon_kernel_summary)
    val installMethodOptions = remember(lsposedSummary) {
        listOf(InstallMethod.Lsposed(summary = lsposedSummary))
    }

    // AnyKernel3 状态
    val anyKernel3State = rememberAnyKernel3State(
        installMethodState = installMethodState,
        preselectedKernelUri = preselectedKernelUri?.toString(),
        horizonKernelSummary = horizonKernelSummary,
        isAbDevice = isAbDevice
    )

    val showSlotSelectionDialog = anyKernel3State.showSlotSelectionDialog && isAbDevice

    // 槽位选择对话框
    if (showSlotSelectionDialog) {
        SlotSelectionDialog(
            show = true,
            onDismiss = { anyKernel3State.onDismissSlotDialog() },
            onSlotSelected = { slot ->
                anyKernel3State.onSlotSelected(slot)
            }
        )
    }

    val isOta = installMethod is InstallMethod.DirectInstallToInactiveSlot
    val slotSuffix by produceState(initialValue = "", isOta) { value = getSlotSuffix(isOta) }
    val defaultIndex = remember(partitions, defaultPartition) {
        partitions.indexOf(defaultPartition).coerceAtLeast(0)
    }

    LaunchedEffect(partitions, defaultIndex, hasCustomSelected) {
        if (partitions.isEmpty()) return@LaunchedEffect
        if (!hasCustomSelected) {
            partitionSelectionIndex = defaultIndex.coerceIn(0, partitions.lastIndex)
        } else if (partitionSelectionIndex > partitions.lastIndex) {
            partitionSelectionIndex = partitions.lastIndex
        }
    }

    val displayPartitions = remember(partitions, defaultPartition) {
        partitions.map { name -> if (defaultPartition == name) "$name (default)" else name }
    }
    val remoteDisplayPartitions = remember(remotePartitions, defaultPartition) {
        remotePartitions.map { name -> if (defaultPartition == name) "$name (default)" else name }
    }

    fun showMessage(message: String) {
        scope.launch {
            if (uiMode == UiMode.Material) {
                snackbarHost.showSnackbar(message)
            } else {
                miuixSnackbarHost.showSnackbar(message)
            }
        }
    }

    fun startLsposedInstall() {
        lsposedBusy = true
        lsposedDone = false
        lsposedSummary = "正在检查 root 权限…"
        scope.launch {
            try {
                if (!LsposedInstaller.hasRoot()) {
                    lsposedBusy = false
                    lsposedSummary = "未检测到 root 权限"
                    return@launch
                }
                val rootKind = LsposedInstaller.detectRoot()
                if (rootKind == LsposedInstaller.RootKind.UNKNOWN) {
                    throw LsposedInstaller.InstallerException("未检测到 Magisk、APatch 或 KernelSU")
                }
                lsposedSummary = "正在下载 LSPosed…"
                val lsposed = LsposedInstaller.download(
                    context,
                    LsposedInstaller.LSPOSED_URL,
                    "lsposed.zip",
                )
                lsposedSummary = "正在下载 ZygiskNext…"
                val zygiskNext = LsposedInstaller.download(
                    context,
                    LsposedInstaller.ZYGISK_NEXT_URL,
                    "zygisk-next.zip",
                )
                lsposedSummary = "正在刷入 ZygiskNext（${rootKind.label}）…"
                LsposedInstaller.flash(rootKind, zygiskNext).getOrThrow()
                lsposedSummary = "正在刷入 LSPosed（${rootKind.label}）…"
                LsposedInstaller.flash(rootKind, lsposed).getOrThrow()
                lsposedBusy = false
                lsposedDone = true
                lsposedSummary = "安装完成，请重启"
            } catch (error: Exception) {
                lsposedBusy = false
                lsposedDone = false
                lsposedSummary = "安装失败：${error.message ?: "未知错误"}"
            }
        }
    }

    fun rebootAfterLsposedInstall() {
        lsposedBusy = true
        lsposedSummary = "正在重启…"
        scope.launch {
            if (!LsposedInstaller.reboot()) {
                lsposedBusy = false
                lsposedSummary = "重启失败，请手动重启设备"
            }
        }
    }

    val blockModulesInvalidMessage = stringResource(R.string.install_block_modules_invalid)
    val doInstall: () -> Unit = {
        val wantKpmModule =
            rootAvailable && kpmKernelModuleEnabled && kpmKernelModuleAvailable
        val method = installMethod
        // A kpm.ko host and the boot-image KPM patch are two different hosts;
        // enabling the module leaves the boot image's KPM state untouched.
        val bootKpmEnabled = kpmEnabled && !wantKpmModule
        val bootKpmUndo = kpmUndo && !wantKpmModule
        when {
            wantKpmModule && kpmKernelModuleUri == null && !kpmBundledModuleAvailable ->
                showMessage(resources.getString(R.string.install_kpm_module_unavailable))

            method == null && wantKpmModule ->
                navigator.push(Route.Flash(FlashIt.InstallKpmModule(kpmKernelModuleUri)))

            isStandaloneKpm ->
                navigator.push(Route.Flash(FlashIt.PatchKpmBoot(boot = kpmBootUri, undo = kpmUndo)))

            !isBlockModulesValid(effectiveBlockModules) ->
                showMessage(blockModulesInvalidMessage)

            method != null -> {
                if (bootKpmEnabled && method is InstallMethod.DirectInstallToInactiveSlot) {
                    showMessage(resources.getString(R.string.install_kpm_inactive_unsupported))
                } else {
                    val moduleStep =
                        if (wantKpmModule) FlashIt.InstallKpmModule(kpmKernelModuleUri) else null
                    when (method) {
                        is InstallMethod.Lsposed -> Unit
                        is InstallMethod.HorizonKernel -> {
                            method.uri?.let { uri ->
                                navigator.push(
                                    Route.KernelFlash(
                                        kernelUri = uri,
                                        selectedSlot = method.slot,
                                        kpmPatchEnabled = bootKpmEnabled &&
                                            kpmPatchOption == KpmPatchOption.PATCH_KPM,
                                        kpmUndoPatch = bootKpmUndo &&
                                            kpmPatchOption == KpmPatchOption.UNDO_PATCH_KPM,
                                        kpmModuleEnabled = wantKpmModule,
                                        kpmModuleUri = kpmKernelModuleUri,
                                    )
                                )
                            }
                        }
                        else -> {
                            val isOta = method is InstallMethod.DirectInstallToInactiveSlot
                            val step: FlashIt? = when (method) {
                                is InstallMethod.DownloadFile -> {
                                    val url = method.url
                                    val partition = method.partition
                                    if (url == null || partition == null) {
                                        null
                                    } else {
                                        FlashIt.DownloadBoot(
                                            url = url,
                                            partition = partition,
                                            kpmEnabled = bootKpmEnabled,
                                            kpmUndo = bootKpmUndo,
                                            kpmBoot = kpmBootUri,
                                            lkm = lkmSelection,
                                            allowShell = allowShell,
                                            enableAdb = enableAdb,
                                            backup = forceBackup,
                                            blockModules = effectiveBlockModules,
                                            spoofRelease = effectiveSpoofRelease.trim(),
                                            spoofVersion = effectiveSpoofVersion.trim(),
                                        )
                                    }
                                }
                                else -> FlashIt.FlashBoot(
                                    boot = if (method is InstallMethod.SelectFile) method.uri else null,
                                    kpmEnabled = bootKpmEnabled,
                                    kpmUndo = bootKpmUndo,
                                    kpmBoot = kpmBootUri,
                                    lkm = lkmSelection,
                                    ota = isOta,
                                    partition = partitions.getOrNull(partitionSelectionIndex),
                                    allowShell = allowShell,
                                    enableAdb = enableAdb,
                                    backup = method is InstallMethod.SelectFile && forceBackup,
                                    blockModules = effectiveBlockModules,
                                    spoofRelease = effectiveSpoofRelease.trim(),
                                    spoofVersion = effectiveSpoofVersion.trim(),
                                )
                            }
                            if (step != null) {
                                navigator.push(
                                    Route.Flash(
                                        if (moduleStep != null) {
                                            FlashIt.Sequence(listOf(step, moduleStep))
                                        } else {
                                            step
                                        }
                                    )
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    val onInstall: () -> Unit = {
        val unknownModules = if (isStandaloneKpm || isStandaloneKpmModule || !isBlockModulesValid(effectiveBlockModules)) {
            emptyList()
        } else {
            parseBlockModules(effectiveBlockModules).filter { it !in KNOWN_BLOCKABLE_MODULES }
        }
        if (unknownModules.isEmpty()) {
            doInstall()
        } else {
            scope.launch {
                val result = confirmDialog.awaitConfirm(
                    title = resources.getString(R.string.install_block_modules_unknown_title),
                    content = resources.getString(
                        R.string.install_block_modules_unknown_content,
                        unknownModules.joinToString(", ")
                    ),
                    confirm = resources.getString(R.string.confirm),
                    dismiss = resources.getString(R.string.cancel)
                )
                if (result == ConfirmResult.Confirmed) doInstall()
            }
        }
    }

    ChooseKmiDialog(
        show = showChooseKmiDialog.value,
        onDismissRequest = { showChooseKmiDialog.value = false },
        onSelected = { kmi ->
            kmi?.let {
                lkmSelection = LkmSelection.KmiString(it)
                onInstall()
            }
        }
    )

    DownloadDialog(
        show = downloadDialogShown,
        onConfirm = { url ->
            downloadDialogShown = false
            probeJob?.cancel()
            probeJob = scope.launch {
                try {
                    loadingDialog.showLoading()
                    val result = probeRemoteBootPartitions(url)
                    if (result.partitions.isEmpty()) {
                        showMessage(resources.getString(R.string.download_no_boot_partition))
                    } else {
                        val defaultIdx = result.partitions.indexOf(defaultPartition).coerceAtLeast(0)
                        remotePartitions = result.partitions
                        remotePartitionSelectionIndex = defaultIdx
                        installMethod = InstallMethod.DownloadFile(
                            url = url,
                            partition = result.partitions[defaultIdx],
                            summary = downloadFileMsg,
                        )
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    showMessage(
                        resources.getString(R.string.download_probe_failed, e.message ?: "")
                    )
                } finally {
                    loadingDialog.hide()
                }
            }
        },
        onDismiss = { downloadDialogShown = false }
    )

    val selectLkmLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        if (it.resultCode == Activity.RESULT_OK) {
            it.data?.data?.let { uri ->
                if (isKoFile(context, uri)) {
                    lkmSelection = LkmSelection.LkmUri(uri)
                } else {
                    lkmSelection = LkmSelection.KmiNone
                    showMessage(resources.getString(R.string.install_only_support_ko_file))
                }
            }
        }
    }
    val selectImageLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) {
        val uri = it.data?.data
        if (it.resultCode != Activity.RESULT_OK || uri == null) {
            installMethod = null
            return@rememberLauncherForActivityResult
        }
        val option = when (installMethod) {
            is InstallMethod.SelectFile -> InstallMethod.SelectFile(uri, summary = selectFileTip)
            is InstallMethod.HorizonKernel -> InstallMethod.HorizonKernel(uri, summary = horizonKernelSummary)
            else -> null
        }
        option?.let { opt ->
            installMethod = opt
            // 对于 HorizonKernel，需要触发 AnyKernel3 流程（槽位选择和 KPM 修补）
            if (opt is InstallMethod.HorizonKernel) {
                anyKernel3State.onHorizonKernelSelected(opt)
            }
        }
    }

    val selectKpmModuleLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri ->
                if (isKoFile(context, uri)) {
                    kpmKernelModuleUri = uri
                } else {
                    showMessage(resources.getString(R.string.install_only_support_ko_file))
                }
            }
        }
    }

    val selectKpmBootLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result ->
        if (result.resultCode == Activity.RESULT_OK) {
            result.data?.data?.let { uri ->
                kpmBootUri = uri
            }
        }
    }

    val state = InstallUiState(
        installMethod = installMethod,
        lkmSelection = lkmSelection,
        partitionSelectionIndex = partitionSelectionIndex,
        displayPartitions = displayPartitions,
        remoteDisplayPartitions = remoteDisplayPartitions,
        remotePartitionSelectionIndex = remotePartitionSelectionIndex,
        currentKmi = currentKmi,
        slotSuffix = slotSuffix,
        installMethodOptions = installMethodOptions,
        canSelectPartition = installMethod is InstallMethod.DirectInstall ||
            installMethod is InstallMethod.DirectInstallToInactiveSlot ||
            installMethod is InstallMethod.DownloadFile,
        advancedOptionsShown = advancedOptionsShown,
        allowShell = allowShell,
        enableAdb = enableAdb,
        forceBackup = forceBackup,
        canForceBackup = installMethod is InstallMethod.SelectFile,
        kpmPatchOption = kpmPatchOption,
        kpmBootExpanded = kpmBootExpanded,
        kpmBootUri = kpmBootUri,
        kpmKernelModuleEnabled = kpmKernelModuleEnabled,
        kpmKernelModuleUri = kpmKernelModuleUri,
        kpmKernelModuleAvailable = kpmKernelModuleAvailable,
        kpmBundledModuleAvailable = kpmBundledModuleAvailable,
        kpmModuleVermagic = kpmModuleVermagic,
        kpmKernelRelease = kpmKernelRelease,
        canPatchKpm = canPatchKpm,
        rootAvailable = rootAvailable,
        blockModulesEnabled = blockModulesEnabled,
        blockModules = blockModules,
        blockModulesValid = isBlockModulesValid(effectiveBlockModules),
        spoofEnabled = spoofEnabled,
        spoofRelease = spoofRelease,
        spoofVersion = spoofVersion,
        lsposedBusy = lsposedBusy,
        lsposedDone = lsposedDone,
    )
    val actions = InstallScreenActions(
        onBack = dropUnlessResumed { navigator.pop() },
        onSelectMethod = { method ->
            if (method is InstallMethod.HorizonKernel && method.uri != null) {
                anyKernel3State.onHorizonKernelSelected(method)
            } else {
                installMethod = method
                if (method is InstallMethod.Lsposed && !lsposedBusy && !lsposedDone) {
                    lsposedDisclaimerText = ""
                    showLsposedDisclaimer = true
                }
            }
        },
        onDownloadFile = {
            downloadDialogShown = true
        },
        onSelectBootImage = { method ->
            // 在打开文件选择器之前，先设置 installMethod
            installMethod = method
            selectImageLauncher.launch(Intent(Intent.ACTION_GET_CONTENT).apply {
                type = "application/*"
                putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/octet-stream", "application/zip"))
            })
        },
        onUploadLkm = {
            selectLkmLauncher.launch(Intent(Intent.ACTION_GET_CONTENT).apply { type = "application/octet-stream" })
        },
        onClearLkm = { lkmSelection = LkmSelection.KmiNone },
        onSelectPartition = { index ->
            hasCustomSelected = true
            val method = installMethod
            if (method is InstallMethod.DownloadFile) {
                remotePartitionSelectionIndex = index
                installMethod = method.copy(partition = remotePartitions.getOrNull(index))
            } else {
                partitionSelectionIndex = index
            }
        },
        onNext = {
            if (installMethod is InstallMethod.Lsposed) {
                if (lsposedDone) {
                    rebootAfterLsposedInstall()
                } else if (!lsposedBusy) {
                    lsposedDisclaimerText = ""
                    showLsposedDisclaimer = true
                }
            } else {
                val isLkmSelected = lkmSelection != LkmSelection.KmiNone
                val isKmiUnknown = currentKmi.isBlank()
                val isKmiUnresolved = when (installMethod) {
                    // The download flow extracts the KMI itself; no manual
                    // selection needed.
                    is InstallMethod.DownloadFile -> false
                    is InstallMethod.SelectFile -> true
                    else -> isKmiUnknown
                }
                if (!isStandaloneKpm && !isStandaloneKpmModule && isGkiDevice && !isLkmSelected && isKmiUnresolved && installMethod !is InstallMethod.HorizonKernel) {
                    showChooseKmiDialog.value = true
                } else {
                    onInstall()
                }
            }
        },
        onAdvancedOptionsClicked = {
            advancedOptionsShown = !advancedOptionsShown
        },
        onPatchKpmFile = {
            kpmKernelModuleEnabled = false
            selectKpmBootLauncher.launch(Intent(Intent.ACTION_GET_CONTENT).apply {
                type = "*/*"
                putExtra(Intent.EXTRA_MIME_TYPES, arrayOf("application/octet-stream", "application/x-boot-img"))
            })
        },
        onKpmOptionChange = { kpmPatchOption = it },
        onToggleKpmBoot = { kpmBootExpanded = !kpmBootExpanded },
        onClearKpmBoot = { kpmBootUri = null },
        onToggleKpmKernelModule = { enabled ->
            kpmKernelModuleEnabled = enabled
            if (enabled) {
                // The manual boot picker is a boot-image KPM operation; the
                // module host takes precedence while it is enabled.
                kpmBootExpanded = false
            }
        },
        onSelectKpmKernelModule = {
            selectKpmModuleLauncher.launch(Intent(Intent.ACTION_GET_CONTENT).apply {
                type = "*/*"
            })
        },
        onClearKpmKernelModule = { kpmKernelModuleUri = null },
        onTestKpmKernelModule = {
            if (kpmKernelModuleUri == null && !kpmBundledModuleAvailable) {
                showMessage(resources.getString(R.string.install_kpm_module_unavailable))
            } else {
                navigator.push(Route.Flash(FlashIt.InstallKpmModule(kpmKernelModuleUri, persist = false)))
            }
        },
        onRemoveKpmKernelModule = {
            navigator.push(Route.Flash(FlashIt.RemoveKpmModule))
        },
        onSelectAllowShell = {
            allowShell = it
        },
        onSelectEnableAdb = {
            enableAdb = it
        },
        onSelectForceBackup = {
            forceBackup = it
        },
        onSpoofEnabledChange = {
            spoofEnabled = it
            if (!it) {
                // 关闭开关时清空已填写的值
                spoofRelease = ""
                spoofVersion = ""
                if (rootAvailable) {
                    scope.launch {
                        runCatching {
                            SuSFSManager.saveUnameValue("default")
                            SuSFSManager.saveBuildTimeValue("default")
                        }
                    }
                }
            }
        },
        onSpoofReleaseChange = {
            spoofRelease = it
            if (rootAvailable) {
                scope.launch {
                    runCatching {
                        SuSFSManager.saveUnameValue(it.trim().ifBlank { "default" })
                    }
                }
            }
        },
        onSpoofVersionChange = {
            spoofVersion = it
            if (rootAvailable) {
                scope.launch {
                    runCatching {
                        SuSFSManager.saveBuildTimeValue(it.trim().ifBlank { "default" })
                    }
                }
            }
        },
        onHorizonKernelSelected = { method ->
            anyKernel3State.onHorizonKernelSelected(method)
        },
        onReopenSlotDialog = { method ->
            anyKernel3State.onReopenSlotDialog(method)
        },
        onSelectBlockModules = {
            blockModulesEnabled = it
        },
        onBlockModulesChange = {
            blockModules = it
        }
    )

    when (LocalUiMode.current) {
        UiMode.Miuix -> InstallScreenMiuix(state, actions, miuixSnackbarHost)
        UiMode.Material -> InstallScreenMaterial(state, actions, snackbarHost)
    }

    if (showLsposedDisclaimer) {
        val canConfirm = lsposedDisclaimerText == LSPOSED_DISCLAIMER &&
            lsposedDisclaimerSeconds == 0
        AlertDialog(
            onDismissRequest = { showLsposedDisclaimer = false },
            title = { Text("免责声明") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text(
                        LSPOSED_BANNER,
                        color = MaterialTheme.colorScheme.error,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                    )
                    SelectionContainer {
                        Text(LSPOSED_DISCLAIMER)
                    }
                    Text("请完整输入上面的免责文本，并等待倒计时结束后确认。")
                    OutlinedTextField(
                        value = lsposedDisclaimerText,
                        onValueChange = { lsposedDisclaimerText = it },
                        label = { Text("输入免责文本") },
                        modifier = Modifier.fillMaxWidth(),
                        minLines = 4,
                    )
                    Text(
                        if (lsposedDisclaimerSeconds > 0) {
                            "请等待 ${lsposedDisclaimerSeconds} 秒"
                        } else {
                            "已可确认"
                        },
                        color = if (lsposedDisclaimerSeconds > 0) {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        } else {
                            MaterialTheme.colorScheme.primary
                        },
                    )
                }
            },
            confirmButton = {
                TextButton(
                    enabled = canConfirm,
                    onClick = {
                        showLsposedDisclaimer = false
                        startLsposedInstall()
                    },
                ) { Text("我同意并安装") }
            },
            dismissButton = {
                TextButton(onClick = { showLsposedDisclaimer = false }) { Text("取消") }
            },
        )
    }
}
