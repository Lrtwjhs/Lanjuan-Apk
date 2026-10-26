param([switch]$Deliver)

# 揽卷 APK 构建脚本（原生 Java，aapt2 + javac + d8 + zipalign + apksigner，无需 Gradle）
# 用法：.\build.ps1            仅本地编译校验，产物留在 build\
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
    Write-Host "[0/6] 生成签名密钥 $Keystore" -ForegroundColor Yellow
    & $Keytool -genkeypair -v -keystore $Keystore -alias $KsAlias -keyalg RSA -keysize 2048 -validity 10950 `
        -storepass $KsPass -keypass $KsPass `
        -dname "CN=Lanjuan, OU=Lrtwjhs, O=Yiwei Hangzhi, L=Shanghai, S=Shanghai, C=CN" 2>&1 | Out-Null
    if ($LASTEXITCODE -ne 0) { throw "keytool 生成密钥失败" }
}

# ---------- 清理 ----------
if (Test-Path $BuildDir) { Remove-Item $BuildDir -Recurse -Force }
New-Item -ItemType Directory -Path $GenDir, $ClassDir, $DexDir -Force | Out-Null

Write-Host "版本 $AppVer / versionCode $AppCode" -ForegroundColor Yellow

# ---------- 1. 资源编译 ----------
Write-Host "[1/6] aapt2 compile 资源…" -ForegroundColor Cyan
$ResZip = Join-Path $BuildDir "res.zip"
& $Aapt2 compile --dir $ResDir -o $ResZip
if ($LASTEXITCODE -ne 0) { throw "aapt2 compile 失败" }

# ---------- 2. 资源链接，产出基础 APK 与 R.java ----------
Write-Host "[2/6] aapt2 link…" -ForegroundColor Cyan
$BaseApk = Join-Path $BuildDir "base.apk"
& $Aapt2 link -o $BaseApk -I $PlatformJar --manifest $Manifest --java $GenDir `
    --min-sdk-version 24 --target-sdk-version 34 `
    --version-code $AppCode --version-name "$VerNum" --auto-add-overlay $ResZip
if ($LASTEXITCODE -ne 0) { throw "aapt2 link 失败" }

# ---------- 3. javac 编译 Java 源码 ----------
Write-Host "[3/6] javac 编译…" -ForegroundColor Cyan
$Sources = @(Get-ChildItem -Path $SrcDir, $GenDir -Recurse -Filter *.java | ForEach-Object { $_.FullName })
& $Javac -encoding UTF-8 -source 8 -target 8 -bootclasspath $PlatformJar -classpath $PlatformJar `
    -d $ClassDir $Sources
if ($LASTEXITCODE -ne 0) { throw "javac 编译失败" }

# ---------- 4. dex ----------
Write-Host "[4/6] d8 生成 classes.dex…" -ForegroundColor Cyan
$ClassesJar = Join-Path $BuildDir "classes.jar"
& $JarTool cf $ClassesJar -C $ClassDir .
if ($LASTEXITCODE -ne 0) { throw "打包 classes.jar 失败" }
& $D8 --lib $PlatformJar --min-api 24 --output $DexDir $ClassesJar
if ($LASTEXITCODE -ne 0) { throw "d8 失败" }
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
& $Zipalign -f -p 4 $MergedApk $AlignedApk | Out-Null
if ($LASTEXITCODE -ne 0) { throw "zipalign 失败" }

# ---------- 6. 签名与校验 ----------
Write-Host "[6/6] 签名与校验…" -ForegroundColor Cyan
if ($Deliver) { New-Item -ItemType Directory -Path $OutDir -Force | Out-Null }
if (Test-Path $OutApk) { Remove-Item $OutApk -Force }
& $Apksigner sign --ks $Keystore --ks-key-alias $KsAlias `
    --ks-pass "pass:$KsPass" --key-pass "pass:$KsPass" `
    --out $OutApk $AlignedApk 2>&1 | Out-Null
if ($LASTEXITCODE -ne 0) { throw "apksigner 签名失败" }

$verify = (& $Apksigner verify --verbose $OutApk 2>&1 | Out-String)
if ($verify -notmatch "Verifies") {
    Write-Host $verify
    throw "签名校验失败"
}

$badging = (& $Aapt2 dump badging $OutApk 2>&1 | Out-String)
if ($badging -notmatch "versionCode='$AppCode'") { throw "APK versionCode 未同步" }
if ($badging -notmatch [regex]::Escape("versionName='$VerNum'")) { throw "APK versionName 未同步" }

Write-Host ""
Write-Host "编译校验通过：$OutApk" -ForegroundColor Green
Write-Host ("体积 {0} KB / versionName {1} / versionCode {2}" -f `
    [math]::Round((Get-Item $OutApk).Length / 1KB, 1), $AppVer, $AppCode) -ForegroundColor Green
if ($Deliver) { Write-Host "出品目录：$OutDir" -ForegroundColor Green }
