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
    # 内部目录常量的单一来源，以及只依赖 core 的目录浏览（用它验证「内部目录不进列表」）。
    # LocalBrowser.parent 的签名带 StorageRoots.Root，故一并编进来，只需 android.* 这层桩。
    Get-ChildItem (Join-Path $Root "tests\shim\android") -Recurse -Filter *.java | ForEach-Object { $_.FullName }
    (Join-Path $Root "src\com\lrtwjhs\lanjuan\data\AppDirs.java")
    (Join-Path $Root "src\com\lrtwjhs\lanjuan\data\StorageRoots.java")
    (Join-Path $Root "src\com\lrtwjhs\lanjuan\data\LocalBrowser.java")
    (Join-Path $Root "tests\CoreTests.java")
    # 边界角度：Unicode 折叠/高亮映射、回溯护栏、相对时间时区、监听深度白名单
    (Join-Path $Root "tests\EdgeCaseTests.java")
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

# ---------- 第一段补充：边界角度（与核心同一份 classpath，独立进程便于定位） ----------
$edgeLog = & $Java "-Dfile.encoding=UTF-8" "-Dstdout.encoding=UTF-8" -cp $OutDir EdgeCaseTests 2>&1 | Out-String
$edgeCode = $LASTEXITCODE
Write-Host $edgeLog
$edgeReport = Join-Path $ReportDir "edge-tests.txt"
[IO.File]::WriteAllText($edgeReport, "# 揽卷边界角度测试报告`n时间：$stamp`n`n$edgeLog", (New-Object Text.UTF8Encoding($false)))
Write-Host "报告：$edgeReport" -ForegroundColor Green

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
    (Join-Path $Root "src\com\lrtwjhs\lanjuan\core\NameLimit.java") `
    (Join-Path $Root "src\com\lrtwjhs\lanjuan\core\SafeRename.java") `
    (Join-Path $Root "src\com\lrtwjhs\lanjuan\core\TransferPlan.java") `
    (Join-Path $Root "src\com\lrtwjhs\lanjuan\core\Tx.java") `
    (Join-Path $Root "src\com\lrtwjhs\lanjuan\data\AppDirs.java") `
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

# ---------- 第三段：新建名递增 + 选目录校验表（真 FileOps / 真 DirPicker，纯逻辑跑在 JVM 上） ----------
# 这一段要编真 FileOps 与 DirPicker，它们引用 R，所以依赖 build.ps1 生成的 build\gen；
# 没生成过就跳过并提示，不把整轮测试判失败
$AndroidHome2 = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } else { "D:\android-sdk" }
$AndroidJar = Join-Path $AndroidHome2 "platforms\android-34\android.jar"
$GenDir = Join-Path $Root "build\gen"
$nameCode = 0
if ((Test-Path $GenDir) -and (Test-Path $AndroidJar)) {
    $NameOut = Join-Path $OutDir "nextname"
    New-Item -ItemType Directory -Path $NameOut -Force | Out-Null
    # javac 的「过时 API」提示走 stderr，Stop 策略会把它当致命错误，这一段自己降级
    $prev3 = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    & $Javac -encoding UTF-8 -nowarn -classpath $AndroidJar `
        -sourcepath "$(Join-Path $Root 'src');$GenDir" -d $NameOut `
        (Join-Path $Root "tests\NextNameTests.java") 2>&1 | ForEach-Object { Write-Host $_ }
    $compileCode = $LASTEXITCODE
    if ($compileCode -ne 0) { $ErrorActionPreference = $prev3; throw "新建名测试编译失败" }
    $nameLog = & $Java "-Dfile.encoding=UTF-8" "-Dstdout.encoding=UTF-8" "-cp" "$NameOut;$AndroidJar" com.lrtwjhs.lanjuan.ui.NextNameTests 2>&1 | Out-String
    $nameCode = $LASTEXITCODE
    $ErrorActionPreference = $prev3
    Write-Host $nameLog
    $nameReport = Join-Path $ReportDir "nextname-tests.txt"
    [IO.File]::WriteAllText($nameReport, "# 揽卷新建名与选目录校验测试报告`n时间：$stamp`n`n$nameLog", (New-Object Text.UTF8Encoding($false)))
    Write-Host "报告：$nameReport" -ForegroundColor Green
} else {
    Write-Host "跳过第三段：先运行 build.ps1 生成 build\gen\R.java" -ForegroundColor Yellow
}

if ($code -ne 0 -or $edgeCode -ne 0 -or $trashCode -ne 0 -or $nameCode -ne 0) { exit 1 }
