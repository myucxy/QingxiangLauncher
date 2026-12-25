package com.qingxiang.launcher.ui.admin

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import com.qingxiang.launcher.data.prefs.PinSecurityHelper
import com.qingxiang.launcher.data.prefs.PinVerifyResult

@Composable
fun PinLockDialog(
    onDismiss: () -> Unit,
    onVerifyPin: (pin: String, onResult: (PinVerifyResult) -> Unit) -> Unit,
    onResetPinWithRecovery: (recovery: String, newPin: String, onResult: (Boolean) -> Unit) -> Unit
) {
    var pinInput by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<String?>(null) }
    var recoveryMode by remember { mutableStateOf(false) }
    var recoveryInput by remember { mutableStateOf("") }
    var newPinInput by remember { mutableStateOf("") }
    var isVerifying by remember { mutableStateOf(false) }

    AlertDialog(
        onDismissRequest = { if (!isVerifying) onDismiss() },
        shape = RoundedCornerShape(22.dp),
        title = {
            Text(
                text = if (recoveryMode) "使用恢复口令重置密码" else "进入子女管理后台",
                style = MaterialTheme.typography.titleLarge
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                if (!recoveryMode) {
                    Text(
                        text = "请输入 6 位数字管理密码",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    OutlinedTextField(
                        value = pinInput,
                        onValueChange = {
                            if (it.length <= 6 && it.all(Char::isDigit)) {
                                pinInput = it
                                errorText = null
                            }
                        },
                        enabled = !isVerifying,
                        label = { Text("6 位 PIN 码") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(
                        enabled = !isVerifying,
                        onClick = {
                            recoveryMode = true
                            errorText = null
                        }
                    ) {
                        Text("忘记密码？使用备用恢复口令重置")
                    }
                } else {
                    OutlinedTextField(
                        value = recoveryInput,
                        onValueChange = {
                            recoveryInput = it
                            errorText = null
                        },
                        enabled = !isVerifying,
                        label = { Text("备用恢复口令") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    OutlinedTextField(
                        value = newPinInput,
                        onValueChange = {
                            if (it.length <= 6 && it.all(Char::isDigit)) {
                                newPinInput = it
                                errorText = null
                            }
                        },
                        enabled = !isVerifying,
                        label = { Text("设置新 6 位数字密码") },
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.NumberPassword),
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    TextButton(
                        enabled = !isVerifying,
                        onClick = {
                            recoveryMode = false
                            errorText = null
                        }
                    ) {
                        Text("返回密码登录")
                    }
                }
                errorText?.let {
                    Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
                }
            }
        },
        confirmButton = {
            Button(
                enabled = !isVerifying,
                onClick = {
                    if (!recoveryMode) {
                        if (!PinSecurityHelper.isValidPinFormat(pinInput)) {
                            errorText = "请输入完整的 6 位数字密码"
                            return@Button
                        }
                        isVerifying = true
                        onVerifyPin(pinInput) { result ->
                            isVerifying = false
                            when (result) {
                                PinVerifyResult.Success -> Unit
                                is PinVerifyResult.WrongPin -> {
                                    errorText = "密码错误，还可重试 ${result.remainingAttemptsBeforeLockout} 次"
                                    pinInput = ""
                                }
                                is PinVerifyResult.LockedOut -> {
                                    errorText = "输入错误次数过多，请 ${result.remainingSeconds} 秒后再试或使用恢复口令"
                                    pinInput = ""
                                }
                            }
                        }
                    } else {
                        if (!PinSecurityHelper.isValidPinFormat(newPinInput)) {
                            errorText = "新密码必须为 6 位数字"
                            return@Button
                        }
                        isVerifying = true
                        onResetPinWithRecovery(recoveryInput, newPinInput) { ok ->
                            isVerifying = false
                            if (!ok) {
                                errorText = "恢复口令不正确"
                            }
                        }
                    }
                }
            ) {
                Text(
                    when {
                        isVerifying -> "验证中..."
                        recoveryMode -> "重置并进入"
                        else -> "确认进入"
                    }
                )
            }
        },
        dismissButton = {
            OutlinedButton(enabled = !isVerifying, onClick = onDismiss) {
                Text("取消")
            }
        }
    )
}
