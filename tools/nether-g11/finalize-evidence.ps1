param([Parameter(Mandatory=$true)][string]$Evidence,[Parameter(Mandatory=$true)][string]$SummaryOutput,[switch]$ClientFramesReviewed)
$ErrorActionPreference='Stop'
$workspace=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..')).TrimEnd('\','/')
$candidate=Join-Path $workspace 'build/nether-g11a-snapshot-v1'
$utf8=New-Object Text.UTF8Encoding($false)
function Require([bool]$value,[string]$message){if(-not $value){throw $message}}
function Hash([string]$path){(Get-FileHash -LiteralPath $path -Algorithm SHA256).Hash.ToLowerInvariant()}
function ReadJson([string]$name){[IO.File]::ReadAllText((Join-Path $Evidence $name))|ConvertFrom-Json}
function SaveJson([string]$name,$value){[IO.File]::WriteAllText((Join-Path $Evidence $name),($value|ConvertTo-Json -Depth 50),$utf8)}
Require $ClientFramesReviewed.IsPresent 'Actual framebuffer inspection required before finalization'
foreach($name in @('main-complete-build','candidate-reservation-build','gametest-final','server-first','server-restart','server-final-runtime-restart','legacy-g10-control','client')){
 Require (([IO.File]::ReadAllText((Join-Path $Evidence ($name+'.log.exit.txt')))).Trim() -eq '0') ('Nonzero/missing exit '+$name)
}
$testLog=[IO.File]::ReadAllText((Join-Path $Evidence 'gametest-final.log'))
Require $testLog.Contains('All 242 required tests passed') 'Full required suite not green'
Require ([regex]::Matches($testLog,'NETHER_G11_GAME_PASS').Count -eq 5) 'Five G11 markers missing'
Require $testLog.Contains('structure blocks=1831776 crossingRegionBlocks=12 direct=46 connector=42 palacePoints=54') 'Real reservation geometry coverage missing'
$first=ReadJson 'patch-first.json';$restart=ReadJson 'patch-restart.json';$final=ReadJson 'patch-final-runtime-restart.json'
foreach($r in @($first,$restart,$final)){
 Require ($r.status -eq 'PASS' -and $r.saved -and $r.full_chunks -eq 185 -and $r.states_hashed -eq 12124160) 'Natural probe incomplete'
 Require ($r.block_state_digest -eq $first.block_state_digest) 'Natural restart drift'
}
$old=ReadJson 'legacy-g10-control.json'
Require ($old.status -eq 'PASS' -and $old.saved -and $old.restart -and $old.natural_starts -eq 16 -and $old.full_chunks -eq 1024) 'G10 control incomplete'
Require ($old.block_state_digest -eq 'b40320da29ba11f0ef98aca955b49f5632d4b787224d3322cd68cdf505d5ea3d') 'G10 original structure digest changed'
$sourceRoot=Join-Path $workspace 'build/nether-g10-snapshot-v2/build/nether-g10-run'
$oldSource=ReadJson 'legacy-g10-source-manifest.json'
foreach($r in $oldSource){Require ((Hash (Join-Path $sourceRoot $r.path)) -eq $r.sha256) ('Original G10 save changed '+$r.path)}
$protected=ReadJson 'protected-pre-g11-resources.json'
Require ($protected.Count -eq 97) 'Old resource inventory differs'
foreach($r in $protected){foreach($root in @($workspace,$candidate)){Require ((Hash (Join-Path $root $r.path)) -eq $r.sha256) ('Old resource changed '+$r.path)}}
$sourceRows=@(foreach($name in @('src','gradle','build.gradle','gradle.properties','settings.gradle','gradlew','gradlew.bat')){
 Get-ChildItem -LiteralPath (Join-Path $candidate $name) -File -Recurse | ForEach-Object {
  [ordered]@{path=$_.FullName.Substring($candidate.Length+1).Replace('\','/');sha256=(Hash $_.FullName)}
 }
})
SaveJson 'snapshot-source-manifest-final.json' $sourceRows
$before=ReadJson 'candidate-before-final.json';$afterServer=ReadJson 'candidate-after-server.json';$afterClient=ReadJson 'candidate-after-client.json'
Require ($before.digest -eq $afterServer.digest -and $before.digest -eq $afterClient.digest -and $before.count -eq 3273) 'Final runtime cohort drift'
foreach($r in $before.files){Require ((Hash (Join-Path $candidate $r.path)) -eq $r.sha256) ('Final runtime file changed '+$r.path)}
$delta=@(ReadJson 'reservation-test-only-runtime-delta.json')
Require ($delta.Count -eq 1 -and $delta[0].path.EndsWith('/NetherPatchGameTests.class')) 'Supplement changed production outputs'
$clientLog=[IO.File]::ReadAllText((Join-Path $Evidence 'client.log'))
Require ($clientLog.Contains('NETHER_G11_CLIENT_COMPLETE scenes=6 interactive=true') -and $clientLog.Contains('All dimensions are saved')) 'Client scenes or save incomplete'
$images=@(Get-ChildItem -LiteralPath (Join-Path $candidate 'build/nether-g11-run/screenshots') -Filter 'g11-*.png' -File)
Require ($images.Count -eq 6) 'Six native scene images required'
$screens=Join-Path $Evidence 'screenshots';[IO.Directory]::CreateDirectory($screens)|Out-Null
$screenRows=@(foreach($f in $images){Copy-Item -LiteralPath $f.FullName -Destination $screens;[ordered]@{file=$f.Name;sha256=(Hash $f.FullName)}})
SaveJson 'native-screenshot-manifest.json' $screenRows
$inputImages=@(Get-ChildItem -LiteralPath (Join-Path $candidate 'build/nether-g11-run/screenshots') -Filter '2026-*.png' -File)
$inputRows=@(foreach($f in $inputImages){Copy-Item -LiteralPath $f.FullName -Destination $screens;[ordered]@{file=$f.Name;sha256=(Hash $f.FullName)}})
SaveJson 'native-input-screenshot-manifest.json' $inputRows
$interaction=ReadJson 'client-planting-interaction.json'
Require ($interaction.reviewed -and $interaction.target.block -eq 'forbidden_hex:forbidden_hex_hellroot_crop' -and $interaction.target.age -eq 0) 'Client seed planting not reviewed'
Require (Test-Path -LiteralPath (Join-Path $screens $interaction.native_framebuffer)) 'Planting framebuffer missing'
$built=Join-Path $candidate 'build/libs/forbidden-hex-1.0.0.jar'
$jar=Join-Path $Evidence 'forbidden-hex-1.0.0-g11a-candidate.jar'
if(Test-Path -LiteralPath $jar){Require ((Hash $jar) -eq (Hash $built)) 'Existing archive differs'}else{Copy-Item -LiteralPath $built -Destination $jar}
$loc=ReadJson 'localization-qa.json';$requirements=ReadJson 'requirements-qa.json'
Require ($loc.issues.total_count -eq 0 -and $requirements.error_count -eq 0) 'Static QA errors'
$result=[ordered]@{
 schema_version=1;task_id='nether-ecology-design-2026-11-12';date='2026-11-13';stage='G11a';status='stage_verified_candidate';overall_task_status='in_progress';release_ready=$false
 settings='forbidden_hex:dual_layer_nether_g11_v1';biome_source='forbidden_hex:planned_nether_g08';normal_new_world_default=$true;new_runtime_dependencies=@()
 content=[ordered]@{versioned_custom_biomes=8;existing_herbs=@('hellroot','parasitic_vine','ember_moss','glint_weed');new_block_or_item_ids=0;vanilla_fungi_and_hanging_roots_reused=$true;minerals=@('existing sulfur ore','vanilla nether quartz ore','vanilla nether gold ore');lower_write_y=@(8,122);upper_write_y=@(128,255);single_feature_chunk_write_caps=@{floor=48;ceiling=24;mineral=60}}
 builds=[ordered]@{root_build_exit=0;candidate_build_exit=0;jar=$jar;jar_bytes=(Get-Item -LiteralPath $jar).Length;jar_sha256=(Hash $jar)}
 tests=[ordered]@{total=242;required_passed=242;failed=0;g11_passed=5;first_run_total=241;first_run_failed=1;first_failure='Invalid patch budget: constructor threw on codec partial value';config_fixed_run='241/241';production_fixture_writes=5337;zero_write_counterexamples=8;height_boundaries=256;real_t1_geometry_mask_blocks=1831776;cross_region_blocks=12;direct_candidates=46;connector_candidates=42;palace_boundary_points=54;historical_kick_failure_cause='unknown; passing now is not a fix claim'}
 server=[ordered]@{fresh_natural_full_chunks=185;states_hashed=12124160;block_state_digest=$first.block_state_digest;divider_columns=46735;natural_plant_support_checks=2317;new_patch_reservation_checks=2801;counts=$first.counts;sites=$first.sites;natural_first_save=$true;restart_equal=$true;final_runtime_restart_equal=$true;random_tick_speed=0;benchmark=$false;quartz_mushroom_counts_can_include_vanilla_neighbor_features=$true}
 legacy=[ordered]@{settings='forbidden_hex:dual_layer_nether_g10_v1';full_chunks=1024;natural_starts=16;program_states=5249920;block_state_digest=$old.block_state_digest;saved=$true;original_world_files_unchanged=$oldSource.Count;protected_original_resources=$protected.Count}
 client=[ordered]@{exit_code=0;scenes=6;native_framebuffer_images=$screenRows;frames_reviewed_by_root=$true;center_clear_scenes=5;ember_moss_scene='partial: plant at left edge, partly occluded';ordinary_input='F3/F2, movement, pause/resume, actual seed right-click, WM_CLOSE with all dimensions saved';input_framebuffers=$inputRows;actual_seed_planting=$interaction;camera_placements=6;server_digest_taken_before_client_planting=$true;new_plant_art_approved=$false;original_pause_value_restoration_observed=$false;world_switch_interruption_tested=$false}
 runtime_candidate=[ordered]@{root=$candidate;source_files=$sourceRows.Count;output_count=$before.count;digest=$before.digest;final_before_after_server_client_equal=$true;pre_supplement_output_digest=(ReadJson 'candidate-pre-reservation-test.json').digest;only_changed_runtime_file_during_supplement=$delta[0].path;natural_production_outputs_unchanged_across_supplement=$true;source_manifest='snapshot-source-manifest-final.json'}
 static_qa=[ordered]@{localization_status=$loc.status;localization_issues=0;requirements_status=$requirements.status;requirements_errors=0;runtime_evidence_verified_by_mcp=$false}
 not_completed=@('G11b: original five vanilla lower biome relative feature height anchors','New species textures/forms, trees and complete food loop','Ember gem item/ore/block and residents/trade economy','New animals, village templates and persistent populations','Real palace source import/entrance/support/air mask and Boss','Complete G12 survival/death/End-return/multiplayer/shader matrix','G13 generation/tick/frame-time/memory benchmarks','All first-generation chunk orders and running reload races','Actual 30-minute herb growth rates and mature farming balance')
}
SaveJson 'final-validation.json' $result
$summaryPath=[IO.Path]::GetFullPath($SummaryOutput)
Require ([IO.Path]::GetDirectoryName($summaryPath) -eq [IO.Path]::GetFullPath((Split-Path $Evidence -Parent))) 'Summary must stay in the plan directory'
[IO.File]::WriteAllText($summaryPath,($result|ConvertTo-Json -Depth 50),$utf8)
Require ((Hash $summaryPath) -eq (Hash (Join-Path $Evidence 'final-validation.json'))) 'Summary bytes differ from final evidence'
[pscustomobject]@{status=$result.status;tests='242/242';full_chunks=185;jar_sha256=$result.builds.jar_sha256;output_digest=$before.digest;old_resources=$protected.Count;original_save_files=$oldSource.Count} | ConvertTo-Json -Compress
