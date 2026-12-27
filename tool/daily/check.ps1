$ErrorActionPreference='Stop'
$gh = if($env:GRADLE_USER_HOME){$env:GRADLE_USER_HOME}else{"$HOME/.gradle"}
$libs=Get-ChildItem "$gh/wrapper/dists/gradle-9.1.0-*/*/gradle-9.1.0/lib" -Directory | Select-Object -First 1 -ExpandProperty FullName
$java = if ($env:JAVA_HOME) { "$env:JAVA_HOME/bin/java.exe" } else { "java" }
Push-Location "$PSScriptRoot/../.."
try {
  New-Item -ItemType Directory -Force build | Out-Null
  $cp="$libs/kotlin-stdlib-2.2.0.jar"
  $src='android/app/src/main/kotlin/cn/maple/maple_event_helper'
  & $java -cp "$libs/*" org.jetbrains.kotlin.cli.jvm.K2JVMCompiler -no-stdlib -no-reflect -cp $cp -d build/daily-test.jar "$src/daily/Flow.kt" "$src/daily/BasicDaily.kt" "$src/daily/GameLayout.kt" "$src/daily/ScriptChecks.kt" "$src/mcp/WorldGate.kt" "$src/mcp/CaptureWindow.kt" tool/daily/FlowCheck.kt
  if ($LASTEXITCODE) {throw 'Compilation failed'}
  & $java -cp "$cp;build/daily-test.jar" FlowCheckKt
  if ($LASTEXITCODE) {throw 'Flow checks failed'}
} finally {Pop-Location}
