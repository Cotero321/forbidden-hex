param([Parameter(Mandatory=$true)][string]$Evidence)
$ErrorActionPreference='Stop'
$workspace=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))
$utf8=New-Object Text.UTF8Encoding($false)
[IO.Directory]::CreateDirectory($Evidence) | Out-Null
function ReadJson([string]$path){[IO.File]::ReadAllText((Join-Path $workspace $path)) | ConvertFrom-Json}
function SaveJson([string]$path,$value){
 $dest=Join-Path $workspace $path
 [IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($dest)) | Out-Null
 [IO.File]::WriteAllText($dest,($value|ConvertTo-Json -Depth 100 -Compress)+"`n",$utf8)
}
function AppendTag([string]$path,[object[]]$values){
 $generated=$path.Replace('src/main/resources/','src/generated/resources/')
 if(Test-Path -LiteralPath (Join-Path $workspace $generated)){$path=$generated}
 $tag=if(Test-Path -LiteralPath (Join-Path $workspace $path)){ReadJson $path}else{[pscustomobject]@{replace=$false;values=@()}}
 foreach($value in $values){if($value -notin $tag.values){$tag.values+=@($value)}}
 SaveJson $path $tag
}
$root='src/main/resources/data/forbidden_hex'
$assets='src/main/resources/assets/forbidden_hex'
$names=@('ashen_meadow','duskroot_woodland','cinder_hills','soullight_hollows','obsidian_tables','ash_caverns','rootbound_caves','sulfur_rifts')
$protected=@(Get-ChildItem -LiteralPath (Join-Path $workspace "$root/worldgen") -Recurse -File | Where-Object {$_.FullName -notmatch 'g11c'} | ForEach-Object {
 [ordered]@{path=$_.FullName.Substring($workspace.Length+1);sha256=(Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash.ToLowerInvariant()}
})
$baseline=Join-Path $Evidence 'protected-worldgen-before.json'
if(-not(Test-Path -LiteralPath $baseline)){[IO.File]::WriteAllText($baseline,($protected|ConvertTo-Json -Depth 5),$utf8)}
$normal='src/main/resources/data/minecraft/worldgen/world_preset/normal.json'
if(-not(Test-Path -LiteralPath (Join-Path $Evidence 'normal-before-g11c.json'))){Copy-Item -LiteralPath (Join-Path $workspace $normal) -Destination (Join-Path $Evidence 'normal-before-g11c.json')}
foreach($name in $names){
 $biome=ReadJson "$root/worldgen/biome/nether/g11_v1/$name.json"
 $biome.features[9]=@('forbidden_hex:nether/g11_v1/floor','forbidden_hex:nether/g11_v1/ceiling','forbidden_hex:nether/g11c_v1/trees','forbidden_hex:nether/g11c_v1/flora')
 SaveJson "$root/worldgen/biome/nether/g11c_v1/$name.json" $biome
}
foreach($entry in @(@('trees','duskroot_trees_g11c'),@('flora','nether_flora_g11c'))){
 SaveJson "$root/worldgen/configured_feature/nether/g11c_v1/$($entry[0]).json" @{type="forbidden_hex:$($entry[1])";config=@{}}
 SaveJson "$root/worldgen/placed_feature/nether/g11c_v1/$($entry[0]).json" @{feature="forbidden_hex:nether/g11c_v1/$($entry[0])";placement=@()}
}
foreach($kind in @('noise_settings','world_preset')){
 $source=if($kind -eq 'world_preset'){'dual_layer_nether_g11b_v1'}else{'dual_layer_nether_g11_v1'}
 $text=[IO.File]::ReadAllText((Join-Path $workspace "$root/worldgen/$kind/$source.json"))
 $text=$text.Replace('dual_layer_nether_g11_v1','dual_layer_nether_g11c_v1').Replace('nether/g11_v1/','nether/g11c_v1/')
 SaveJson "$root/worldgen/$kind/dual_layer_nether_g11c_v1.json" ($text|ConvertFrom-Json)
}
foreach($base in @('palace_partition','t1_passage')){
 $structure=ReadJson "$root/worldgen/structure/${base}_g11.json"
 $structure.biomes="#forbidden_hex:has_${base}_g11c"; $structure.generation_version=12
 SaveJson "$root/worldgen/structure/${base}_g11c.json" $structure
 $set=ReadJson "$root/worldgen/structure_set/${base}_g11.json"
 $set.structures[0].structure="forbidden_hex:${base}_g11c"
 SaveJson "$root/worldgen/structure_set/${base}_g11c.json" $set
 $tag=ReadJson "$root/tags/worldgen/biome/has_${base}_g11.json"
 $tag.values=@($tag.values|ForEach-Object {$_.Replace('nether/g11_v1/','nether/g11c_v1/')})
 SaveJson "$root/tags/worldgen/biome/has_${base}_g11c.json" $tag
}
SaveJson "$root/tags/worldgen/biome/nether_g11c_v1/all.json" @{replace=$false;values=@($names|ForEach-Object {"forbidden_hex:nether/g11c_v1/$_"})}
AppendTag 'src/main/resources/data/minecraft/tags/worldgen/biome/is_nether.json' @('#forbidden_hex:nether_g11c_v1/all')
SaveJson $normal (ReadJson "$root/worldgen/world_preset/dual_layer_nether_g11c_v1.json")
$blocks=@('duskroot_log','stripped_duskroot_log','duskroot_planks','duskroot_foliage','duskroot_sapling','ash_grass','soul_bell','sulfur_bloom')
foreach($name in $blocks){
 $id="forbidden_hex_$name"; $texture="forbidden_hex:block/$name"
 if($name -in @('duskroot_log','stripped_duskroot_log')){
  SaveJson "$assets/models/block/$id.json" @{parent='minecraft:block/cube_column';textures=@{side=$texture;end='forbidden_hex:block/duskroot_log_top'}}
  SaveJson "$assets/models/block/${id}_horizontal.json" @{parent='minecraft:block/cube_column_horizontal';textures=@{side=$texture;end='forbidden_hex:block/duskroot_log_top'}}
  SaveJson "$assets/blockstates/$id.json" @{variants=@{'axis=y'=@{model="forbidden_hex:block/$id"};'axis=x'=@{model="forbidden_hex:block/${id}_horizontal";x=90;y=90};'axis=z'=@{model="forbidden_hex:block/${id}_horizontal";x=90}}}
 }elseif($name -in @('duskroot_planks','duskroot_foliage')){
  $model=@{parent='minecraft:block/cube_all';textures=@{all=$texture}}
  if($name -eq 'duskroot_foliage'){$model.parent='minecraft:block/leaves';$model.render_type='minecraft:cutout_mipped'}
  SaveJson "$assets/models/block/$id.json" $model
  SaveJson "$assets/blockstates/$id.json" @{variants=@{''=@{model="forbidden_hex:block/$id"}}}
 }else{
  SaveJson "$assets/models/block/$id.json" @{parent='minecraft:block/cross';render_type='minecraft:cutout';textures=@{cross=$texture}}
  $variants=if($name -eq 'duskroot_sapling'){@{'stage=0'=@{model="forbidden_hex:block/$id"};'stage=1'=@{model="forbidden_hex:block/$id"}}}else{@{''=@{model="forbidden_hex:block/$id"}}}
  SaveJson "$assets/blockstates/$id.json" @{variants=$variants}
 }
 $item=if($name -in @('duskroot_sapling','ash_grass','soul_bell','sulfur_bloom')){@{parent='minecraft:item/generated';textures=@{layer0=$texture}}}else{@{parent="forbidden_hex:block/$id"}}
 SaveJson "$assets/models/item/$id.json" $item
 if($name -notin @('duskroot_foliage','ash_grass')){
  SaveJson "$root/loot_tables/blocks/$id.json" @{type='minecraft:block';pools=@(@{rolls=1;entries=@(@{type='minecraft:item';name="forbidden_hex:$id"});conditions=@(@{condition='minecraft:survives_explosion'})})}
 }
}
$shears=@{condition='minecraft:match_tool';predicate=@{items=@('minecraft:shears')}}
$silk=@{condition='minecraft:match_tool';predicate=@{enchantments=@(@{enchantment='minecraft:silk_touch';levels=@{min=1}})}}
$silkOrShears=@{condition='minecraft:any_of';terms=@($shears,$silk)}
$normalLeaf=@{condition='minecraft:inverted';term=$silkOrShears}
SaveJson "$root/loot_tables/blocks/forbidden_hex_duskroot_foliage.json" @{type='minecraft:block';pools=@(
 @{rolls=1;entries=@(@{type='minecraft:item';name='forbidden_hex:forbidden_hex_duskroot_foliage'});conditions=@($silkOrShears)},
 @{rolls=1;entries=@(@{type='minecraft:item';name='forbidden_hex:forbidden_hex_duskroot_sapling'});conditions=@($normalLeaf,@{condition='minecraft:random_chance';chance=0.0625},@{condition='minecraft:survives_explosion'})},
 @{rolls=1;entries=@(@{type='minecraft:item';name='minecraft:stick'});conditions=@($normalLeaf,@{condition='minecraft:random_chance';chance=0.02},@{condition='minecraft:survives_explosion'})}
)}
SaveJson "$root/loot_tables/blocks/forbidden_hex_ash_grass.json" @{type='minecraft:block';pools=@(@{rolls=1;entries=@(@{type='minecraft:item';name='forbidden_hex:forbidden_hex_ash_grass'});conditions=@($shears,@{condition='minecraft:survives_explosion'})})}
$substrates=@{duskroot_sapling=@('ash_soil','ashen_turf');ash_grass=@('ash_soil','ashen_turf');soul_bell=@('soul_silt','pale_soulstone','ash_soil','ashen_turf');sulfur_bloom=@('sulfur_crust','cinderstone','porous_cinderstone','banded_cinderstone')}
foreach($name in $substrates.Keys){SaveJson "$root/tags/blocks/nether_plants/$name.json" @{replace=$false;values=@($substrates[$name]|ForEach-Object {"forbidden_hex:forbidden_hex_$_"})}}
$logs=@('forbidden_hex:forbidden_hex_duskroot_log','forbidden_hex:forbidden_hex_stripped_duskroot_log')
foreach($kind in @('blocks','items')){
 SaveJson "$root/tags/$kind/duskroot_logs.json" @{replace=$false;values=$logs}
 foreach($tag in @('logs','logs_that_burn')){AppendTag "src/main/resources/data/minecraft/tags/$kind/$tag.json" @('#forbidden_hex:duskroot_logs')}
 AppendTag "src/main/resources/data/minecraft/tags/$kind/planks.json" @('forbidden_hex:forbidden_hex_duskroot_planks')
 AppendTag "src/main/resources/data/minecraft/tags/$kind/leaves.json" @('forbidden_hex:forbidden_hex_duskroot_foliage')
 AppendTag "src/main/resources/data/minecraft/tags/$kind/saplings.json" @('forbidden_hex:forbidden_hex_duskroot_sapling')
}
AppendTag 'src/main/resources/data/minecraft/tags/blocks/mineable/axe.json' @('#forbidden_hex:duskroot_logs','forbidden_hex:forbidden_hex_duskroot_planks')
AppendTag 'src/main/resources/data/minecraft/tags/blocks/mineable/hoe.json' @('forbidden_hex:forbidden_hex_duskroot_foliage')
SaveJson "$root/recipes/duskroot_planks.json" @{type='minecraft:crafting_shapeless';category='building';ingredients=@(@{tag='forbidden_hex:duskroot_logs'});result=@{item='forbidden_hex:forbidden_hex_duskroot_planks';count=4}}
SaveJson "$root/recipes/duskroot_sticks.json" @{type='minecraft:crafting_shaped';category='misc';pattern=@('P','P');key=@{P=@{item='forbidden_hex:forbidden_hex_duskroot_planks'}};result=@{item='minecraft:stick';count=4}}
foreach($language in @('en_us','zh_cn')){
 $path="$assets/lang/$language.json"; $lang=ReadJson $path; $additions=@()
 foreach($name in $names){$key="biome.forbidden_hex.nether.g11c_v1.$name";if(-not $lang.PSObject.Properties[$key]){$additions+=('  '+($key|ConvertTo-Json -Compress)+': '+($lang."biome.forbidden_hex.nether.$name"|ConvertTo-Json -Compress))}}
 # Unicode escapes keep this script ASCII and reliable under Windows PowerShell 5.1.
 $zh='["\u5e7d\u6839\u539f\u6728","\u53bb\u76ae\u5e7d\u6839\u539f\u6728","\u5e7d\u6839\u6728\u677f","\u5e7d\u6839\u51a0\u53f6","\u5e7d\u6839\u6811\u82d7","\u7070\u8349","\u9b42\u94c3\u82b1","\u786b\u78fa\u82b1"]'|ConvertFrom-Json
 $en=@('Duskroot Log','Stripped Duskroot Log','Duskroot Planks','Duskroot Foliage','Duskroot Sapling','Ash Grass','Soul Bell','Sulfur Bloom')
 for($i=0;$i -lt $blocks.Count;$i++){$key="block.forbidden_hex.forbidden_hex_$($blocks[$i])";if(-not $lang.PSObject.Properties[$key]){$value=if($language -eq 'zh_cn'){$zh[$i]}else{$en[$i]};$additions+=('  '+($key|ConvertTo-Json -Compress)+': '+($value|ConvertTo-Json -Compress))}}
 if($additions.Count -gt 0){$dest=Join-Path $workspace $path;$text=[IO.File]::ReadAllText($dest).TrimEnd();$at=$text.LastIndexOf('}');[IO.File]::WriteAllText($dest,$text.Substring(0,$at).TrimEnd()+",`n"+($additions -join ",`n")+"`n}`n",$utf8)}
}
Write-Output ('G11c vegetation JSON prepared; protected worldgen='+$protected.Count+'; PNG art remains a separate editor export')
