# 앱의 실제 소스를 PC에서 돌려 화면 그림과 동작을 시험한다. 그림은 -shots 폴더에 남는다.
param([string]$shots = (Join-Path $PSScriptRoot 'out\pc'))
$jdk = 'C:\Program Files\Microsoft\jdk-21.0.13.103-hotspot\bin'
$fonts = Join-Path (Split-Path (Split-Path $PSScriptRoot)) 'android-tools\head-unit-fonts'
if (Test-Path $shots) { Remove-Item $shots -Recurse -Force }
New-Item -ItemType Directory -Force "$shots\classes" | Out-Null
$src = (Get-ChildItem "$PSScriptRoot\src", "$PSScriptRoot\pc", "$PSScriptRoot\fake" -Recurse -Filter *.java).FullName
& "$jdk\javac.exe" -encoding UTF-8 -nowarn -d "$shots\classes" $src
if ($LASTEXITCODE -ne 0) { exit 1 }
& "$jdk\java.exe" "-Dstdout.encoding=UTF-8" "-Djava.awt.headless=true" "-Dfonts=$fonts" -cp "$shots\classes" com.stinger.dashboard.PcTest $shots "$shots\files"
exit $LASTEXITCODE