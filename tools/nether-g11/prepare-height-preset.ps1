param([Parameter(Mandatory=$true)][string]$Evidence)
$ErrorActionPreference='Stop'
$workspace=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
$presetRoot=Join-Path $workspace 'src/main/resources/data/forbidden_hex/worldgen/world_preset'
$source=Join-Path $presetRoot 'dual_layer_nether_g11_v1.json'
$preset=[IO.File]::ReadAllText($source) | ConvertFrom-Json
$preset.dimensions.'minecraft:the_nether'.generator.biome_source | Add-Member -NotePropertyName lower_feature_height_128 -NotePropertyValue $true -Force
$text=($preset | ConvertTo-Json -Depth 100 -Compress)+"`n"
$utf8=New-Object Text.UTF8Encoding($false)
[IO.Directory]::CreateDirectory($Evidence) | Out-Null
$normal=Join-Path $workspace 'src/main/resources/data/minecraft/worldgen/world_preset/normal.json'
$baseline=Join-Path $Evidence 'normal-before-g11b.json'
if(-not(Test-Path -LiteralPath $baseline)){Copy-Item -LiteralPath $normal -Destination $baseline}
[IO.File]::WriteAllText((Join-Path $presetRoot 'dual_layer_nether_g11b_v1.json'),$text,$utf8)
[IO.File]::WriteAllText($normal,$text,$utf8)
Write-Output 'G11b new-world preset enables lower feature height; G11a preset preserved'
