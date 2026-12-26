# 本地一键编译与测试脚本（使用 E:\Android\Sdk 与 OpenJDK 17）
# 若项目路径包含中文字符，自动通过临时虚拟盘符（ASCII 路径）执行以避免 Windows JDK 17 Class-Path 编码缺陷
param(
    [ValidateSet("verify", "debug", "release", "releaseAll")]
    [string]$Mode = "verify",
    [ValidateSet("standard", "withTts")]
    [string]$Edition = "standard"
)

$ErrorActionPreference = "Stop"
$jdkDir = Get-ChildItem -Path "C:\Program Files\Microsoft" -Directory -Filter "jdk-17*" -ErrorAction SilentlyContinue | Select-Object -First 1
if (-not $jdkDir) { throw "未找到 Microsoft OpenJDK 17，请先安装 JDK 17" }

$env:JAVA_HOME = $jdkDir.FullName
$env:ANDROID_HOME = "E:\Android\Sdk"
$env:ANDROID_SDK_ROOT = "E:\Android\Sdk"
$env:GRADLE_USER_HOME = "E:\Android\.gradle"
$env:PATH = "$($env:JAVA_HOME)\bin;E:\Android\Sdk\platform-tools;$env:PATH"

$root = Split-Path -Parent $PSScriptRoot
$gradleBin = if (Test-Path "E:\Android\gradle\gradle-8.7\bin\gradle.bat") {
    "E:\Android\gradle\gradle-8.7\bin\gradle.bat"
} else {
    ".\gradlew.bat"
}

$flavorCap = if ($Edition -eq "withTts") { "WithTts" } else { "Standard" }

$mappedDrive = $null
if ($root -match '[^\x00-\x7F]') {
    foreach ($letter in @('Q', 'R', 'S', 'T', 'U', 'V', 'W', 'X', 'Y', 'Z')) {
        if (-not (Test-Path "${letter}:\")) {
            subst "${letter}:" "$root"
            $mappedDrive = "${letter}:"
            break
        }
    }
}

try {
    $workDir = if ($mappedDrive) { "$mappedDrive\" } else { $root }
    Set-Location $workDir
    switch ($Mode) {
        "verify" {
            & $gradleBin "test${flavorCap}DebugUnitTest" "lint${flavorCap}Debug" "assemble${flavorCap}Debug" --console=plain --no-daemon
        }
        "debug" {
            & $gradleBin "assemble${flavorCap}Debug" --console=plain --no-daemon
        }
        "release" {
            & $gradleBin "assemble${flavorCap}Release" --console=plain --no-daemon
        }
        "releaseAll" {
            & $gradleBin testStandardDebugUnitTest lintStandardDebug assembleStandardRelease assembleWithTtsRelease --console=plain --no-daemon
        }
    }
    if ($LASTEXITCODE -ne 0) { exit $LASTEXITCODE }
} finally {
    Set-Location $root
    if ($mappedDrive) {
        subst $mappedDrive /D 2>$null | Out-Null
    }
}
