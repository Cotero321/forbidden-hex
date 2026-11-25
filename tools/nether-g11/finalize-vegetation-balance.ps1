param([Parameter(Mandatory=$true)][string]$Evidence,[Parameter(Mandatory=$true)][string]$SummaryOutput)
$ErrorActionPreference='Stop'
$workspace=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..')).TrimEnd('\','/')
$candidate=Join-Path $workspace 'build/nether-g11c-snapshot-v5'
$utf8=New-Object Text.UTF8Encoding($false)
function ReadJson([string]$name){[IO.File]::ReadAllText((Join-Path $Evidence $name))|ConvertFrom-Json}
function Require([bool]$condition,[string]$message){if(-not $condition){throw $message}}
$old=ReadJson 'before-density-and-herbs.json';$first=ReadJson 'patch-first.json';$restart=ReadJson 'patch-restart.json'
$before=ReadJson 'candidate-before-natural.json';$after=ReadJson 'candidate-after-natural.json'
$source=ReadJson 'snapshot-v5-source-manifest.json'
$protected=ReadJson 'protected-worldgen-before.json'
foreach($r in @($first,$restart)){
 Require ($r.status -eq 'PASS' -and $r.saved -and $r.new_species) 'Natural probe incomplete'
 Require ($r.conversion_herb_species_checked -eq 13 -and $r.conversion_herb_states -eq 0) 'Conversion herb violation or missing coverage'
 Require ($r.full_chunks -eq 269 -and $r.states_hashed -eq 17629184 -and $r.sites.Count -eq 13) 'Natural coverage changed'
 Require ($r.block_state_digest -eq $first.block_state_digest) 'Restart block drift'
 foreach($property in $first.counts.PSObject.Properties){Require ($r.counts.($property.Name) -eq $property.Value) ('Restart count drift '+$property.Name)}
}
Require ($before.count -eq $after.count -and $before.digest -eq $after.digest) 'Runtime output drift'
foreach($row in $after.files){Require ((Get-FileHash -LiteralPath (Join-Path $candidate $row.path)).Hash.ToLowerInvariant() -eq $row.sha256) ('Runtime changed '+$row.path)}
foreach($row in $source){Require ((Get-FileHash -LiteralPath (Join-Path $candidate $row.path)).Hash.ToLowerInvariant() -eq $row.sha256) ('Source changed '+$row.path)}
foreach($row in $protected){Require ((Get-FileHash -LiteralPath (Join-Path $candidate $row.path)).Hash.ToLowerInvariant() -eq $row.sha256) ('Legacy resource changed '+$row.path)}
$testLog=[IO.File]::ReadAllText((Join-Path $Evidence 'build-and-gametest-v5.log'))
Require ($testLog.Contains('All 263 required tests passed') -and $testLog.Contains('BUILD SUCCESSFUL') -and ([regex]::Matches($testLog,'NETHER_G11C_GAME_PASS').Count -eq 5)) 'Tests/build incomplete'
$flowersBefore=$old.counts.soul_bell+$old.counts.sulfur_bloom
$flowersAfter=$first.counts.soul_bell+$first.counts.sulfur_bloom
Require ($first.counts.ash_grass -gt $old.counts.ash_grass -and $flowersAfter -lt $flowersBefore/10) 'Density correction not observed'
$summary=[ordered]@{
 task_id='nether-ecology-design-2026-11-12';stage='G11c_resource_and_grass_correction';recorded_utc=(Get-Date).ToUniversalTime().ToString('o')
 status='code_tests_and_sampled_dedicated_server_verified';overall_task_status='in_progress';release_ready=$false
 acquisition=[ordered]@{natural_conversion_herbs=@();conversion_species_checked=13;player_planted_blocks_recipes_growth_drops_preserved=$true;existing_world_cleanup=$false;correction_applies_to_new_chunks_including_old_g11_features=$true}
 distribution=[ordered]@{decorative_grass_attempts=40;grass_biomes=@('ashen_meadow','duskroot_woodland');resource_patch_probability_per_layer='1/8';resource_attempts_per_patch=3;patch_xz_bounds='3x3';patch_y_from_anchor=1;mushroom_probability='1/4';mushroom_attempts=2;mushroom_writes_per_layer_max=2;mushroom_total_max=4;tree_attempts=2}
 tests=[ordered]@{compileJava='PASS';build='PASS';game_test_total=263;required_passed=263;required_failed=0;g11c_passed=5;density_seeds=256;fixture_grass=9477;fixture_soul_bell=90;fixture_sulfur_bloom=176;upper_flower_chunks=32;lower_flower_chunks=32;conversion_crops=0;v4_also_passed=263;prior_v3_kick_failure='historical, root cause unknown; new full passes are not a proven cause fix'}
 natural=[ordered]@{first='PASS';restart='PASS';saved_both=$true;process_exit_both=0;full_chunks=$first.full_chunks;sites=$first.sites.Count;states_hashed=$first.states_hashed;block_state_digest=$first.block_state_digest;counts=$first.counts;conversion_states=0;zero_check_includes_sampled_vanilla_biomes=$true}
 comparison=[ordered]@{same_seed=20261112;same_selected_full_chunks=269;old_grass=$old.counts.ash_grass;new_grass=$first.counts.ash_grass;grass_increase_percent=[math]::Round(100.0*($first.counts.ash_grass-$old.counts.ash_grass)/$old.counts.ash_grass,2);old_resource_flowers=$flowersBefore;new_resource_flowers=$flowersAfter;flower_reduction_percent=[math]::Round(100.0*($flowersBefore-$flowersAfter)/$flowersBefore,2);old_conversion_crop_count=2757;new_conversion_crop_count=0;global_density_guarantee=$false}
 candidate=[ordered]@{root=$candidate;source_files=$source.Count;runtime_outputs=$after.count;runtime_digest=$after.digest;runtime_baseline='before natural server startup';old_worldgen_unchanged=$protected.Count;root_other_tasks_frozen_out=$true}
 art=[ordered]@{new_png_exported=0;new_png_pending=9;native_reopen='not_checked';visual='not_checked';editor='still pending instance ownership; untouched this correction'}
 client=[ordered]@{candidate_started=$false;ordinary_interactive='not_checked';upper_visual_barrenness='not_signed; requires final textures and actual world view'}
 limitations=@('Fixed seed and sampled chunks are not a global generation proof','Counts do not establish visual quality or eliminate all upper-layer barrenness','No performance, full multiplayer or shader matrix','Historical v3 kick failure cause remains unknown','Nine new textures and normal client validation pending; no release')
 lesson='FH-L027'
}
[IO.File]::WriteAllText($SummaryOutput,($summary|ConvertTo-Json -Depth 30),$utf8)
Write-Output ('Balance verified: conversion=0 grass='+$first.counts.ash_grass+' resource flowers='+$flowersAfter+' tests=263/263; art/client not signed')
