param([Parameter(Mandatory=$true)][string]$Evidence,[Parameter(Mandatory=$true)][string]$SummaryOutput)
$ErrorActionPreference='Stop'
$workspace=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..')).TrimEnd('\','/')
$candidate=Join-Path $workspace 'build/nether-g11c-snapshot-v3'
$utf8=New-Object Text.UTF8Encoding($false)
function ReadJson([string]$path){[IO.File]::ReadAllText($path)|ConvertFrom-Json}
function Require([bool]$value,[string]$message){if(-not $value){throw $message}}
$first=ReadJson (Join-Path $Evidence 'patch-first.json')
$restart=ReadJson (Join-Path $Evidence 'patch-restart.json')
$before=ReadJson (Join-Path $Evidence 'candidate-during-first-server.json')
$after=ReadJson (Join-Path $Evidence 'candidate-after-server.json')
$source=ReadJson (Join-Path $Evidence 'snapshot-v3-source-manifest.json')
$protected=ReadJson (Join-Path $Evidence 'protected-worldgen-before.json')
foreach($r in @($first,$restart)){
 Require ($r.status -eq 'PASS' -and $r.saved -and $r.new_species -and -not $r.new_currency) 'Natural probe incomplete'
 Require ($r.full_chunks -eq 269 -and $r.states_hashed -eq 17629184) 'Unexpected natural coverage'
 Require ($r.block_state_digest -eq $first.block_state_digest) 'Restart drift'
}
Require ($before.count -eq $after.count -and $before.digest -eq $after.digest) 'Runtime output drift'
foreach($row in $source){Require ((Get-FileHash -LiteralPath (Join-Path $candidate $row.path)).Hash.ToLowerInvariant() -eq $row.sha256) ('Source changed '+$row.path)}
foreach($row in $protected){Require ((Get-FileHash -LiteralPath (Join-Path $candidate $row.path)).Hash.ToLowerInvariant() -eq $row.sha256) ('Legacy resource changed '+$row.path)}
$log=[IO.File]::ReadAllText((Join-Path $Evidence 'gametest-v2.log'))
Require ($log.Contains('262 GAME TESTS COMPLETE') -and $log.Contains('1 required tests failed') -and ([regex]::Matches($log,'NETHER_G11C_GAME_PASS').Count -eq 4)) 'Suite result not as recorded'
Require ([IO.File]::ReadAllText((Join-Path $Evidence 'build-v3.log')).Contains('BUILD SUCCESSFUL')) 'Build missing'
$textures=@('duskroot_log','duskroot_log_top','stripped_duskroot_log','duskroot_planks','duskroot_foliage','duskroot_sapling','ash_grass','soul_bell','sulfur_bloom')
$missing=@($textures|Where-Object {-not(Test-Path -LiteralPath (Join-Path $candidate "src/main/resources/assets/forbidden_hex/textures/block/$_.png"))})
Require ($missing.Count -eq 9) 'Art state changed; reassess before reporting'
$summary=[ordered]@{
 task_id='nether-ecology-design-2026-11-12';stage='G11c';status='code_and_dedicated_server_verified_art_pending';overall_task_status='in_progress';release_ready=$false
 recorded_utc=(Get-Date).ToUniversalTime().ToString('o');settings='forbidden_hex:dual_layer_nether_g11c_v1';normal_new_world_default_implemented=$true;existing_saved_generators_migrated=$false
 content=[ordered]@{blocks=8;planned_textures=9;exported_textures=0;missing_png=$missing;additional_runtime_dependencies=@();food_currency_residents_trade_implemented=$false}
 candidate=[ordered]@{root=$candidate;source_files=$source.Count;runtime_outputs=$after.count;runtime_digest=$after.digest;runtime_baseline_timing='during first server, after startup';legacy_worldgen_unchanged=$protected.Count;gameplay_changes_after_v2_tests=0;v2_to_v3_delta='opt-in NetherPatchServerProbe.java/class only'}
 build=[ordered]@{v2='PASS';v3='PASS';first_v1='compileJava PASS, processResources FAIL duplicate tags';first_v2='owned daemon stopped during HTTPS environment check; retry with timeouts PASS'}
 tests=[ordered]@{total=262;passed=261;required_failed=1;g11c_passed=4;failure='kickDoesNotHitEscapedTarget';failure_root_cause='unknown';related_boss_source_same_as_g11b=$true;four_seed_tree_log_writes=73;four_seed_flora_writes=477;tree_plan_seeds=32;connected_leaves=2144;leaf_drop_trials=2048;sapling_drops=118;stick_drops=41;test_exit=1}
 natural=[ordered]@{first='PASS';restart='PASS';saved_both=$true;process_exit_both=0;full_chunks=$first.full_chunks;sites=$first.sites.Count;states_hashed=$first.states_hashed;divider_columns=$first.divider_columns;plant_support_checks=$first.natural_plant_support_checks;reservation_checks=$first.new_patch_reservation_checks;counts=$first.counts;block_state_digest=$first.block_state_digest;performance_benchmark=$false}
 art=[ordered]@{native='not_created';png='not_exported';visual='not_checked';blocker='external active unsaved Aseprite document; async instance ownership question pending';grid_json_is_art=$false}
 client=[ordered]@{candidate_started=$false;interactive_validation='not_checked';reason='art pending and another client/session active; did not claim existing user client as candidate validation'}
 limitations=@('Full GameTest suite has one required failure; no release acceptance','Probe skips noncustom biome states; PASS is not proof against all misplaced vegetation in vanilla areas','Sampled chunks/seeds only; no universal vanilla Feature final-write mask','No G13 performance, full multiplayer or shader matrix','All nine new texture PNGs absent; build is not art/client acceptance','Candidate includes other task contents present at v2 freeze')
}
[IO.File]::WriteAllText($SummaryOutput,($summary|ConvertTo-Json -Depth 30),$utf8)
Write-Output 'G11c progress recorded as partial; art/client/full-suite gaps retained'
