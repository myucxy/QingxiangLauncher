package com.qingxiang.launcher.ui.setup

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.qingxiang.launcher.core.guard.GuardStatusSnapshot
import com.qingxiang.launcher.core.rom.RomHelper
import com.qingxiang.launcher.core.tts.BundledTtsAction
import com.qingxiang.launcher.core.tts.BundledTtsPolicy
import com.qingxiang.launcher.core.tts.BundledTtsStatus
import com.qingxiang.launcher.core.tts.BundledTtsWorkState
import com.qingxiang.launcher.core.tts.TtsEngineStatus
import com.qingxiang.launcher.data.prefs.PinSecurityHelper

@Composable
fun SetupWizardScreen(
    guardStatus: GuardStatusSnapshot,
    ttsEngineStatus: TtsEngineStatus,
    bundledTtsStatus: BundledTtsStatus,
    bundledTtsWorkState: BundledTtsWorkState,
    onSavePinAndRecovery: (pin: String, recoveryCode: String) -> Unit,
    onQuickAddContact: (displayName: String, wechatId: String, wechatName: String, phone: String) -> Unit,
    onRequestPhonePermissions: () -> Unit,
    onExtractAndInstallBundledTts: (forceReextract: Boolean, preferRoot: Boolean) -> Unit,
    onInstallPreparedTtsApk: (preferRoot: Boolean) -> Unit,
    onOpenUnknownSourcesForTts: () -> Unit,
    onReinitializeTtsAndTest: () -> Unit,
    onCompleteSetup: () -> Unit
) {
    val context = LocalContext.current
    var step by rememberSaveable { mutableIntStateOf(1) }

    var pin by rememberSaveable { mutableStateOf("") }
    var confirmPin by rememberSaveable { mutableStateOf("") }
    var recoveryCode by rememberSaveable { mutableStateOf("") }
    var errorMsg by rememberSaveable { mutableStateOf<String?>(null) }

    var firstDisplayName by rememberSaveable { mutableStateOf("") }
    var firstWeChatId by rememberSaveable { mutableStateOf("") }
    var firstWeChatName by rememberSaveable { mutableStateOf("") }
    var firstPhone by rememberSaveable { mutableStateOf("") }

    Surface(
        modifier = Modifier
            .fillMaxSize()
            .statusBarsPadding()
            .navigationBarsPadding(),
        color = MaterialTheme.colorScheme.background
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp)
        ) {
            Text(
                text = "欢迎使用清享桌面",
                style = MaterialTheme.typography.headlineLarge,
                color = MaterialTheme.colorScheme.primary
            )
            Text(
                text = "子女首次装机向导（第 $step / 3 步）",
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            when (step) {
                1 -> {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text("设置 6 位子女管理密码（PIN）", style = MaterialTheme.typography.titleLarge)
                            Text(
                                "老人日常使用时主屏无设置入口；家人连续点击主屏时间 5 次并输入此密码即可进入后台。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedTextField(
                                value = pin,
                                onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) pin = it },
                                label = { Text("6 位数字管理密码") },
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = confirmPin,
                                onValueChange = { if (it.length <= 6 && it.all(Char::isDigit)) confirmPin = it },
                                label = { Text("再次确认密码") },
                                visualTransformation = PasswordVisualTransformation(),
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = recoveryCode,
                                onValueChange = { if (it.length <= 32) recoveryCode = it },
                                label = { Text("备用恢复口令（4-32位，忘密码时重置用）") },
                                placeholder = { Text("例如：家人姓名或纪念日") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            errorMsg?.let {
                                Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                            }
                            Button(
                                onClick = {
                                    when {
                                        !PinSecurityHelper.isValidPinFormat(pin) ->
                                            errorMsg = "请输入 6 位纯数字密码"
                                        pin != confirmPin ->
                                            errorMsg = "两次输入的密码不一致"
                                        !PinSecurityHelper.isValidRecoveryCode(recoveryCode) ->
                                            errorMsg = "请填写 4-32 位备用恢复口令，防止忘记密码"
                                        else -> {
                                            errorMsg = null
                                            onSavePinAndRecovery(pin, recoveryCode)
                                            step = 2
                                        }
                                    }
                                },
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .height(56.dp)
                            ) {
                                Text("下一步：添加首位亲友")
                            }
                        }
                    }
                }

                2 -> {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text("添加首位常用亲友（可选）", style = MaterialTheme.typography.titleLarge)
                            Text(
                                "稍后可在管理后台随时添加更多亲友、拍照或相册上传高清大头像并修改显示称呼。",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedTextField(
                                value = firstDisplayName,
                                onValueChange = { firstDisplayName = it },
                                label = { Text("桌面显示称呼（如：大儿子、闺女）") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = firstWeChatId,
                                onValueChange = { firstWeChatId = it.trim() },
                                label = { Text("微信号（推荐，唯一不变，防改昵称失效）") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = firstWeChatName,
                                onValueChange = { firstWeChatName = it },
                                label = { Text("微信备注名或昵称（可选，来电播报匹配用）") },
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            OutlinedTextField(
                                value = firstPhone,
                                onValueChange = { firstPhone = it },
                                label = { Text("手机号码（用于一键直拨和来电语音播报）") },
                                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Phone),
                                singleLine = true,
                                modifier = Modifier.fillMaxWidth()
                            )
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { step = 1 },
                                    modifier = Modifier.weight(1f).height(54.dp)
                                ) { Text("上一步") }
                                OutlinedButton(
                                    onClick = { step = 3 },
                                    modifier = Modifier.weight(1f).height(54.dp)
                                ) { Text("跳过") }
                                Button(
                                    onClick = {
                                        if (firstDisplayName.isNotBlank()) {
                                            val cleanId = firstWeChatId.trim()
                                            val cleanName = firstWeChatName.trim().ifBlank {
                                                if (cleanId.isBlank()) firstDisplayName.trim() else ""
                                            }
                                            onQuickAddContact(
                                                firstDisplayName.trim(),
                                                cleanId,
                                                cleanName,
                                                firstPhone.trim()
                                            )
                                        }
                                        step = 3
                                    },
                                    modifier = Modifier.weight(1f).height(54.dp)
                                ) { Text("下一步") }
                            }
                        }
                    }
                }

                else -> {
                    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)) {
                        Column(
                            modifier = Modifier.padding(18.dp),
                            verticalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Text("开启核心守护权限", style = MaterialTheme.typography.titleLarge)
                            Text(
                                "以下权限可现在开启，也可进入桌面后在子女后台随时补开（Android 13+ 安装 APK 若无障碍变灰，请先点右上角允许受限制的设置）：",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                            OutlinedButton(
                                onClick = onRequestPhonePermissions,
                                modifier = Modifier.fillMaxWidth()
                            ) { Text("1. 授予拨打电话与来电播报权限") }
                            OutlinedButton(
                                onClick = { RomHelper.openAccessibilitySettings(context) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    when {
                                        guardStatus.accessibilityEnabled -> "2. 无障碍服务（运行中）"
                                        guardStatus.isAccessibilityZombie -> "2. 无障碍服务异常（请重新开关）"
                                        else -> "2. 开启无障碍服务（微信直呼 + 拦广告安装）"
                                    }
                                )
                            }
                            OutlinedButton(
                                onClick = { RomHelper.openNotificationListenerSettings(context) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    if (guardStatus.notificationListenerEnabled) "3. 通知使用权（已开启）"
                                    else "3. 开启通知使用权（微信来电语音播报）"
                                )
                            }
                            OutlinedButton(
                                onClick = { RomHelper.openDefaultHomeSettings(context) },
                                modifier = Modifier.fillMaxWidth()
                            ) {
                                Text(
                                    if (guardStatus.isDefaultHome) "4. 默认主屏幕（已设为清享桌面）"
                                    else "4. 将清享桌面设为默认主屏幕"
                                )
                            }

                            if (bundledTtsStatus.hasBundledAsset || ttsEngineStatus != TtsEngineStatus.READY) {
                                val ttsBusy = bundledTtsWorkState is BundledTtsWorkState.Extracting ||
                                    bundledTtsWorkState is BundledTtsWorkState.Installing
                                val sizeLabel = BundledTtsPolicy.formatMegabytes(bundledTtsStatus.bundledSizeBytes)
                                val ttsBtnText = when (bundledTtsStatus.recommendedAction) {
                                    BundledTtsAction.ALL_READY -> "5. 离线中文语音（已就绪，点此试听）"
                                    BundledTtsAction.NEED_SET_DEFAULT -> "5. 去系统设置将首选语音切为 Sherpa-ONNX"
                                    BundledTtsAction.READY_TO_INSTALL_EXTRACTED -> "5. 离线中文语音（已释放，立即安装）"
                                    BundledTtsAction.NEED_EXTRACT_AND_INSTALL -> "5. 一键释放并安装内置离线中文语音（$sizeLabel）"
                                    BundledTtsAction.STANDARD_EDITION_SYSTEM_OK -> "5. 中文语音引擎（已就绪）"
                                    BundledTtsAction.STANDARD_EDITION_MISSING_TTS -> "5. 去系统设置配置中文语音引擎（可选）"
                                }
                                OutlinedButton(
                                    enabled = !ttsBusy,
                                    onClick = {
                                        when (bundledTtsStatus.recommendedAction) {
                                            BundledTtsAction.ALL_READY -> onReinitializeTtsAndTest()
                                            BundledTtsAction.NEED_SET_DEFAULT,
                                            BundledTtsAction.STANDARD_EDITION_MISSING_TTS ->
                                                RomHelper.openTtsSettings(context)
                                            BundledTtsAction.READY_TO_INSTALL_EXTRACTED,
                                            BundledTtsAction.NEED_EXTRACT_AND_INSTALL ->
                                                onExtractAndInstallBundledTts(false, true)
                                            BundledTtsAction.STANDARD_EDITION_SYSTEM_OK ->
                                                onReinitializeTtsAndTest()
                                        }
                                    },
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(ttsBtnText)
                                }

                                when (val ws = bundledTtsWorkState) {
                                    is BundledTtsWorkState.Extracting -> {
                                        LinearProgressIndicator(
                                            progress = { (ws.percent / 100f).coerceIn(0f, 1f) },
                                            modifier = Modifier.fillMaxWidth()
                                        )
                                        Text(
                                            ws.message,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    is BundledTtsWorkState.Installing -> {
                                        LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
                                        Text(
                                            ws.message,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant
                                        )
                                    }
                                    is BundledTtsWorkState.NeedUnknownSourcesPermission -> {
                                        Text(
                                            "需先授予「允许安装来自此来源的应用」权限，授权返回后点立即安装。",
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                        Row(
                                            modifier = Modifier.fillMaxWidth(),
                                            horizontalArrangement = Arrangement.spacedBy(8.dp)
                                        ) {
                                            OutlinedButton(
                                                onClick = onOpenUnknownSourcesForTts,
                                                modifier = Modifier.weight(1f)
                                            ) { Text("去授权") }
                                            Button(
                                                onClick = { onInstallPreparedTtsApk(false) },
                                                modifier = Modifier.weight(1f)
                                            ) { Text("立即安装") }
                                        }
                                    }
                                    is BundledTtsWorkState.GuidedNonRootStep -> {
                                        Text(
                                            ws.message,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    is BundledTtsWorkState.Completed -> {
                                        Text(
                                            ws.message,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.primary
                                        )
                                    }
                                    is BundledTtsWorkState.Error -> {
                                        Text(
                                            ws.reason,
                                            style = MaterialTheme.typography.bodySmall,
                                            color = MaterialTheme.colorScheme.error
                                        )
                                    }
                                    BundledTtsWorkState.Idle -> Unit
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Row(
                                modifier = Modifier.fillMaxWidth(),
                                horizontalArrangement = Arrangement.spacedBy(10.dp)
                            ) {
                                OutlinedButton(
                                    onClick = { step = 2 },
                                    modifier = Modifier.height(58.dp)
                                ) { Text("上一步") }
                                Button(
                                    onClick = onCompleteSetup,
                                    modifier = Modifier.weight(1f).height(58.dp)
                                ) {
                                    Text("完成装机，进入清享桌面", style = MaterialTheme.typography.titleMedium)
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}
