$ErrorActionPreference = 'Stop'

$projectRoot = Split-Path -Parent $PSScriptRoot
Set-Location -LiteralPath $projectRoot

$androidJavaRoot = Join-Path $projectRoot 'src-tauri\gen\android\app\src\main\java'
$mainActivity = Get-ChildItem -LiteralPath $androidJavaRoot -Filter 'MainActivity.kt' -Recurse -File -ErrorAction SilentlyContinue | Select-Object -First 1
if (-not $mainActivity) {
    throw "Generated Android MainActivity was not found under $androidJavaRoot. Run npm.cmd run android:setup first."
}
$activitySource = [System.IO.File]::ReadAllText($mainActivity.FullName)
if ($activitySource -notmatch 'override\s+fun\s+onNewIntent\s*\(') {
    if ($activitySource -notmatch 'class\s+MainActivity\s*:\s*TauriActivity\s*\(\)\s*\{') {
        throw "Unexpected generated MainActivity shape: $($mainActivity.FullName)"
    }
    if ($activitySource -notmatch '(?m)^import android\.content\.Intent\s*$') {
        $packageLine = [regex]::Match($activitySource, '(?m)^package [^\r\n]+').Value
        if (-not $packageLine) { throw "MainActivity package declaration not found: $($mainActivity.FullName)" }
        $activitySource = $activitySource.Replace($packageLine, "$packageLine`r`nimport android.content.Intent")
    }
    $intentHandler = "`r`n  override fun onNewIntent(intent: Intent) {`r`n    super.onNewIntent(intent)`r`n    setIntent(intent)`r`n  }`r`n"
    $activitySource = [regex]::Replace(
        $activitySource,
        '(class\s+MainActivity\s*:\s*TauriActivity\s*\(\)\s*\{)',
        ('$1' + $intentHandler)
    )
    [System.IO.File]::WriteAllText($mainActivity.FullName, $activitySource, [System.Text.UTF8Encoding]::new($false))
}

if (-not $env:JAVA_HOME) {
    $env:JAVA_HOME = 'C:\Program Files\Eclipse Adoptium\jdk-21.0.11.10-hotspot'
}
if (-not $env:ANDROID_HOME) {
    $env:ANDROID_HOME = 'D:\Programming\tools\android-sdk'
}
if (-not $env:ANDROID_SDK_ROOT) {
    $env:ANDROID_SDK_ROOT = $env:ANDROID_HOME
}
if (-not $env:NDK_HOME) {
    $env:NDK_HOME = Join-Path $env:ANDROID_HOME 'ndk\28.2.13676358'
}

foreach ($requiredPath in @($env:JAVA_HOME, $env:ANDROID_HOME, $env:NDK_HOME)) {
    if (-not (Test-Path -LiteralPath $requiredPath)) {
        throw "Android build prerequisite not found: $requiredPath"
    }
}

$tauriCli = Join-Path $projectRoot 'node_modules\.bin\tauri.cmd'
$library = Join-Path $projectRoot 'src-tauri\target\aarch64-linux-android\debug\libapp_lib.so'
$jniDirectory = Join-Path $projectRoot 'src-tauri\gen\android\app\src\main\jniLibs\arm64-v8a'
$nativeErrorPreference = $ErrorActionPreference
$ErrorActionPreference = 'Continue'
$tauriOutput = & $tauriCli android build --debug --apk --target aarch64 --ci 2>&1
$tauriExitCode = $LASTEXITCODE
$ErrorActionPreference = $nativeErrorPreference
$tauriOutput | ForEach-Object { Write-Host $_ }

if ($tauriExitCode -eq 0) {
    exit 0
}

$tauriLog = $tauriOutput | Out-String
if ($tauriLog -notmatch 'Creation symbolic link is not allowed') {
    throw "Tauri Android build failed with exit code $tauriExitCode."
}
if (-not (Test-Path -LiteralPath $library)) {
    throw 'Tauri compiled Rust, but its Android library was not found.'
}
if ($tauriLog -notmatch 'Finished' -or $tauriLog -notmatch 'profile') {
    throw 'Tauri did not report a completed Rust build; refusing to package a potentially stale APK.'
}

New-Item -ItemType Directory -Force -Path $jniDirectory | Out-Null
Copy-Item -LiteralPath $library -Destination (Join-Path $jniDirectory 'libapp_lib.so') -Force
Write-Host 'Using the compiled arm64 Rust library as a regular file for Windows.'

$androidProject = Join-Path $projectRoot 'src-tauri\gen\android'
Push-Location -LiteralPath $androidProject
try {
    & .\gradlew.bat :app:assembleArm64Debug -x :app:rustBuildArm64Debug --console=plain
    if ($LASTEXITCODE -ne 0) {
        throw "Gradle Android packaging failed with exit code $LASTEXITCODE."
    }
}
finally {
    Pop-Location
}
