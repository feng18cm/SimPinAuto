param(
    [string]$OutName = 'SimPinAuto'
)

$ErrorActionPreference = 'Stop'

$env:JAVA_HOME = 'C:\toolchain\jdk\jdk-17.0.11+9'
$bt   = 'C:\toolchain\bt\android-14'
$jar  = 'C:\toolchain\plat\android-34\android.jar'
$root = 'd:\AI-TRAE\ai\SimPinAuto'
$out  = Join-Path $root 'build'

if (Test-Path $out) { Remove-Item $out -Recurse -Force }
New-Item -ItemType Directory -Path $out | Out-Null
New-Item -ItemType Directory -Path (Join-Path $out 'gen') | Out-Null
New-Item -ItemType Directory -Path (Join-Path $out 'stubobj') | Out-Null
New-Item -ItemType Directory -Path (Join-Path $out 'obj') | Out-Null
New-Item -ItemType Directory -Path (Join-Path $out 'dex') | Out-Null

Write-Output '--- aapt2 compile ---'
& "$bt\aapt2.exe" compile --dir (Join-Path $root 'res') -o (Join-Path $out 'res.zip')
if ($LASTEXITCODE -ne 0) { throw 'aapt2 compile failed' }

Write-Output '--- aapt2 link ---'
& "$bt\aapt2.exe" link -o (Join-Path $out 'base.apk') -I $jar `
    --manifest (Join-Path $root 'AndroidManifest.xml') `
    -R (Join-Path $out 'res.zip') `
    -A (Join-Path $root 'assets') `
    --java (Join-Path $out 'gen') `
    --min-sdk-version 29 --target-sdk-version 35 `
    --version-code 1 --version-name '1.0' `
    --auto-add-overlay
if ($LASTEXITCODE -ne 0) { throw 'aapt2 link failed' }

Write-Output '--- compile xposed api stubs ---'
$stubSources = Get-ChildItem (Join-Path $root 'stubs') -Recurse -Filter *.java | ForEach-Object { $_.FullName }
& "$env:JAVA_HOME\bin\javac.exe" -encoding UTF-8 -source 8 -target 8 -nowarn `
    -bootclasspath $jar -d (Join-Path $out 'stubobj') $stubSources
if ($LASTEXITCODE -ne 0) { throw 'javac stubs failed' }

Write-Output '--- jar stubs (as d8 --lib) ---'
$stubJar = Join-Path $out 'xposed-stub.jar'
& "$env:JAVA_HOME\bin\jar.exe" cf $stubJar -C (Join-Path $out 'stubobj') .
if ($LASTEXITCODE -ne 0) { throw 'jar stubs failed' }

Write-Output '--- javac module ---'
$sources = @()
$sources += (Get-ChildItem (Join-Path $root 'java') -Recurse -Filter *.java | ForEach-Object { $_.FullName })
$sources += (Get-ChildItem (Join-Path $out 'gen') -Recurse -Filter *.java | ForEach-Object { $_.FullName })
$ErrorActionPreference = 'Continue'
& "$env:JAVA_HOME\bin\javac.exe" -encoding UTF-8 -source 8 -target 8 -nowarn `
    -bootclasspath $jar -cp $stubJar -d (Join-Path $out 'obj') $sources
$javacExit = $LASTEXITCODE
$ErrorActionPreference = 'Stop'
if ($javacExit -ne 0) { throw 'javac failed' }

Write-Output '--- d8 (stubs are lib-only, not packed) ---'
$classes = Get-ChildItem (Join-Path $out 'obj') -Recurse -Filter *.class | ForEach-Object { $_.FullName }
& "$bt\d8.bat" --lib $jar --lib $stubJar --min-api 29 --output (Join-Path $out 'dex') $classes
if ($LASTEXITCODE -ne 0) { throw 'd8 failed' }

Write-Output '--- pack classes.dex ---'
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip = [System.IO.Compression.ZipFile]::Open((Join-Path $out 'base.apk'), 'Update')
$existing = $zip.GetEntry('classes.dex')
if ($existing) { $existing.Delete() }
[System.IO.Compression.ZipFileExtensions]::CreateEntryFromFile(
    $zip, (Join-Path $out 'dex\classes.dex'), 'classes.dex', 'Optimal') | Out-Null
$zip.Dispose()

Write-Output '--- zipalign ---'
& "$bt\zipalign.exe" -f 4 (Join-Path $out 'base.apk') (Join-Path $out 'aligned.apk')
if ($LASTEXITCODE -ne 0) { throw 'zipalign failed' }

Write-Output '--- keystore ---'
$ks = 'd:\AI-TRAE\ai\LockWidget\sign.keystore'
if (-not (Test-Path $ks)) { throw "keystore not found: $ks" }

Write-Output '--- apksigner ---'
$final = Join-Path $root "$OutName.apk"
if (Test-Path $final) { Remove-Item $final -Force }
& "$bt\apksigner.bat" sign --ks $ks --ks-pass pass:android --key-pass pass:android `
    --out $final (Join-Path $out 'aligned.apk')
if ($LASTEXITCODE -ne 0) { throw 'apksigner failed' }
& "$bt\apksigner.bat" verify $final
if ($LASTEXITCODE -ne 0) { throw 'apksigner verify failed' }

Write-Output '--- stage KernelSU module ---'
$stage = Join-Path $out 'module'
if (Test-Path $stage) { Remove-Item $stage -Recurse -Force }
New-Item -ItemType Directory -Path $stage | Out-Null
New-Item -ItemType Directory -Path (Join-Path $stage 'system\priv-app\SimPinAuto') | Out-Null

Copy-Item (Join-Path $root 'module\module.prop') (Join-Path $stage 'module.prop') -Force

function Write-Lf([string]$src, [string]$dst) {
    $bytes = [System.IO.File]::ReadAllBytes($src)
    if ($bytes.Length -ge 3 -and $bytes[0] -eq 0xEF -and $bytes[1] -eq 0xBB -and $bytes[2] -eq 0xBF) {
        $bytes = $bytes[3..($bytes.Length - 1)]
    }
    $text = [System.Text.Encoding]::UTF8.GetString($bytes)
    $text = $text -replace "`r`n", "`n"
    [System.IO.File]::WriteAllText($dst, $text, (New-Object System.Text.UTF8Encoding($false)))
}
Write-Lf (Join-Path $root 'module\post-fs-data.sh') (Join-Path $stage 'post-fs-data.sh')
Write-Lf (Join-Path $root 'module\service.sh') (Join-Path $stage 'service.sh')
Write-Lf (Join-Path $root 'module\uninstall.sh') (Join-Path $stage 'uninstall.sh')
Write-Lf (Join-Path $root 'module\pin_set.sh') (Join-Path $stage 'pin_set.sh')

Copy-Item $final (Join-Path $stage 'system\priv-app\SimPinAuto\SimPinAuto.apk') -Force

Write-Output '--- zip KernelSU module ---'
$zipOut = Join-Path $root "$OutName-KSU.zip"
if (Test-Path $zipOut) { Remove-Item $zipOut -Force }
$fs = [System.IO.File]::Open($zipOut, [System.IO.FileMode]::Create)
$za = New-Object System.IO.Compression.ZipArchive($fs, [System.IO.Compression.ZipArchiveMode]::Create)
function Add-ZipEntry($archive, [string]$file, [string]$entryName) {
    $entry = $archive.CreateEntry($entryName, [System.IO.Compression.CompressionLevel]::Optimal)
    $stream = $entry.Open()
    $bytes = [System.IO.File]::ReadAllBytes($file)
    $stream.Write($bytes, 0, $bytes.Length)
    $stream.Close()
}
Add-ZipEntry $za (Join-Path $stage 'module.prop') 'module.prop'
Add-ZipEntry $za (Join-Path $stage 'post-fs-data.sh') 'post-fs-data.sh'
Add-ZipEntry $za (Join-Path $stage 'service.sh') 'service.sh'
Add-ZipEntry $za (Join-Path $stage 'uninstall.sh') 'uninstall.sh'
Add-ZipEntry $za (Join-Path $stage 'pin_set.sh') 'pin_set.sh'
Add-ZipEntry $za (Join-Path $stage 'system\priv-app\SimPinAuto\SimPinAuto.apk') 'system/priv-app/SimPinAuto/SimPinAuto.apk'
$za.Dispose()
$fs.Close()

Get-Item $final, $zipOut | Select-Object Name, @{n='KB'; e={[math]::Round($_.Length / 1KB, 1)}} | Format-Table -AutoSize
Write-Output 'BUILD OK'
