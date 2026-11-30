<#
.SYNOPSIS
  构建「release 优化 + debug 签名」的测试 APK。

.DESCRIPTION
  为什么需要它：debug APK 没跑 R8、带调试钩子，Compose 在 debug 下明显更卡；
  release 才是用户能感知的流畅度。

  注意：这里用的是本机 ~/.android/debug.keystore（公共调试密钥），
  **只能自测，绝不能分发**。正式发布要用自己的 release keystore 走 CI/手动签名。
#>
param(
    [string]$OutDir = "build/test-apk"
)

$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
Set-Location $root

# 从 local.properties 读 SDK 位置（仓库里不写死路径）
$sdk = $null
$localProps = Join-Path $root "local.properties"
if (Test-Path $localProps) {
    $line = Get-Content $localProps -Encoding UTF8 | Where-Object { $_ -match '^sdk\.dir=' } | Select-Object -First 1
    if ($line) { $sdk = ($line -replace '^sdk\.dir=', '').Trim() }
}
if (-not $sdk -or -not (Test-Path $sdk)) { throw "找不到 Android SDK：请先配好 local.properties 的 sdk.dir" }

$buildTools = Get-ChildItem (Join-Path $sdk "build-tools") -Directory | Sort-Object Name -Descending | Select-Object -First 1
if (-not $buildTools) { throw "找不到 build-tools（需要 apksigner/zipalign）" }
$zipalign = Join-Path $buildTools.FullName "zipalign.exe"
$apksigner = Join-Path $buildTools.FullName "apksigner.bat"

$keystore = Join-Path $env:USERPROFILE ".android\debug.keystore"
if (-not (Test-Path $keystore)) { throw "找不到调试密钥 $keystore（先用 Android Studio 构建一次 debug 包）" }

Write-Host "==> gradlew :app:assembleRelease"
& .\gradlew.bat :app:assembleRelease --console=plain
if ($LASTEXITCODE -ne 0) { throw "assembleRelease 失败" }

$unsigned = Join-Path $root "app\build\outputs\apk\release\app-release-unsigned.apk"
if (-not (Test-Path $unsigned)) { throw "没有产出 $unsigned" }

New-Item -ItemType Directory -Force -Path (Join-Path $root $OutDir) | Out-Null
$stamp = Get-Date -Format "yyyyMMdd-HHmm"
$aligned = Join-Path $root "$OutDir\app-release-aligned-$stamp.apk"
$signed = Join-Path $root "$OutDir\StardustFlashLink-Mobile-release-test-$stamp.apk"

Write-Host "==> zipalign"
& $zipalign -p -f 4 $unsigned $aligned
if ($LASTEXITCODE -ne 0) { throw "zipalign 失败" }

Write-Host "==> apksigner（debug 密钥，仅自测）"
& $apksigner sign --ks $keystore --ks-pass pass:android --key-pass pass:android --ks-key-alias androiddebugkey --out $signed $aligned
if ($LASTEXITCODE -ne 0) { throw "apksigner 失败" }
Remove-Item $aligned -Force

& $apksigner verify --print-certs $signed | Select-Object -First 3
Write-Host ""
Write-Host "测试包：$signed"