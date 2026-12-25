# 清享桌面 — 一键 ADB 装机辅助脚本（支持 Android 15/16 LunarisAOSP 受限制设置解锁 + Device Owner 激活）
# 使用前注意事项：
# 1. 手机开启【开发者选项】与【USB 调试】（小米还需开启“USB 调试（安全设置）”）
# 2. 若需激活 Device Owner：先在手机【设置 -> 账号】临时退出所有系统/Google账号，激活后再登录
# 3. 确认已安装 清享桌面 APK

param(
    [string]$AdbPath = "E:\Android\Sdk\platform-tools\adb.exe",
    [switch]$OnlyUnlockRestrictedSettings
)

if (-not (Test-Path $AdbPath)) {
    $cmd = Get-Command adb -ErrorAction SilentlyContinue
    if ($cmd) { $AdbPath = $cmd.Source } else { throw "未找到 adb，请指定 -AdbPath" }
}

Write-Host "1. 检测已连接的安卓设备..." -ForegroundColor Cyan
& $AdbPath devices

Write-Host "`n2. 解锁 Android 13-16 受限制设置与后台运行权限（适配 LunarisAOSP）..." -ForegroundColor Cyan
& $AdbPath shell appops set com.qingxiang.launcher ACCESS_RESTRICTED_SETTINGS allow
& $AdbPath shell cmd appops set com.qingxiang.launcher RUN_ANY_IN_BACKGROUND allow
& $AdbPath shell dumpsys deviceidle whitelist +com.qingxiang.launcher

if ($OnlyUnlockRestrictedSettings) {
    Write-Host "`n[完成] 已放行受限制设置与电池白名单，现在可在手机直接开启无障碍和通知使用权。" -ForegroundColor Green
    exit 0
}

Write-Host "`n3. 正在激活 清享桌面 为 Device Owner..." -ForegroundColor Cyan
& $AdbPath shell dpm set-device-owner com.qingxiang.launcher/.core.guard.dpc.QingxiangDeviceAdminReceiver

if ($LASTEXITCODE -eq 0) {
    Write-Host "`n[成功] Device Owner 已激活！现在可在清享桌面子女后台开启底层防安装锁死。" -ForegroundColor Green
} else {
    Write-Host "`n[提示] Device Owner 激活未成功（常见原因：尚未退出 Google/系统账号，或存在分身/工作资料）；受限制设置已先解锁。" -ForegroundColor Yellow
}
