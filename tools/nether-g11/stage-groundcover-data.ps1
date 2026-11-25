param([Parameter(Mandatory=$true)][string]$Evidence)
$ErrorActionPreference='Stop'
$workspace=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..')).TrimEnd('\','/')
$candidate=Join-Path $workspace 'build/nether-g11d-snapshot-v1'
if(!(Test-Path -LiteralPath (Join-Path $candidate 'G11D-CANDIDATE-NOT-RELEASE.txt'))){throw 'Wrong candidate'}
$utf8=New-Object Text.UTF8Encoding($false)
function Save-Json([string]$path,$obj){
 $dest=Join-Path $candidate $path
 [IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($dest))|Out-Null
 [IO.File]::WriteAllText($dest,($obj|ConvertTo-Json -Depth 30),$utf8)
}
$names=@('thin_ash_layer','scree_rubble','dark_crust_lichen','dry_grass_tuft')
foreach($name in $names){
 $id='forbidden_hex_'+$name
 $p=Join-Path $candidate ('src/main/resources/assets/forbidden_hex/blockstates/'+$id+'.json')
 [IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($p))|Out-Null
 [IO.File]::WriteAllText($p,('{"variants":{"":{"model":"forbidden_hex:block/'+$id+'"}}}'),$utf8)
 Save-Json ('src/main/resources/assets/forbidden_hex/models/item/'+$id+'.json') @{parent=('forbidden_hex:block/'+$id)}
 Save-Json ('src/main/resources/data/forbidden_hex/loot_tables/blocks/'+$id+'.json') @{type='minecraft:block';pools=@(@{rolls=1;entries=@(@{type='minecraft:item';name=('forbidden_hex:'+$id)});conditions=@(@{condition='minecraft:survives_explosion'})})}
}
$english=@('Thin Ash Layer','Scree Rubble','Dark Crust Lichen','Dry Grass Tuft')
$chinese=@('\u8584\u79ef\u7070\u5c42','\u788e\u5ca9\u783e\u5806','\u9ed1\u58f3\u5730\u8863','\u67af\u8349\u7c07')
foreach($lang in @('en_us','zh_cn')){
 $rel='src/main/resources/assets/forbidden_hex/lang/'+$lang+'.json'
 $obj=[IO.File]::ReadAllText((Join-Path $candidate $rel))|ConvertFrom-Json
 for($i=0;$i -lt $names.Count;$i++){
  $value=$english[$i]
  if($lang -eq 'zh_cn'){$value=('"'+$chinese[$i]+'"')|ConvertFrom-Json}
  $obj|Add-Member -NotePropertyName ('block.forbidden_hex.forbidden_hex_'+$names[$i]) -NotePropertyValue $value -Force
 }
 Save-Json $rel $obj
}
# Custom model geometry and PNGs are deliberately not fabricated without the native editors.
$contract=[ordered]@{status='art_pending';candidate=$candidate;model_format='Minecraft Java Block/Item 1.20.1';textures=@($names|ForEach-Object {@{name=$_;width=16;height=16;frames=1;native_source='not_created';png='not_created';model='not_created'}});constraints=@('No model or pixel placeholders','No random ticking, block entities or runtime dependencies','Root default not promoted until asset and client verification')}
[IO.File]::WriteAllText((Join-Path $Evidence 'groundcover-asset-contract.json'),($contract|ConvertTo-Json -Depth 8),$utf8)
Write-Output 'Staged blockstates, item references, loot and bilingual names; native models and textures pending.'
