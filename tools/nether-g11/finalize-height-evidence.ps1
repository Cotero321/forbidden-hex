param([Parameter(Mandatory=$true)][string]$Evidence,[Parameter(Mandatory=$true)][string]$SummaryOutput,[switch]$ClientFramesReviewed)
$ErrorActionPreference='Stop'
$workspace=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..')).TrimEnd('\','/')
$candidate=Join-Path $workspace 'build/nether-g11b-snapshot-v1'
$utf8=[Text.UTF8Encoding]::new($false)
function Require([bool]$value,[string]$message){if(-not $value){throw $message}}
function Hash([string]$path){(Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash.ToLowerInvariant()}
function ReadJson([string]$name){[IO.File]::ReadAllText((Join-Path $Evidence $name))|ConvertFrom-Json}
function SaveJson([string]$name,$value){[IO.File]::WriteAllText((Join-Path $Evidence $name),($value|ConvertTo-Json -Depth 50),$utf8)}
Require $ClientFramesReviewed.IsPresent 'Actual client inspection required'
Require ([IO.Path]::GetDirectoryName([IO.Path]::GetFullPath($SummaryOutput)) -eq [IO.Path]::GetDirectoryName([IO.Path]::GetFullPath($Evidence))) 'Summary must be in proposal root'
foreach($name in @('main-final-build','candidate-fixture-build','gametest-final','server-first','server-restart','client')){
 Require (([IO.File]::ReadAllText((Join-Path $Evidence ($name+'.log.exit.txt')))).Trim() -eq '0') ('Nonzero/missing exit '+$name)
}
$log=[IO.File]::ReadAllText((Join-Path $Evidence 'gametest-final.log'))
Require $log.Contains('All 247 required tests passed') 'Required suite incomplete'
Require ([regex]::Matches($log,'NETHER_G11B_GAME_PASS').Count -eq 3) 'Stage markers missing'
Require $log.Contains('lowerFeatures=37 actualHeightModifiers=27 samples=1728') 'Real anchor coverage missing'
Require $log.Contains('naturalFungus=128 oldTallCounterexamples=16 plantedComparisons=16 upperComparisons=16') 'Fungus coverage missing'
$first=ReadJson 'patch-first.json';$restart=ReadJson 'patch-restart.json'
foreach($r in @($first,$restart)){
 Require ($r.status -eq 'PASS' -and $r.saved -and $r.ordinary_vanilla_biome_feature_anchors_corrected) 'Natural probe incomplete or not G11b'
 Require ($r.full_chunks -eq 269 -and $r.states_hashed -eq 17629184 -and $r.sites.Count -eq 13) 'Natural coverage changed'
 Require ($r.block_state_digest -eq $first.block_state_digest) 'Restart drift'
}
$before=ReadJson 'candidate-before-final.json';$afterServer=ReadJson 'candidate-after-server.json';$afterClient=ReadJson 'candidate-after-client.json'
Require ($before.count -eq 3294 -and $before.digest -eq $afterServer.digest -and $before.digest -eq $afterClient.digest) 'Runtime output drift'
foreach($r in $before.files){Require ((Hash (Join-Path $candidate $r.path)) -eq $r.sha256) ('Runtime changed '+$r.path)}
$protected=ReadJson 'protected-g11a-worldgen.json'
foreach($r in $protected){
 Require (-not [string]::IsNullOrEmpty($r.path) -and -not [string]::IsNullOrEmpty($r.sha256)) 'Malformed protected row'
 foreach($root in @($workspace,$candidate)){Require ((Hash (Join-Path $root $r.path)) -eq $r.sha256) ('Protected worldgen changed '+$r.path)}
}
Require ($protected.Count -eq 112) 'Protected resource coverage changed'
$previous=Join-Path ([IO.Path]::GetDirectoryName($Evidence)) ([IO.Path]::GetFileName($Evidence).Replace('G11b','G11a'))
$oldRows=[IO.File]::ReadAllText((Join-Path $previous 'legacy-g10-source-manifest.json'))|ConvertFrom-Json
$oldRoot=Join-Path $workspace 'build/nether-g10-snapshot-v2/build/nether-g10-run'
foreach($r in $oldRows){Require ((Hash (Join-Path $oldRoot $r.path)) -eq $r.sha256) ('Original G10 save changed '+$r.path)}
Require ($oldRows.Count -eq 56) 'Original save inventory changed'
$sourceRows=@(foreach($name in @('src','gradle','build.gradle','gradle.properties','settings.gradle','gradlew','gradlew.bat')){
 Get-ChildItem -LiteralPath (Join-Path $candidate $name) -File -Recurse | ForEach-Object {
  [ordered]@{path=$_.FullName.Substring($candidate.Length+1).Replace('\','/');sha256=(Hash $_.FullName)}
 }
})
SaveJson 'snapshot-source-manifest-final.json' $sourceRows
$clientLog=[IO.File]::ReadAllText((Join-Path $Evidence 'client.log'))
Require ($clientLog.Contains('NETHER_G11_CLIENT_COMPLETE scenes=6 interactive=true') -and $clientLog.Contains('All dimensions are saved')) 'Client review or save incomplete'
$imageNames=@([regex]::Matches($clientLog,'NETHER_G11_CAPTURE \S+ Saved screenshot as (g11-\S+\.png)') | ForEach-Object {$_.Groups[1].Value})
$images=@($imageNames | ForEach-Object {Get-Item -LiteralPath (Join-Path $candidate ('build/nether-g11-run/screenshots/'+$_))})
Require ($images.Count -eq 6) 'Six automatic scenes missing'
$screenRoot=Join-Path $Evidence 'screenshots'
[IO.Directory]::CreateDirectory($screenRoot)|Out-Null
foreach($file in $images){Copy-Item -LiteralPath $file.FullName -Destination (Join-Path $screenRoot $file.Name)}
$jar=Join-Path $Evidence 'forbidden-hex-1.0.0-g11b-candidate.jar'
Copy-Item -LiteralPath (Join-Path $candidate 'build/libs/forbidden-hex-1.0.0.jar') -Destination $jar
$summary=[ordered]@{
 schema_version=1;task_id='nether-ecology-design-2026-11-12';stage='G11b';date='2026-11-13';status='stage_verified_candidate';overall_task_status='in_progress';release_ready=$false
 settings='forbidden_hex:dual_layer_nether_g11_v1';preset='forbidden_hex:dual_layer_nether_g11b_v1';normal_new_world_default=$true
 serialized_field='lower_feature_height_128';missing_field_default=$false;new_world_value=$true;whole_generator_depth=256;lower_vanilla_placement_depth=128
 new_runtime_dependencies=@();new_item_or_block_ids=0
 tests=[ordered]@{required_passed=247;failed=0;g11b_passed=3;lower_features=37;actual_height_modifiers=27;sampled_positions=1728;natural_fungus_comparisons=128;old_tall_counterexamples=16;planted_comparisons=16;upper_natural_comparisons=16;first_run_fixture_failure='Missing isStateAtPosition implementation; retained initial log';test_only_output_delta=2}
 server=[ordered]@{full_chunks=$first.full_chunks;sites=$first.sites;states_hashed=$first.states_hashed;divider_columns=$first.divider_columns;block_state_digest=$first.block_state_digest;first_saved=$first.saved;restart_saved=$restart.saved;restart_equal=$true;lower_resource_counts=$first.lower_vanilla_resource_counts;herb_counts=$first.counts;randomTickSpeed=0;performance_benchmark=$false}
 client=[ordered]@{interactive=$true;automatic_scenes=6;native_input_record='client-input-actions.json';all_dimensions_saved=$true;exit=0;art_acceptance='not part of G11b; reused G11a assets, scene visibility partial';automatic_camera_placement_is_walking=$false;first_session='Native GLFW access violation; preserved under client-native-failed; cause unknown'}
 candidate=[ordered]@{root=$candidate;source_files=$sourceRows.Count;output_files=$before.count;output_digest=$before.digest;protected_worldgen_unchanged=$protected.Count;original_g10_save_files_unchanged=$oldRows.Count;jar=$jar;jar_bytes=(Get-Item -LiteralPath $jar).Length;jar_sha256=(Hash $jar)}
 limitations=@('PlacementContext inline exclusion is not a global exclusion for directly called natural fungi','No universal final-write reservation mask for all vanilla features','Sampled divider integrity is not a proof for all chunks and seeds','No new plant species, tree art, food loop, ember gem, residents or trade in this stage','No full G12/G13 multiplayer, shader, survival or performance matrix','Old presets opt out by serialized source contract; no G11a save migration is performed','First client session native GLFW crash root cause unknown; successful retry does not establish a root-cause fix')
}
SaveJson 'final-validation.json' $summary
[IO.File]::WriteAllText($SummaryOutput,($summary|ConvertTo-Json -Depth 50),$utf8)
Require ((Hash $SummaryOutput) -eq (Hash (Join-Path $Evidence 'final-validation.json'))) 'Summary copy differs'
[pscustomobject]@{stage='G11b';tests=247;outputs=$before.count;digest=$before.digest;jar_sha256=(Hash $jar);status='stage_verified_candidate'}
