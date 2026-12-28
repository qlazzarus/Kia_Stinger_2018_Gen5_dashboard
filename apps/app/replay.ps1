# 실제 차량 로그(sig_*.csv)를 앱 코어에 먹여 보는 PC 재생 시험.
# 사용법: powershell -ExecutionPolicy Bypass -File replay.ps1
#         powershell -ExecutionPolicy Bypass -File replay.ps1 -Logs "E:\StingerDash\log","$PSScriptRoot\..\car-logs\log"
param(
    [string[]]$Logs = @('E:\StingerDash\log'),
    [string]$Out = (Join-Path $PSScriptRoot 'out\replay')
)
$jdk = 'C:\Program Files\Microsoft\jdk-21.0.13.103-hotspot\bin'
if (Test-Path $Out) { Remove-Item -Recurse -Force $Out }
New-Item -ItemType Directory -Force $Out | Out-Null
$core = (Get-ChildItem "$PSScriptRoot\src\com\stinger\dashboard\core\*.java").FullName
# powershell -File로 부르면 "a","b"가 "a,b" 한 문자열로 올 수 있어 쉼표/세미콜론으로 다시 나눈다.
$paths = @()
foreach ($x in $Logs) { foreach ($p in ($x -split '[,;]')) { if ($p.Trim().Length -gt 0) { $paths += $p.Trim() } } }
& "$jdk\javac.exe" -encoding UTF-8 -d $Out $core "$PSScriptRoot\test\LogReplay.java"
if ($LASTEXITCODE -ne 0) { exit 1 }
& "$jdk\java.exe" "-Dstdout.encoding=UTF-8" -cp $Out LogReplay @paths
exit $LASTEXITCODE
