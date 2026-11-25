param([Parameter(Mandatory=$true)][string]$Evidence)
$ErrorActionPreference='Stop'
$workspace=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..')).TrimEnd('\','/')
$baseline=Join-Path $workspace 'build/nether-g11d-snapshot-v1'
$candidate=Join-Path $workspace 'build/nether-g11d-snapshot-v2'
if(Test-Path -LiteralPath $candidate){throw 'Candidate already exists'}
$names=@('duskroot_log','duskroot_log_top','stripped_duskroot_log','duskroot_planks','duskroot_foliage','duskroot_sapling','ash_grass','soul_bell','sulfur_bloom','thin_ash_layer','scree_rubble','dark_crust_lichen','dry_grass_tuft')
$models=@('thin_ash_layer','scree_rubble','dark_crust_lichen','dry_grass_tuft')
$art=Join-Path $Evidence ([string]::Concat([char]0x7F8E,[char]0x672F,'/',[char]0x5BFC,[char]0x51FA,'_v1'))
$modelDir=Join-Path $Evidence ([string]::Concat([char]0x6A21,[char]0x578B,'/',[char]0x5BFC,[char]0x51FA,'_v1'))
# Refuse an incomplete asset batch before creating any candidate directory.
foreach($name in $names){if(!(Test-Path -LiteralPath (Join-Path $art ($name+'.png')))){throw ('Missing PNG '+$name)}}
foreach($name in $models){if(!(Test-Path -LiteralPath (Join-Path $modelDir ('forbidden_hex_'+$name+'.json')))){throw ('Missing model '+$name)}}
[IO.Directory]::CreateDirectory($candidate)|Out-Null
$inputs=@('src','gradle','build.gradle','gradle.properties','settings.gradle','gradlew','gradlew.bat')
foreach($name in $inputs){Copy-Item -LiteralPath (Join-Path $baseline $name) -Destination $candidate -Recurse}
$assets=Join-Path $candidate 'src/main/resources/assets/forbidden_hex'
foreach($name in $names){Copy-Item -LiteralPath (Join-Path $art ($name+'.png')) -Destination (Join-Path $assets ('textures/block/'+$name+'.png'))}
foreach($name in $models){Copy-Item -LiteralPath (Join-Path $modelDir ('forbidden_hex_'+$name+'.json')) -Destination (Join-Path $assets ('models/block/forbidden_hex_'+$name+'.json'))}
$utf8=New-Object Text.UTF8Encoding($false)
# Explicit review flag only: normal runClient never teleports, takes screenshots or auto-exits.
$review=Join-Path $candidate 'src/main/java/com/example/akaishi/forbidden/forge/nether/NetherPatchClientReview.java'
$source=[IO.File]::ReadAllText($review)
$anchor='var kinds=gen.stable(com.example.akaishi.forbidden.nether.worldgen.NetherWorldgen.G11C_SETTINGS)'
if(!$source.Contains($anchor)){throw 'Missing review anchor'}
$replacement='var kinds=gen.stable(com.example.akaishi.forbidden.nether.worldgen.NetherWorldgen.G11D_SETTINGS)'+"`n"+'                    ? List.of("duskroot_log","duskroot_foliage","ash_grass","soul_bell","sulfur_bloom","hanging_roots","thin_ash_layer","scree_rubble","dark_crust_lichen","dry_grass_tuft")'+"`n"+'                    : gen.stable(com.example.akaishi.forbidden.nether.worldgen.NetherWorldgen.G11C_SETTINGS)'
[IO.File]::WriteAllText($review,$source.Replace($anchor,$replacement),$utf8)
# Reuse the explicitly owned v1 probe save so final assets can be checked on identical terrain.
[IO.Directory]::CreateDirectory((Join-Path $candidate 'build'))|Out-Null
Copy-Item -LiteralPath (Join-Path $baseline 'build/nether-g11-run') -Destination (Join-Path $candidate 'build/nether-g11-run') -Recurse
[IO.File]::WriteAllText((Join-Path $candidate 'G11D-CANDIDATE-NOT-RELEASE.txt'),"G11d asset candidate v2. Ordinary client and final review pending.`n",$utf8)
$rows=@(foreach($part in $inputs){Get-ChildItem -LiteralPath (Join-Path $candidate $part) -Recurse -File|ForEach-Object {
 [pscustomobject]@{path=$_.FullName.Substring($candidate.Length+1).Replace('\','/');sha256=(Get-FileHash -LiteralPath $_.FullName).Hash.ToLowerInvariant()}
}})
[IO.File]::WriteAllText((Join-Path $Evidence 'snapshot-v2-source-manifest.json'),($rows|ConvertTo-Json -Depth 5),$utf8)
Write-Output ('Frozen G11d v2 with13 PNG/four native model exports; source inputs='+$rows.Count)
