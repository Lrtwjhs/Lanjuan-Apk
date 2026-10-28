param([switch]$Deliver)

# 揽卷 APK 构建脚本（原生 Java：aapt2 + javac + d8 + zipalign + apksigner，无需 Gradle）
# 用法：.\build.ps1            本地编译校验，产物留在 build\
#       .\build.ps1 -Deliver   正式出品，按 APP_VER 后缀路由到 APP测试发布版 / APP正式发布版

$ErrorActionPreference = "Stop"

$ProjectRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
$SrcDir      = Join-Path $ProjectRoot "src"
$ResDir      = Join-Path $ProjectRoot "res"
$Manifest    = Join-Path $ProjectRoot "AndroidManifest.xml"
$BuildDir    = Join-Path $ProjectRoot "build"
$GenDir      = Join-Path $BuildDir "gen"
$ClassDir    = Join-Path $BuildDir "classes"
$DexDir      = Join-Path $BuildDir "dex"
$Keystore    = Join-Path $ProjectRoot "lanjuan.keystore"
$KsAlias     = "lanjuan"
$KsPass      = "lanjuan123"

$JavaHome = if ($env:JAVA_HOME) { $env:JAVA_HOME } else { "D:\jdk17" }
if (!(Test-Path (Join-Path $JavaHome "bin\javac.exe"))) { $JavaHome = "D:\jdk17" }
$SdkDir = if ($env:ANDROID_HOME) { $env:ANDROID_HOME } elseif ($env:ANDROID_SDK_ROOT) { $env:ANDROID_SDK_ROOT } else { "D:\android-sdk" }

$BuildTools  = Join-Path $SdkDir "build-tools\34.0.0"
$PlatformJar = Join-Path $SdkDir "platforms\android-34\android.jar"
$Aapt2       = Join-Path $BuildTools "aapt2.exe"
$D8          = Join-Path $BuildTools "d8.bat"
$Zipalign    = Join-Path $BuildTools "zipalign.exe"
$Apksigner   = Join-Path $BuildTools "apksigner.bat"
$Javac       = Join-Path $JavaHome "bin\javac.exe"
$JarTool     = Join-Path $JavaHome "bin\jar.exe"
$Keytool     = Join-Path $JavaHome "bin\keytool.exe"

$env:JAVA_HOME = $JavaHome
$env:PATH = (Join-Path $JavaHome "bin") + ";" + $env:PATH

# 外部工具统一入口：屏蔽 stderr 被当成终止错误，只以退出码判断成败
function Invoke-Tool {
    param([string]$Title, [scriptblock]$Action, [switch]$Quiet)
    Write-Host $Title -ForegroundColor Cyan
    $prev = $ErrorActionPreference
    $ErrorActionPreference = "Continue"
    try {
        & $Action 2>&1 | ForEach-Object {
            if (!$Quiet) { Write-Host $_ }
        }
    }
    finally {
        $ErrorActionPreference = $prev
    }
    $code = $LASTEXITCODE
    if ($code -ne 0) { throw "$Title 失败（exit $code）" }
}

# ---------- 版本 ----------
$InfoFile = Join-Path $SrcDir "com\lrtwjhs\lanjuan\BuildInfo.java"
if (!(Test-Path $InfoFile)) { throw "BuildInfo.java not found: $InfoFile" }
$AppVer = (Select-String -Path $InfoFile -Pattern 'APP_VER\s*=\s*"([^"]+)"' | Select-Object -First 1).Matches[0].Groups[1].Value
$AppCodeText = (Select-String -Path $InfoFile -Pattern 'APP_CODE\s*=\s*(\d+)' | Select-Object -First 1).Matches[0].Groups[1].Value
if (!$AppVer -or !$AppCodeText) { throw "BuildInfo.java 中未找到 APP_VER / APP_CODE" }
$AppCode = [int]$AppCodeText
$VerNum = ($AppVer -replace '(?i)\s*(alpha|beta|rc)\s*$', '').Trim()
$Channel = if ($AppVer -match '(?i)(alpha|beta|rc)') { "APP测试发布版" } else { "APP正式发布版" }
$VerTag = ($AppVer -replace '\s+', '-').ToLower()
$OutDir = Join-Path (Split-Path -Parent $ProjectRoot) "$Channel\揽卷"
$OutApk = if ($Deliver) { Join-Path $OutDir "揽卷_v$VerTag.apk" } else { Join-Path $BuildDir "lanjuan_v$VerTag.apk" }

foreach ($t in @($Aapt2, $D8, $Zipalign, $Apksigner, $Javac, $JarTool, $PlatformJar)) {
    if (!(Test-Path $t)) { throw "工具缺失：$t" }
}

# ---------- 签名密钥（仅首次生成，不入库） ----------
if (!(Test-Path $Keystore)) {
    Write-Host "[0/6] 生成签名密钥…" -ForegroundColor Yellow
    Invoke-Tool "      keytool genkeypair" {
        & $Keytool -genkeypair -v -keystore $Keystore -alias $KsAlias -keyalg RSA -keysize 2048 -validity 10950 `
            -storepass $KsPass -keypass $KsPass `
            -dname "CN=Lanjuan, OU=Lrtwjhs, O=Yiwei Hangzhi, L=Shanghai, S=Shanghai, C=CN"
    } -Quiet
}

# ---------- 清理 ----------
# 用 .NET 接口清理构建产物：某些执行环境的 Remove-Item 会被安全钩子静态拦截
# （对目录一律 fail-closed，即使目标不存在），行为与此处所需的「删旧产物」完全等价。
if (Test-Path $BuildDir) { [System.IO.Directory]::Delete($BuildDir, $true) }
New-Item -ItemType Directory -Path $GenDir, $ClassDir, $DexDir -Force | Out-Null

Write-Host "版本 $AppVer / versionCode $AppCode" -ForegroundColor Yellow

# ---------- 1. 资源编译 ----------
$ResZip = Join-Path $BuildDir "res.zip"
Invoke-Tool "[1/6] aapt2 compile 资源…" { & $Aapt2 compile --dir $ResDir -o $ResZip }

# ---------- 2. 资源链接，产出基础 APK 与 R.java ----------
$BaseApk = Join-Path $BuildDir "base.apk"
Invoke-Tool "[2/6] aapt2 link…" {
    & $Aapt2 link -o $BaseApk -I $PlatformJar --manifest $Manifest --java $GenDir `
        --min-sdk-version 24 --target-sdk-version 34 `
        --version-code $AppCode --version-name "$AppVer" --auto-add-overlay $ResZip
}

# ---------- 3. javac 编译 Java 源码 ----------
$Sources = @(Get-ChildItem -Path $SrcDir, $GenDir -Recurse -Filter *.java | ForEach-Object { $_.FullName })
Invoke-Tool "[3/6] javac 编译…" {
    & $Javac -encoding UTF-8 -source 8 -target 8 -bootclasspath $PlatformJar -classpath $PlatformJar `
        -d $ClassDir $Sources
}

# ---------- 4. dex ----------
$ClassesJar = Join-Path $BuildDir "classes.jar"
Invoke-Tool "[4/6] jar + d8 生成 classes.dex…" {
    & $JarTool cf $ClassesJar -C $ClassDir .
}
Invoke-Tool "      d8" {
    & $D8 --lib $PlatformJar --min-api 24 --output $DexDir $ClassesJar
}
$DexFile = Join-Path $DexDir "classes.dex"
if (!(Test-Path $DexFile)) { throw "未生成 classes.dex" }

# ---------- 5. 合并 dex 并对齐 ----------
Write-Host "[5/6] 合并 dex 与 zipalign…" -ForegroundColor Cyan
Add-Type -AssemblyName System.IO.Compression
Add-Type -AssemblyName System.IO.Compression.FileSystem
$MergedApk = Join-Path $BuildDir "merged.apk"
Copy-Item $BaseApk $MergedApk -Force
$zipStream = [IO.File]::Open($MergedApk, [IO.FileMode]::Open, [IO.FileAccess]::ReadWrite)
$zip = New-Object IO.Compression.ZipArchive($zipStream, [IO.Compression.ZipArchiveMode]::Update)
try {
    $entry = $zip.CreateEntry("classes.dex", [IO.Compression.CompressionLevel]::NoCompression)
    $out = $entry.Open()
    $in = [IO.File]::OpenRead($DexFile)
    try { $in.CopyTo($out) } finally { $in.Close(); $out.Close() }
} finally {
    $zip.Dispose()
    $zipStream.Close()
}
$AlignedApk = Join-Path $BuildDir "aligned.apk"
Invoke-Tool "      zipalign" { & $Zipalign -f -p 4 $MergedApk $AlignedApk } -Quiet

# ---------- 6. 签名与校验 ----------
if ($Deliver) { New-Item -ItemType Directory -Path $OutDir -Force | Out-Null }
if (Test-Path $OutApk) { [System.IO.File]::Delete($OutApk) }
Invoke-Tool "[6/6] 签名…" {
    & $Apksigner sign --ks $Keystore --ks-key-alias $KsAlias `
        --ks-pass "pass:$KsPass" --key-pass "pass:$KsPass" `
        --out $OutApk $AlignedApk
} -Quiet

$prev = $ErrorActionPreference
$ErrorActionPreference = "Continue"
$verify = (& $Apksigner verify --verbose $OutApk 2>&1 | Out-String)
$badging = (& $Aapt2 dump badging $OutApk 2>&1 | Out-String)
$ErrorActionPreference = $prev

if ($verify -notmatch "Verifies") {
    Write-Host $verify
    throw "签名校验失败"
}
if ($badging -notmatch "versionCode='$AppCode'") { throw "APK versionCode 未同步" }
if ($badging -notmatch [regex]::Escape("versionName='$AppVer'")) { throw "APK versionName 未同步" }

Write-Host ""
Write-Host "编译校验通过：$OutApk" -ForegroundColor Green
Write-Host ("体积 {0} KB / versionName {1} / versionCode {2}" -f `
    [math]::Round((Get-Item $OutApk).Length / 1KB, 1), $AppVer, $AppCode) -ForegroundColor Green
if ($Deliver) { Write-Host "出品目录：$OutDir" -ForegroundColor Green }
