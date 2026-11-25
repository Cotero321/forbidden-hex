param([Parameter(Mandatory=$true)][string]$Evidence)
$ErrorActionPreference='Stop'
$root=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..')).TrimEnd('\','/')
$c=Join-Path $root 'build/nether-g11d-snapshot-v2'
$v1=Join-Path $root 'build/nether-g11d-snapshot-v1'
$base=Join-Path $root 'build/nether-g11c-snapshot-v6'
$planRoot=Split-Path -Parent $Evidence
$utf8=New-Object Text.UTF8Encoding($false)
function Read-Json([string]$Path){return ([IO.File]::ReadAllText($Path)|ConvertFrom-Json)}
function Hash([string]$Path){return (Get-FileHash -LiteralPath $Path).Hash.ToLowerInvariant()}
function Save-Json([string]$Path,$Value){[IO.File]::WriteAllText($Path,($Value|ConvertTo-Json -Depth 70),$utf8)}
$manifest=Read-Json (Join-Path $Evidence 'snapshot-v2-source-manifest.json')
foreach($row in $manifest){if((Hash (Join-Path $c $row.path)) -ne $row.sha256){throw ('Candidate source changed '+$row.path)}}
$before=Read-Json (Join-Path $Evidence 'v2-before-client-output.json')
$after=Read-Json (Join-Path $Evidence 'v2-after-ordinary-client-output.json')
if($before.digest -ne $after.digest -or $after.count -ne 3444){throw 'Candidate outputs changed'}
$legacy=Read-Json (Join-Path $Evidence 'legacy-worldgen-protection.json')
foreach($row in $legacy){if((Hash (Join-Path $root $row.path)) -ne (Hash (Join-Path $base $row.path))){throw ('Legacy worldgen changed '+$row.path)}}
$promoted=Read-Json (Join-Path $Evidence 'root-promotion-result.json')
$classes=@();$resources=@()
foreach($row in $promoted){
 $source=Join-Path $root $row.path
 if($row.mode -eq 'copy_verified_candidate' -and (Hash $source) -ne $row.candidate){throw ('Promoted source diverged '+$row.path)}
 if($row.path.StartsWith('src/main/java/')){
  $relative=$row.path.Substring(14)
  $folder=[IO.Path]::GetDirectoryName($relative)
  $stem=[IO.Path]::GetFileNameWithoutExtension($relative)
  foreach($file in Get-ChildItem -LiteralPath (Join-Path $c ('build/classes/java/main/'+$folder)) -Filter ($stem+'*.class') -File){
   $rel=$file.FullName.Substring($c.Length+1)
   if((Hash $file.FullName) -ne (Hash (Join-Path $root $rel))){throw ('Promoted class mismatch '+$rel)}
   $classes+=$rel
  }
 }elseif($row.path.StartsWith('src/main/resources/') -and $row.mode -eq 'copy_verified_candidate'){
  $relative=$row.path.Substring(19)
  if((Hash (Join-Path $c ('build/resources/main/'+$relative))) -ne (Hash (Join-Path $root ('build/resources/main/'+$relative)))){throw ('Promoted resource mismatch '+$relative)}
  $resources+=$relative
 }
}
$javaDelta=@(foreach($file in Get-ChildItem -LiteralPath (Join-Path $c 'src/main/java') -File -Recurse){
 $rel=$file.FullName.Substring($c.Length+1)
 if((Hash $file.FullName) -ne (Hash (Join-Path $v1 $rel))){$rel.Replace('\','/')}
})
if($javaDelta.Count -ne 1 -or !$javaDelta[0].EndsWith('/NetherPatchClientReview.java')){throw 'Unexpected gameplay delta after v1 tests'}
# Verify the promoted resource bytes are present in the archived integrated JAR.
Add-Type -AssemblyName System.IO.Compression.FileSystem
$zip=[IO.Compression.ZipFile]::OpenRead((Join-Path $Evidence 'forbidden-hex-1.0.0-g11d-integrated.jar'))
try {
 foreach($rel in $resources){
  $entry=$zip.GetEntry($rel.Replace('\','/'))
  if(!$entry){throw ('Missing packaged resource '+$rel)}
  $stream=$entry.Open();$sha=[Security.Cryptography.SHA256]::Create()
  try{$digest=([BitConverter]::ToString($sha.ComputeHash($stream))).Replace('-','').ToLowerInvariant()}finally{$sha.Dispose();$stream.Dispose()}
  if($digest -ne (Hash (Join-Path $root ('src/main/resources/'+$rel)))){throw ('Packaged resource mismatch '+$rel)}
 }
}finally{$zip.Dispose()}
$server=Read-Json (Join-Path $c 'build/nether-g11-run/patch-restart.json')
$qa=Read-Json (Join-Path $Evidence 'v2-visual-resource-qa.json')
$artifacts=Read-Json (Join-Path $Evidence 'jar-artifacts.json')
$proof=[ordered]@{source_inputs=$manifest.Length;protected_worldgen=$legacy.Length;promoted_files=$promoted.Length;related_classes=@($classes|Sort-Object -Unique).Count;related_resources=@($resources|Sort-Object -Unique).Count;packaged_resources_verified=$resources.Count;java_delta_v1_to_v2=$javaDelta;source_and_outputs_unchanged=$true;language_merge='new keys only, preserves current unrelated text'}
Save-Json (Join-Path $Evidence 'final-provenance.json') $proof
$result=[ordered]@{
 schema_version=1;task_id='nether-ecology-design-2026-11-12';verified_at_utc=[DateTime]::UtcNow.ToString('o');stage='G11d';status='stage_verified_and_promoted_with_limits';overall_ecology_complete=$false;release_ready=$false
 candidate='build/nether-g11d-snapshot-v2';normal_new_world_default='forbidden_hex:dual_layer_nether_g11d_v1';existing_world_retrofit=$false;additional_mod_dependencies=@()
 provenance=$proof;runtime_outputs=$after.count;runtime_digest=$after.digest
 builds=@{v2_compile_build_server_exit=0;root_compile_build_exit=0;root_elapsed='25s'}
 tests=@{required_passed=269;required_failed=0;new_tests=6;executed_candidate='v1';v2_gameplay_java_identical=$true;v2_changed_java='explicit review helper only';repeated_in_v2_or_root=$false}
 native_assets=@{png=13;aseprite_sources=13;pixel_reopen_equal=13;pixel_reexport_byte_equal=13;pixel_qa_errors=0;pixel_qa_warnings=20;models=4;model_reopen_byte_equal=4;editor_reopen='verified live/native';visual_independent_review='stage pass, rubble dark-host readability partial'}
 resource_qa=@{status=$qa.status;errors=$qa.error_count;warnings=$qa.warning_count;scope='candidate source resources; coverage gaps in raw QA report'}
 natural_server=@{exit_code=0;full_chunks=$server.full_chunks;states_hashed=$server.states_hashed;block_state_digest=$server.block_state_digest;conversion_herb_species=$server.conversion_herb_species_checked;conversion_herb_states=$server.conversion_herb_states;counts=$server.counts;saved=$server.saved;matches_v1=$true}
 client=@{review_exit_code=0;review_elapsed='11m9s';ordinary_first_native_exit=-1073740791;ordinary_first_tool_exit=$null;ordinary_first_cause='unknown; same-source retry does not establish a fix';ordinary_retry_exit_code=0;ordinary_retry_elapsed='38m34s';review_or_quickplay_in_ordinary_process=$false;default_ui_new_world='aG11dDefaultManual seed20261112';manual_operations=@('default new world','G11d biome F3','movement','native F2','pause/resume','save to title','reopen same world','save again','Quit Game');natural_screenshots=10;dark_host_rubble='staged only; low contrast partial';real_shaderpack='not_checked'}
 artifacts=$artifacts;not_checked=@('complete ecology','real shaderpack/lighting compatibility matrix','multiplayer','full G13 performance','user visual acceptance','natural obsidian rubble closeup');not_implemented=@('wind/leeward/footslope selection','shrubs','large rocky ridges','new fauna','ember gem trade in this stage')
}
Save-Json (Join-Path $planRoot '37_G11d验证结果.json') $result
# The single shared state is replaced only if its original bytes remain current.
$memoryPath=Join-Path (Split-Path -Parent (Split-Path -Parent $planRoot)) 'memory.json'
$raw=[IO.File]::ReadAllText($memoryPath)
$memory=$raw|ConvertFrom-Json
$task=$memory.tasks.'nether-ecology-design-2026-11-12'
if(!$task){throw 'Missing stable task ID'}
function Set-Field($Object,[string]$Name,$Value){$Object|Add-Member -NotePropertyName $Name -NotePropertyValue $Value -Force}
Set-Field $task 'implementation_status' 'g11d_assets_and_native_models_verified_default_promoted'
Set-Field $task 'updated_on' '2026-11-13'
Set-Field $task 'status' 'in_progress'
Set-Field $task 'generator_architecture' 'NoiseBasedChunkGenerator256; normal new worlds default G11d v1; serialized lower_feature_height_128 retained; G11d separate settings/biomes/structure version13; legacy generators unchanged'
Set-Field $task 'verification' 'G11d v1 269/269 required tests; v2 compile/build/server exit0 and 269FULL identical digest,13 conversion herbs0. 13PNG+4native models reopened/reexport equal. Ordinary Default UI new world/save/reopen/Quit retry38m34s exit0; first native exit cause unknown. Root promoted76 files and compile/build exit0; dark-host rubble readability partial.'
Set-Field $task 'g11d_progress' ([pscustomobject]@{status='stage_verified_and_promoted_with_limits';candidate='build/nether-g11d-snapshot-v2';source_files=$manifest.Length;runtime_outputs=$after.count;runtime_digest=$after.digest;tests_total=269;tests_passed=269;required_failed=0;tests_executed_in='v1 gameplay source unchanged in v2';legacy_worldgen_unchanged=$legacy.Length;full_chunks=$server.full_chunks;terrain_digest=$server.block_state_digest;conversion_herbs=0;root_default_promoted=$true;root_default='G11d new normal worlds';promoted_files=$promoted.Length;png=13;native_models=4;client='ordinary default new/save/reopen/Quit retry exit0';first_ordinary_native_exit_cause='unknown';dark_host_rubble_readability='partial';release_ready=$false;evidence=$Evidence;report=(Join-Path $planRoot '36_G11d碎岩地被实施.md');verification=(Join-Path $planRoot '37_G11d验证结果.json');review=(Join-Path $Evidence '独立终审记录.md');implementation_limits=$result.not_implemented;not_checked=$result.not_checked;previous_v1_restart_tool_exit_code=$null;next=@('dark-host rubble contrast refinement with actual visual review','shrubs and broader barren-land transition design','large rocky ridges and fauna in later stage','multiplayer/real shaders/full G13 performance')})
Set-Field $task 'g11d_delivery' ([pscustomobject]@{candidate_jar=(Join-Path $Evidence 'forbidden-hex-1.0.0-g11d-candidate.jar');integrated_jar=(Join-Path $Evidence 'forbidden-hex-1.0.0-g11d-integrated.jar');artifacts=$artifacts;status='verified stage candidate; whole ecology in progress';user_visual_acceptance='pending'})
$temp=Join-Path ([IO.Path]::GetDirectoryName($memoryPath)) ('memory-g11d-'+[Guid]::NewGuid().ToString('N')+'.tmp')
[IO.File]::WriteAllText($temp,($memory|ConvertTo-Json -Depth 100),$utf8)
if([IO.File]::ReadAllText($memoryPath) -ne $raw){throw 'Shared memory changed; do not overwrite'}
[IO.File]::Replace($temp,$memoryPath,[NullString]::Value)
Write-Output ('Final source/class/resource/JAR proof saved: '+$proof.promoted_files+' files; '+$proof.related_classes+' classes; '+$proof.related_resources+' resources')
Write-Output 'G11d result and stable task updated; whole ecology remains in progress'
