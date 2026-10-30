# 桌面测试：① 核心引擎（纯 JVM）② 回收站数据层（shim 直测真 Trash/StorageRoots）。
# 报告输出到 tests\reports，任何一段失败整体退出码非 0。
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
$stamp = Get-Date -Format "yyyy-MM-dd HH:mm:ss"

# ---------- 第一段：核心引擎 ----------
$Sources = @(
    Get-ChildItem (Join-Path $Root "src\com\lrtwjhs\lanjuan\core") -Filter *.java | ForEach-Object { $_.FullName }
    Get-ChildItem (Join-Path $Root "src\com\lrtwjhs\lanjuan\util") -Filter *.java | ForEach-Object { $_.FullName }
    (Join-Path $Root "tests\CoreTests.java")
)

& $Javac -encoding UTF-8 -d $OutDir $Sources 2>&1 | ForEach-Object { Write-Host $_ }
if ($LASTEXITCODE -ne 0) { throw "核心测试编译失败" }

$prev = $ErrorActionPreference
$ErrorActionPreference = "Continue"
$log = & $Java "-Dfile.encoding=UTF-8" "-Dstdout.encoding=UTF-8" -cp $OutDir CoreTests 2>&1 | Out-String
$code = $LASTEXITCODE
Write-Host $log
$report = Join-Path $ReportDir "core-tests.txt"
[IO.File]::WriteAllText($report, "# 揽卷核心引擎测试报告`n时间：$stamp`n`n$log", (New-Object Text.UTF8Encoding($false)))
Write-Host "报告：$report" -ForegroundColor Green

# ---------- 第二段：回收站数据层（tests/shim 假 Android 层 + 真 Trash/StorageRoots） ----------
$TrashOut = Join-Path $OutDir "trash"
New-Item -ItemType Directory -Path $TrashOut -Force | Out-Null
$ShimSources = Get-ChildItem (Join-Path $Root "tests\shim") -Recurse -Filter *.java | ForEach-Object { $_.FullName }

& $Javac -encoding UTF-8 -d $TrashOut $ShimSources 2>&1 | ForEach-Object { Write-Host $_ }
if ($LASTEXITCODE -ne 0) { throw "shim 编译失败" }

# 真源码只放 Trash 与 StorageRoots：其依赖（FileOps/Ui/IndexStore/android.*）全部由 shim 供给，
# classpath 里没有 src，不会误编到真 Ui/真 FileOps
& $Javac -encoding UTF-8 -cp $TrashOut -d $TrashOut `
    (Join-Path $Root "src\com\lrtwjhs\lanjuan\ui\Trash.java") `
    (Join-Path $Root "src\com\lrtwjhs\lanjuan\core\RestorePlan.java") `
    (Join-Path $Root "src\com\lrtwjhs\lanjuan\data\StorageRoots.java") `
    (Join-Path $Root "tests\TrashTests.java") 2>&1 | ForEach-Object { Write-Host $_ }
if ($LASTEXITCODE -ne 0) { throw "回收站测试编译失败" }

$trashLog = & $Java "-Dfile.encoding=UTF-8" "-Dstdout.encoding=UTF-8" -cp $TrashOut com.lrtwjhs.lanjuan.ui.TrashTests 2>&1 | Out-String
$trashCode = $LASTEXITCODE
$ErrorActionPreference = $prev
Write-Host $trashLog
$trashReport = Join-Path $ReportDir "trash-tests.txt"
[IO.File]::WriteAllText($trashReport, "# 揽卷回收站数据层测试报告`n时间：$stamp`n`n$trashLog", (New-Object Text.UTF8Encoding($false)))
Write-Host "报告：$trashReport" -ForegroundColor Green

if ($code -ne 0 -or $trashCode -ne 0) { exit 1 }
