# 清享桌面 — LunarisAOSP (Android 15/16) 免 Root 一键适老化优化脚本
# 自动校验目标手机是否为 LunarisAOSP，执行前先备份原设置至 scripts/lunaris-original-backup.json
# 支持一键还原：.\scripts\optimize-lunaris-senior.ps1 -Restore

param(
    [string]$AdbPath = "E:\Android\Sdk\platform-tools\adb.exe",
    [string]$PrivateDnsHost = "dns.alidns.com",
    [switch]$EnablePrivateDns,
    [switch]$Restore,
    [switch]$Force
)

$ErrorActionPreference = "Stop"
if (-not (Test-Path $AdbPath)) {
    $cmd = Get-Command adb -ErrorAction SilentlyContinue
    if ($cmd) { $AdbPath = $cmd.Source } else { throw "未找到 adb，请指定 -AdbPath" }
}

$backupFile = Join-Path $PSScriptRoot "lunaris-original-backup.json"

function Get-AdbProp([string]$prop) {
    return (& $AdbPath shell getprop $prop).Trim()
}

function Get-AdbSetting([string]$ns, [string]$key, [string]$fallback) {
    $v = (& $AdbPath shell settings get $ns $key).Trim()
    if ([string]::IsNullOrWhiteSpace($v) -or $v -eq "null") { return $fallback }
    return $v
}

Write-Host "1. 检测已连接的安卓设备..." -ForegroundColor Cyan
& $AdbPath devices

# Strict LunarisAOSP system detection
$lunarisProps = @(
    (Get-AdbProp "ro.lunaris.version"),
    (Get-AdbProp "ro.lunaris.build.version"),
    (Get-AdbProp "ro.lunaris.display.version"),
    (Get-AdbProp "ro.lunaris.maintainer"),
    (Get-AdbProp "ro.lunaris.device"),
    (Get-AdbProp "ro.lunaris.buildtype")
)
$signature = ((Get-AdbProp "ro.build.display.id") + " " + (Get-AdbProp "ro.build.fingerprint") + " " + (Get-AdbProp "ro.modversion")).ToLowerInvariant()
$isLunaris = ($lunarisProps | Where-Object { -not [string]::IsNullOrWhiteSpace($_) }).Count -gt 0 -or $signature.Contains("lunaris")

if (-not $isLunaris -and -not $Force) {
    Write-Host "[跳过] 当前设备未检测到 LunarisAOSP 系统特征（如需强制执行请加 -Force）。" -ForegroundColor Yellow
    exit 1
}

if ($Restore) {
    if (-not (Test-Path $backupFile)) { throw "未找到备份文件: $backupFile" }
    $bk = Get-Content $backupFile -Raw -Encoding UTF8 | ConvertFrom-Json
    Write-Host "`n正在还原 LunarisAOSP 原始设置..." -ForegroundColor Cyan
    & $AdbPath shell settings put system font_scale $bk.fontScale
    & $AdbPath shell settings put secure font_weight_adjustment $bk.fontWeightAdjustment
    & $AdbPath shell settings put secure long_press_timeout $bk.longPressTimeout
    & $AdbPath shell settings put system screen_off_timeout $bk.screenOffTimeout
    & $AdbPath shell settings put system accelerometer_rotation $bk.accelerometerRotation
    & $AdbPath shell settings put global window_animation_scale $bk.windowAnimationScale
    & $AdbPath shell settings put global transition_animation_scale $bk.transitionAnimationScale
    & $AdbPath shell settings put global animator_duration_scale $bk.animatorDurationScale
    & $AdbPath shell settings put system vibrate_when_ringing $bk.vibrateWhenRinging
    if (-not [string]::IsNullOrWhiteSpace($bk.sysuiQsTiles)) {
        & $AdbPath shell settings put secure sysui_qs_tiles $bk.sysuiQsTiles
    } else {
        & $AdbPath shell settings delete secure sysui_qs_tiles
    }
    if ($bk.wasGesturalNav) {
        & $AdbPath shell cmd overlay enable com.android.internal.systemui.navbar.gestural
    }
    & $AdbPath shell settings put global private_dns_mode $bk.privateDnsMode
    if ($bk.privateDnsMode -eq "hostname" -and -not [string]::IsNullOrWhiteSpace($bk.privateDnsSpecifier)) {
        & $AdbPath shell settings put global private_dns_specifier $bk.privateDnsSpecifier
    }
    Write-Host "`n[完成] 已还原 LunarisAOSP 原始系统设置。" -ForegroundColor Green
    exit 0
}

if (-not (Test-Path $backupFile)) {
    Write-Host "`n2. 备份 LunarisAOSP 原始系统参数 -> $backupFile" -ForegroundColor Cyan
    $overlayList = (& $AdbPath shell cmd overlay list android) -join "`n"
    $snapshot = [ordered]@{
        savedAt                  = (Get-Date).ToString("o")
        fontScale                = Get-AdbSetting "system" "font_scale" "1.0"
        fontWeightAdjustment     = Get-AdbSetting "secure" "font_weight_adjustment" "0"
        longPressTimeout         = Get-AdbSetting "secure" "long_press_timeout" "400"
        screenOffTimeout         = Get-AdbSetting "system" "screen_off_timeout" "60000"
        accelerometerRotation    = Get-AdbSetting "system" "accelerometer_rotation" "1"
        windowAnimationScale     = Get-AdbSetting "global" "window_animation_scale" "1.0"
        transitionAnimationScale = Get-AdbSetting "global" "transition_animation_scale" "1.0"
        animatorDurationScale    = Get-AdbSetting "global" "animator_duration_scale" "1.0"
        sysuiQsTiles             = Get-AdbSetting "secure" "sysui_qs_tiles" ""
        wasGesturalNav           = $overlayList.Contains("[x] com.android.internal.systemui.navbar.gestural")
        vibrateWhenRinging       = Get-AdbSetting "system" "vibrate_when_ringing" "1"
        privateDnsMode           = Get-AdbSetting "global" "private_dns_mode" "opportunistic"
        privateDnsSpecifier      = Get-AdbSetting "global" "private_dns_specifier" ""
    }
    $snapshot | ConvertTo-Json -Depth 4 | Set-Content -Path $backupFile -Encoding UTF8
}

Write-Host "`n3. 正在应用 LunarisAOSP 适老化自动优化..." -ForegroundColor Cyan
& $AdbPath shell settings put system font_scale 1.30
& $AdbPath shell settings put secure font_weight_adjustment 300
& $AdbPath shell settings put secure long_press_timeout 1000
& $AdbPath shell settings put system screen_off_timeout 120000
& $AdbPath shell settings put system accelerometer_rotation 0
& $AdbPath shell settings put global window_animation_scale 0.5
& $AdbPath shell settings put global transition_animation_scale 0.5
& $AdbPath shell settings put global animator_duration_scale 0.5
& $AdbPath shell cmd overlay enable com.android.internal.systemui.navbar.threebutton
& $AdbPath shell settings put secure sysui_qs_tiles flashlight
& $AdbPath shell appops set com.qingxiang.launcher ACCESS_RESTRICTED_SETTINGS allow
& $AdbPath shell cmd appops set com.qingxiang.launcher RUN_ANY_IN_BACKGROUND allow
& $AdbPath shell dumpsys deviceidle whitelist +com.qingxiang.launcher
& $AdbPath shell cmd appops set com.tencent.mm RUN_ANY_IN_BACKGROUND allow
& $AdbPath shell dumpsys deviceidle whitelist +com.tencent.mm
& $AdbPath shell cmd notification set_dnd off
& $AdbPath shell settings put system vibrate_when_ringing 1
& $AdbPath shell settings put global captive_portal_mode 1
& $AdbPath shell settings put global captive_portal_http_url http://connect.rom.miui.com/generate_204
& $AdbPath shell settings put global captive_portal_https_url https://connect.rom.miui.com/generate_204
& $AdbPath shell settings put global captive_portal_fallback_url http://connectivitycheck.platform.hicloud.com/generate_204
if ($EnablePrivateDns) {
    & $AdbPath shell settings put global private_dns_mode hostname
    & $AdbPath shell settings put global private_dns_specifier $PrivateDnsHost
}

Write-Host "`n[完成] LunarisAOSP 适老化优化已全部生效！随时可运行 -Restore 一键还原。" -ForegroundColor Green
