param(
    [string]$StockLgk = ".\upgrade.lgk",
    [string]$StockVer = ".\Stinger_Navigation.ver",
    [string]$OutDir = ".\Stinger_SD_build",
    [string]$ChangeBootPart = "",
    [string]$Hook = "",
    [switch]$Force
)

$ErrorActionPreference = "Stop"
if (-not $ChangeBootPart) { $ChangeBootPart = Join-Path $PSScriptRoot "changebootpart.sh" }
if (-not $Hook) { $Hook = Join-Path $PSScriptRoot "stinger_hook_v2.sh" }

Write-Host "=== Stinger 2018 Gen5 ROM builder (CK.KOR.SOP.061.250114.STD_M) ==="
Write-Host ("stock upgrade.lgk : " + (Resolve-Path $StockLgk -ErrorAction SilentlyContinue))
Write-Host ("stock .ver        : " + (Resolve-Path $StockVer -ErrorAction SilentlyContinue))
Write-Host ("output dir        : " + $OutDir)

Add-Type -Path (Join-Path $PSScriptRoot "RomBuilder.cs")

$stockLgkFull = (Resolve-Path $StockLgk).Path
$stockVerFull = (Resolve-Path $StockVer).Path
$outFull = [System.IO.Path]::GetFullPath($OutDir)
$cbpFull = (Resolve-Path $ChangeBootPart).Path
$hookFull = (Resolve-Path $Hook).Path

$info = [StingerRomBuilder]::Build($stockLgkFull, $stockVerFull, $outFull, $cbpFull, $hookFull, [bool]$Force)

Write-Host ""
Write-Host "=== BUILD OK ==="
$info
Write-Host ""
Write-Host ("Outputs: " + $outFull)
Write-Host "  upgrade.lgk"
Write-Host "  Stinger_Navigation.ver"
Write-Host "  stinger_hook.sh"
Write-Host "  BUILD_INFO.txt"
Write-Host ""
Write-Host "SD card root (= /storage/sdcard1) layout:"
Write-Host "  upgrade.lgk / Stinger_Navigation.ver  (replace stock files at SD root)"
Write-Host "  stinger_hook.sh                        (copy to SD root)"
Write-Host "  dashboard.apk                          (copy to SD root; installed by hook v2)"
Write-Host "  ADB_ON                                 (optional empty file for USB ADB)"
Write-Host ""
Write-Host "Warning: keep the stock upgrade.lgk and .ver for recovery. Do not power off during update."
