# Writes the Shader Graph scenes and packs them into app/src/main/assets/ouijashaders.bundle.
#   pwsh tools/shaders/pack.ps1 [editor version, default 6.2.7]
# The runtime is Spatial SDK 6.2, which takes bundles packed with Editor 6.2.7 (D:/Source/Repos/PICO-SHADER-GRAPH.md).
param([string]$EditorVersion = "6.2.7")
$ErrorActionPreference = "Stop"
Set-Location (Join-Path $PSScriptRoot "..\..")
python -I tools/shaders/make_shaders.py
if ($LASTEXITCODE -ne 0) { throw "make_shaders.py failed ($LASTEXITCODE)" }
$p = "tools/shaders/OuijaShaders"
$scenes = (Get-ChildItem "$p/Sources/Scenes/*.usda" | ForEach-Object { "Sources/Scenes/$($_.Name)" }) -join ","
pico-cli editor pack --project $p --scene-files $scenes --output-path app/src/main/assets --bundle-name ouijashaders --sidecar-dir tools/shaders/build --editor-version $EditorVersion --format plain
if ($LASTEXITCODE -ne 0) { throw "pico-cli editor pack failed ($LASTEXITCODE)" }
Get-Item app/src/main/assets/ouijashaders.bundle | Select-Object Name, Length
