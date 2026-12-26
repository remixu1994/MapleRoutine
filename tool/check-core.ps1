param([string]$Screenshot, [string[]]$HelpImages = @(), [string]$Midgame, [string]$Opening, [string]$Seeking)
$ErrorActionPreference = 'Stop'
$gradleHome = if ($env:GRADLE_USER_HOME) { $env:GRADLE_USER_HOME } else { Join-Path $HOME '.gradle' }
$java = if ($env:JAVA_HOME) { Join-Path $env:JAVA_HOME 'bin/java.exe' } else { 'java.exe' }
$lib = Get-ChildItem "$gradleHome/wrapper/dists/gradle-9.1.0-*/*/gradle-9.1.0/lib" -Directory | Select-Object -First 1 -ExpandProperty FullName
$modules = Join-Path $gradleHome 'caches/modules-2/files-2.1'
$junit = Get-ChildItem "$modules/junit/junit/4.12" -Recurse -Filter 'junit-4.12.jar' | Select-Object -First 1
$hamcrest = Get-ChildItem "$modules/org.hamcrest/hamcrest-core" -Recurse -Filter 'hamcrest-core-*.jar' | Select-Object -First 1
if (!$lib -or !$junit -or !$hamcrest) { throw 'Run Gradle assembleRelease and testDebugUnitTest to populate dependency caches first.' }
$cp = "$lib/kotlin-stdlib-2.2.0.jar;$($junit.FullName);$($hamcrest.FullName)"
$previous = $env:MAPLE_SCREENSHOT
$previousHelp = $env:MAPLE_HELP_IMAGES
$previousMidgame = $env:MAPLE_MIDGAME
$previousOpening = $env:MAPLE_OPENING
$previousSeeking = $env:MAPLE_SEEKING
if ($Seeking) { $env:MAPLE_SEEKING = (Resolve-Path -LiteralPath $Seeking).Path }
if ($Midgame) { $env:MAPLE_MIDGAME = (Resolve-Path -LiteralPath $Midgame).Path }
if ($Opening) { $env:MAPLE_OPENING = (Resolve-Path -LiteralPath $Opening).Path }
if ($Screenshot) { $env:MAPLE_SCREENSHOT = (Resolve-Path -LiteralPath $Screenshot).Path }
if ($HelpImages) { $env:MAPLE_HELP_IMAGES = ($HelpImages | ForEach-Object { (Resolve-Path -LiteralPath $_).Path }) -join ';' }
Push-Location "$PSScriptRoot/../android/app"
try {
    New-Item -ItemType Directory ../../build -Force | Out-Null
    $base = 'src/main/kotlin/cn/maple/maple_event_helper'
    & $java -cp "$lib/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -cp $cp -d ../../build/check.jar "$base/vision" "$base/solver" src/test/kotlin
    if ($LASTEXITCODE) { throw 'Compilation failed.' }
    & $java -cp "$cp;../../build/check.jar" org.junit.runner.JUnitCore cn.maple.maple_event_helper.StarTest cn.maple.maple_event_helper.PlannerTest
    if ($LASTEXITCODE) { throw 'Core tests failed.' }
} finally {
    Pop-Location
    $env:MAPLE_SCREENSHOT = $previous
    $env:MAPLE_HELP_IMAGES = $previousHelp
    $env:MAPLE_MIDGAME = $previousMidgame
    $env:MAPLE_OPENING = $previousOpening
    $env:MAPLE_SEEKING = $previousSeeking
}
