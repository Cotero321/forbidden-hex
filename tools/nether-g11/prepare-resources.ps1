param([Parameter(Mandatory=$true)][string]$Evidence)
$ErrorActionPreference='Stop'
$workspace=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
$utf8=New-Object Text.UTF8Encoding($false)
New-Item -ItemType Directory -Path $Evidence -Force | Out-Null
function ReadJson([string]$path){[IO.File]::ReadAllText((Join-Path $workspace $path)) | ConvertFrom-Json}
function SaveJson([string]$path,$value){
 $dest=Join-Path $workspace $path
 [IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($dest)) | Out-Null
 [IO.File]::WriteAllText($dest,($value | ConvertTo-Json -Depth 100 -Compress)+"`n",$utf8)
}
$root='src/main/resources/data/forbidden_hex'
$names=@('ashen_meadow','duskroot_woodland','cinder_hills','soullight_hollows','obsidian_tables','ash_caverns','rootbound_caves','sulfur_rifts')
$protected=@(Get-ChildItem -LiteralPath (Join-Path $workspace "$root/worldgen") -Recurse -File | Where-Object {$_.FullName -notmatch 'g11'} | ForEach-Object {
 [ordered]@{path=$_.FullName.Substring($workspace.Length+1);sha256=(Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash.ToLowerInvariant()}
})
$baseline=Join-Path $Evidence 'protected-worldgen-before.json'
if(-not (Test-Path -LiteralPath $baseline)){[IO.File]::WriteAllText($baseline,($protected|ConvertTo-Json -Depth 5),$utf8)}
foreach($name in $names){
 $biome=ReadJson "$root/worldgen/biome/nether/$name.json"
 $biome.features[6]=@('forbidden_hex:nether/g11_v1/mineral')
 $biome.features[9]=@('forbidden_hex:nether/g11_v1/floor','forbidden_hex:nether/g11_v1/ceiling')
 SaveJson "$root/worldgen/biome/nether/g11_v1/$name.json" $biome
}
foreach($mode in @('floor','ceiling','mineral')){
 $attempts=if($mode -eq 'mineral'){6}else{24}
 SaveJson "$root/worldgen/configured_feature/nether/g11_v1/$mode.json" ([ordered]@{type='forbidden_hex:layered_patch_g11';config=@{mode=$mode;attempts=$attempts}})
 # Actual-position biome checks are inside the feature. A Y0 BiomeFilter would reject upper-only features.
 SaveJson "$root/worldgen/placed_feature/nether/g11_v1/$mode.json" ([ordered]@{feature="forbidden_hex:nether/g11_v1/$mode";placement=@()})
}
foreach($kind in @('noise_settings','world_preset')){
 $text=[IO.File]::ReadAllText((Join-Path $workspace "$root/worldgen/$kind/dual_layer_nether_g10_v1.json"))
 $text=$text.Replace('dual_layer_nether_g10_v1','dual_layer_nether_g11_v1')
 foreach($name in $names){$text=$text.Replace("forbidden_hex:nether/$name", "forbidden_hex:nether/g11_v1/$name")}
 SaveJson "$root/worldgen/$kind/dual_layer_nether_g11_v1.json" ($text|ConvertFrom-Json)
}
foreach($pair in @(@('palace_partition_g10','palace_partition_g11'),@('t1_passage_g09','t1_passage_g11'))){
 $structure=ReadJson "$root/worldgen/structure/$($pair[0]).json"
 $structure.biomes="#forbidden_hex:has_$($pair[1])"
 $structure | Add-Member -NotePropertyName generation_version -NotePropertyValue 11 -Force
 SaveJson "$root/worldgen/structure/$($pair[1]).json" $structure
 $set=ReadJson "$root/worldgen/structure_set/$($pair[0]).json"
 $set.structures[0].structure="forbidden_hex:$($pair[1])"
 SaveJson "$root/worldgen/structure_set/$($pair[1]).json" $set
 $values=@($names | Where-Object {$pair[1] -ne 'palace_partition_g11' -or $_ -notin @('ash_caverns','rootbound_caves','sulfur_rifts')} | ForEach-Object {"forbidden_hex:nether/g11_v1/$_"})
 if($pair[1] -eq 't1_passage_g11'){$values+=@('minecraft:nether_wastes','minecraft:soul_sand_valley','minecraft:crimson_forest','minecraft:warped_forest','minecraft:basalt_deltas')}
 SaveJson "$root/tags/worldgen/biome/has_$($pair[1]).json" @{replace=$false;values=$values}
}
SaveJson "$root/tags/worldgen/biome/nether_g11_v1/all.json" @{replace=$false;values=@($names|ForEach-Object {"forbidden_hex:nether/g11_v1/$_"})}
$herbSubstrates=@{
 hellroot=@('ash_soil','ashen_turf','soul_silt');parasitic_vine=@('ash_soil','soul_silt');
 ember_moss=@('sulfur_crust','cinderstone','porous_cinderstone','banded_cinderstone');glint_weed=@('soul_silt','pale_soulstone')
}
foreach($name in $herbSubstrates.Keys){SaveJson "$root/tags/blocks/nether_herbs/$name.json" @{replace=$false;values=@($herbSubstrates[$name]|ForEach-Object {"forbidden_hex:forbidden_hex_$_"})}}
# This existing tag is append-only; old biome entries remain in the same order.
$tag='src/main/resources/data/minecraft/tags/worldgen/biome/is_nether.json'
$value=ReadJson $tag
if('#forbidden_hex:nether_g11_v1/all' -notin $value.values){$value.values+=@('#forbidden_hex:nether_g11_v1/all')}
SaveJson $tag $value
# New world normal preset follows the new candidate; existing saves retain their serialized generator.
SaveJson 'src/main/resources/data/minecraft/worldgen/world_preset/normal.json' (ReadJson "$root/worldgen/world_preset/dual_layer_nether_g11_v1.json")
foreach($language in @('en_us','zh_cn')){
 $path="src/main/resources/assets/forbidden_hex/lang/$language.json"
 $lang=ReadJson $path
 $additions=@()
 foreach($name in $names){
  $old="biome.forbidden_hex.nether.$name"
  if(-not $lang.PSObject.Properties[$old]){throw "Missing base biome name $old"}
  $key="biome.forbidden_hex.nether.g11_v1.$name"
  if(-not $lang.PSObject.Properties[$key]){$additions+=('  '+($key|ConvertTo-Json -Compress)+': '+($lang.$old|ConvertTo-Json -Compress))}
 }
 if($additions.Count -gt 0){
  $dest=Join-Path $workspace $path
  $text=[IO.File]::ReadAllText($dest).TrimEnd()
  $at=$text.LastIndexOf('}')
  [IO.File]::WriteAllText($dest,$text.Substring(0,$at).TrimEnd()+",`n"+($additions -join ",`n")+"`n}`n",$utf8)
 }
}
Write-Output ('G11 resource candidate prepared; protected worldgen='+$protected.Count)
