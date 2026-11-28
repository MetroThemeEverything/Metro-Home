param(
    [string]$Toolchain,
    [string]$SigningKey,
    [string]$KeyAlias = 'metro',
    [string]$StorePasswordEnv = 'METRO_STORE_PASSWORD',
    [string]$Bundletool,
    [switch]$Unsigned
)
$ErrorActionPreference = 'Stop'
function Run([string]$Executable,[string[]]$Arguments) {
    & $Executable @Arguments
    if ($LASTEXITCODE -ne 0) { throw "Build tool failed: $Executable ($LASTEXITCODE)" }
}
if ($Toolchain) {
    $Toolchain = (Resolve-Path $Toolchain).Path
    $jdk = (Get-ChildItem (Join-Path $Toolchain 'jdk') -Directory | Select-Object -First 1).FullName
    $tools = (Get-ChildItem (Join-Path $Toolchain 'build-tools') -Directory | Select-Object -First 1).FullName
    $androidJar = Join-Path $Toolchain 'platform\android-35\android.jar'
} else {
    $jdk = $env:JAVA_HOME
    $sdk = if ($env:ANDROID_SDK_ROOT) { $env:ANDROID_SDK_ROOT } else { $env:ANDROID_HOME }
    if (-not $jdk -or -not $sdk) { throw 'Set JAVA_HOME and ANDROID_SDK_ROOT, or pass -Toolchain.' }
    $tools = Join-Path $sdk 'build-tools\35.0.0'
    $androidJar = Join-Path $sdk 'platforms\android-35\android.jar'
}
if (-not (Test-Path $androidJar)) { throw 'Android 35 SDK platform is required.' }
if (-not $Unsigned) {
    if (-not $SigningKey -or -not (Test-Path $SigningKey)) { throw 'Pass -SigningKey with a private keystore outside this source directory, or use -Unsigned.' }
    $SigningKey = (Resolve-Path $SigningKey).Path
    $sourceRoot = [IO.Path]::GetFullPath($PSScriptRoot) + [IO.Path]::DirectorySeparatorChar
    if ($SigningKey.StartsWith($sourceRoot,[StringComparison]::OrdinalIgnoreCase)) { throw 'Keep signing keys outside the public source directory.' }
    if (-not [Environment]::GetEnvironmentVariable($StorePasswordEnv)) { throw "Set the $StorePasswordEnv environment variable. Passwords are never written to this project." }
}
$build = Join-Path $PSScriptRoot ('.build\' + [guid]::NewGuid().ToString('N'))
$dist = Join-Path $PSScriptRoot 'dist'
New-Item -ItemType Directory -Force $build,(Join-Path $build 'classes'),(Join-Path $build 'dex'),$dist | Out-Null
Run (Join-Path $tools 'aapt2.exe') @('compile','--dir',(Join-Path $PSScriptRoot 'res'),'-o',(Join-Path $build 'resources.zip'))
Run (Join-Path $tools 'aapt2.exe') @('link','-o',(Join-Path $build 'unsigned.apk'),'--manifest',(Join-Path $PSScriptRoot 'AndroidManifest.xml'),'-I',$androidJar,'--auto-add-overlay',(Join-Path $build 'resources.zip'))
$sources = @(Get-ChildItem (Join-Path $PSScriptRoot 'src') -Recurse -Filter '*.java' | ForEach-Object FullName)
Run (Join-Path $jdk 'bin\javac.exe') (@('-encoding','UTF-8','--release','8','-classpath',$androidJar,'-d',(Join-Path $build 'classes')) + $sources)
$classes = @(Get-ChildItem (Join-Path $build 'classes') -Recurse -Filter '*.class' | ForEach-Object FullName)
Run (Join-Path $jdk 'bin\java.exe') (@('-cp',(Join-Path $tools 'lib\d8.jar'),'com.android.tools.r8.D8','--lib',$androidJar,'--min-api','26','--output',(Join-Path $build 'dex')) + $classes)
Push-Location (Join-Path $build 'dex')
try { Run (Join-Path $jdk 'bin\jar.exe') @('uf',(Join-Path $build 'unsigned.apk'),'classes.dex') } finally { Pop-Location }
Run (Join-Path $tools 'zipalign.exe') @('-f','4',(Join-Path $build 'unsigned.apk'),(Join-Path $build 'aligned.apk'))
if ($Unsigned) {
    $apk = Join-Path $dist 'MetroHome-preview-unsigned.apk'
    Copy-Item (Join-Path $build 'aligned.apk') $apk -Force
} else {
    $apk = Join-Path $dist 'MetroHome-preview.apk'
    Run (Join-Path $jdk 'bin\java.exe') @('-jar',(Join-Path $tools 'lib\apksigner.jar'),'sign','--ks',$SigningKey,'--ks-key-alias',$KeyAlias,'--ks-pass',('env:'+$StorePasswordEnv),'--out',$apk,(Join-Path $build 'aligned.apk'))
    Run (Join-Path $jdk 'bin\java.exe') @('-jar',(Join-Path $tools 'lib\apksigner.jar'),'verify','--verbose',$apk)
}
$hash = (Get-FileHash $apk -Algorithm SHA256).Hash.ToLowerInvariant()
"$hash  $([IO.Path]::GetFileName($apk))" | Set-Content (Join-Path $dist 'SHA256SUMS.txt') -Encoding ascii
if ($Bundletool) {
    $Bundletool = (Resolve-Path $Bundletool).Path
    Run (Join-Path $tools 'aapt2.exe') @('link','--proto-format','-o',(Join-Path $build 'proto.apk'),'--manifest',(Join-Path $PSScriptRoot 'AndroidManifest.xml'),'-I',$androidJar,'--auto-add-overlay',(Join-Path $build 'resources.zip'))
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $module = Join-Path $build 'base'
    New-Item -ItemType Directory -Force (Join-Path $module 'manifest'),(Join-Path $module 'dex') | Out-Null
    $proto = [IO.Compression.ZipFile]::OpenRead((Join-Path $build 'proto.apk'))
    try {
        foreach ($entry in $proto.Entries) {
            if (-not $entry.Name) { continue }
            $relative = if ($entry.FullName -eq 'AndroidManifest.xml') { 'manifest/AndroidManifest.xml' } else { $entry.FullName }
            if ($relative -ne 'manifest/AndroidManifest.xml' -and $relative -ne 'resources.pb' -and $relative -notlike 'res/*' -and $relative -notlike 'assets/*') { throw "Unexpected bundle entry: $relative" }
            $target = Join-Path $module $relative
            New-Item -ItemType Directory -Force ([IO.Path]::GetDirectoryName($target)) | Out-Null
            $inputStream = $entry.Open(); $outputStream = [IO.File]::Create($target)
            try { $inputStream.CopyTo($outputStream) } finally { $inputStream.Dispose(); $outputStream.Dispose() }
        }
    } finally { $proto.Dispose() }
    Copy-Item (Join-Path $build 'dex\classes.dex') (Join-Path $module 'dex\classes.dex')
    $moduleZip = Join-Path $build 'base.zip'
    [IO.Compression.ZipFile]::CreateFromDirectory($module,$moduleZip,[IO.Compression.CompressionLevel]::Optimal,$false)
    $unsignedBundle = Join-Path $build 'unsigned.aab'
    Run (Join-Path $jdk 'bin\java.exe') @('-jar',$Bundletool,'build-bundle',('--modules='+$moduleZip),('--output='+$unsignedBundle))
    $bundle = Join-Path $dist $(if ($Unsigned) { 'MetroHome-preview-unsigned.aab' } else { 'MetroHome-preview.aab' })
    if ($Unsigned) { Copy-Item $unsignedBundle $bundle -Force }
    else {
        Run (Join-Path $jdk 'bin\jarsigner.exe') @('-keystore',$SigningKey,'-storetype','PKCS12','-storepass:env',$StorePasswordEnv,'-sigalg','SHA256withRSA','-digestalg','SHA-256','-signedjar',$bundle,$unsignedBundle,$KeyAlias)
        Run (Join-Path $jdk 'bin\jarsigner.exe') @('-verify',$bundle)
    }
    Run (Join-Path $jdk 'bin\java.exe') @('-jar',$Bundletool,'validate',('--bundle='+$bundle))
    $bundleHash = (Get-FileHash $bundle -Algorithm SHA256).Hash.ToLowerInvariant()
    "$bundleHash  $([IO.Path]::GetFileName($bundle))" | Add-Content (Join-Path $dist 'SHA256SUMS.txt') -Encoding ascii
    Write-Output "Built $bundle"
}
Write-Output "Built $apk"
