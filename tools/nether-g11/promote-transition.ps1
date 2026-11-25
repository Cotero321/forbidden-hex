param([Parameter(Mandatory=$true)][string]$Evidence,[Parameter(Mandatory=$true)][string]$Baseline,[switch]$Apply)
$ErrorActionPreference='Stop'
$root=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..')).TrimEnd('\','/')
 $base=[IO.Path]::GetFullPath($Baseline)
$candidate=Join-Path $root 'build/nether-g11f-snapshot-v1'
$utf8=New-Object Text.UTF8Encoding($false)
function Hash([string]$Path){if(Test-Path -LiteralPath $Path){return (Get-FileHash -LiteralPath $Path).Hash.ToLowerInvariant()};return $null}
$plan=@()
foreach($file in Get-ChildItem -LiteralPath (Join-Path $candidate 'src') -File -Recurse){
 $rel=$file.FullName.Substring($candidate.Length+1).Replace('\','/')
 $before=Hash (Join-Path $base $rel)
 $final=Hash $file.FullName
 if($before -eq $final){continue}
 $target=Join-Path $root $rel
 $current=Hash $target
 if($current -eq $final){continue}
 $bytes=[IO.File]::ReadAllBytes($file.FullName)
 $mode='copy_verified_candidate'
 if($rel -match '/lang/(en_us|zh_cn)\.json$'){
  $old=Get-Content -Raw -Encoding UTF8 -LiteralPath (Join-Path $base $rel)|ConvertFrom-Json
  $new=Get-Content -Raw -Encoding UTF8 -LiteralPath $file.FullName|ConvertFrom-Json
  $text=[IO.File]::ReadAllText($target)
  $live=$text|ConvertFrom-Json
  $lines=@()
  foreach($key in $new.PSObject.Properties.Name){
   if($new.$key -eq $old.$key){continue}
   if($null -ne $live.$key -and $live.$key -ne $old.$key -and $live.$key -ne $new.$key){throw ('Language conflict '+$key)}
   if($live.$key -eq $new.$key){continue}
   if($null -ne $live.$key){throw ('Existing language change needs explicit merge '+$key)}
   $lines+=('  '+(ConvertTo-Json -Compress -InputObject $key)+': '+(ConvertTo-Json -Compress -InputObject $new.$key))
  }
  if($lines.Count){
   $end=$text.LastIndexOf('}')
   if($end -lt 0){throw 'Invalid language object'}
   $text=$text.Substring(0,$end).TrimEnd()+",`n"+($lines -join ",`n")+"`n}`n"
  }
  $merged=$text|ConvertFrom-Json
  foreach($key in $live.PSObject.Properties.Name){if($merged.$key -ne $live.$key){throw ('Unrelated language changed '+$key)}}
  $bytes=$utf8.GetBytes($text)
  $mode='merge_new_language_keys_preserving_current_text'
 }elseif($current -ne $before){throw ('Root changed since baseline; explicit merge required '+$rel)}
 $plan+= [pscustomobject]@{path=$rel;before=$current;candidate=$final;mode=$mode;bytes=$bytes}
}
$rows=@($plan|Select-Object path,before,candidate,mode)
[IO.File]::WriteAllText((Join-Path $Evidence 'root-promotion-plan.json'),($rows|ConvertTo-Json -Depth 5),$utf8)
if(!$Apply){Write-Output ('Dry-run: '+$plan.Count+' scoped files; no unresolved conflicts');return}
# Check every target again before the first write. Backups are task-local, never whole-tree replacement.
foreach($item in $plan){if((Hash (Join-Path $root $item.path)) -ne $item.before){throw ('Concurrent target edit '+$item.path)}}
$backup=Join-Path $Evidence ('root-before-promotion-'+[DateTime]::UtcNow.ToString('yyyyMMddTHHmmss'))
foreach($item in $plan){
 $target=Join-Path $root $item.path
 if((Hash $target) -ne $item.before){throw ('Concurrent target edit '+$item.path)}
 if($null -ne $item.before){$saved=Join-Path $backup $item.path;[IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($saved))|Out-Null;Copy-Item -LiteralPath $target -Destination $saved}
 [IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($target))|Out-Null
 [IO.File]::WriteAllBytes($target,$item.bytes)
}
$result=@(foreach($item in $plan){[pscustomobject]@{path=$item.path;before=$item.before;after=(Hash (Join-Path $root $item.path));candidate=$item.candidate;mode=$item.mode}})
[IO.File]::WriteAllText((Join-Path $Evidence 'root-promotion-result.json'),($result|ConvertTo-Json -Depth 5),$utf8)
Write-Output ('Promoted '+$plan.Count+' files; preserved other task edits and saved prior target bytes')
