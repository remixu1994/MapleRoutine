$ErrorActionPreference = 'Stop'
$runtime = "$env:USERPROFILE/.cache/codex-runtimes/codex-primary-runtime/dependencies/python/python.exe"
if (!(Test-Path $runtime)) { $runtime = 'python' }
if (!$args.Count) { $args = @('gui') }
& $runtime -X utf8 "$PSScriptRoot/daily/control.py" @args
exit $LASTEXITCODE
