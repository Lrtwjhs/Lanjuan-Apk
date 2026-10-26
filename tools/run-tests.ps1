# 核心引擎桌面测试：编译纯 Java 部分并在 JVM 上运行，输出报告到 tests\reports
$ErrorActionPreference = "Stop"
$OutputEncoding = [Console]::OutputEncoding = (New-Object Text.UTF8Encoding($false))

$Root = Split-Path -Parent (Split-Path -Parent $MyInvocation.MyCommand.Path)
$OutDir = Join-Path $Root "tests\out"
$ReportDir = Join-Path $Root "tests\reports"
$JavaHome = if ($env:JAVA_HOME) { $env:JAVA_HOME } else { "D:\jdk17" }
$Javac = Join-Path $JavaHome "bin\javac.exe"
$Java = Join-Path $JavaHome "bin\java.exe"

if (!(Test-Path $Javac)) { $Javac = "javac"; $Java = "java" }
if (Test-Path $OutDir) { Remove-Item $OutDir -Recurse -Force }
New-Item -ItemType Directory -Path $OutDir, $ReportDir -Force | Out-Null

$Sources = @(
    Get-ChildItem (Join-Path $Root "src\com\lrtwjhs\lanjuan\core") -Filter *.java | ForEach-Object { $_.FullName }
    Get-ChildItem (Join-Path $Root "src\com\lrtwjhs\lanjuan\util") -Filter *.java | ForEach-Object { $_.FullName }
    (Join-Path $Root "tests\CoreTests.java")
)

& $Javac -encoding UTF-8 -d $OutDir $Sources 2>&1 | ForEach-Object { Write-Host $_ }
if ($LASTEXITCODE -ne 0) { throw "测试编译失败" }

$prev = $ErrorActionPreference
$ErrorActionPreference = "Continue"
$log = & $Java "-Dfile.encoding=UTF-8" -cp $OutDir CoreTests 2>&1 | Out-String
$code = $LASTEXITCODE
$ErrorActionPreference = $prev
Write-Host $log
$stamp = Get-Date -Format "yyyy-MM-dd HH:mm:ss"
$report = Join-Path $ReportDir "core-tests.txt"
[IO.File]::WriteAllText($report, "# 揽卷核心引擎测试报告`n时间：$stamp`n`n$log", (New-Object Text.UTF8Encoding($false)))
Write-Host "报告：$report" -ForegroundColor Green
if ($code -ne 0) { exit 1 }
