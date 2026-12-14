# Downloads the small offline English (India) voice model used for the wake word and puts it
# where the app build expects it: app/src/main/assets/vosk-model
# Source: https://alphacephei.com/vosk/models (vosk-model-small-en-in-0.4, about 36 MB, Apache 2.0)
$ErrorActionPreference = "Stop"
$root = Split-Path -Parent $PSScriptRoot
$target = Join-Path $root "app\src\main\assets\vosk-model"
if (Test-Path (Join-Path $target "am")) { Write-Host "Model already there: $target"; exit 0 }

$work = Join-Path ([IO.Path]::GetTempPath()) ("vosk-" + [guid]::NewGuid())
New-Item -ItemType Directory -Force $work | Out-Null
$zip = Join-Path $work "model.zip"
Invoke-WebRequest "https://alphacephei.com/vosk/models/vosk-model-small-en-in-0.4.zip" -OutFile $zip -UseBasicParsing
Expand-Archive $zip -DestinationPath $work
New-Item -ItemType Directory -Force $target | Out-Null
Copy-Item (Join-Path $work "vosk-model-small-en-in-0.4\*") $target -Recurse -Force
Remove-Item $work -Recurse -Force
Write-Host "Done: $target"
