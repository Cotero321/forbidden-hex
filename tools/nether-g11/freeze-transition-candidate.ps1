param([Parameter(Mandatory=$true)][string]$Evidence)
$ErrorActionPreference='Stop'
$workspace=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..')).TrimEnd('\','/')
$candidate=Join-Path $workspace 'build/nether-g11f-snapshot-v1'
$baseline=Join-Path $Evidence 'baseline'
if(Test-Path -LiteralPath $candidate){throw 'F candidate already exists'}
if(Test-Path -LiteralPath $baseline){throw 'F baseline already exists'}
[IO.Directory]::CreateDirectory($Evidence)|Out-Null
[IO.Directory]::CreateDirectory($candidate)|Out-Null
[IO.Directory]::CreateDirectory($baseline)|Out-Null
$parts=@('src','gradle','build.gradle','gradle.properties','settings.gradle','gradlew','gradlew.bat')
foreach($name in $parts){
 Copy-Item -LiteralPath (Join-Path $workspace $name) -Destination $candidate -Recurse
 Copy-Item -LiteralPath (Join-Path $workspace $name) -Destination $baseline -Recurse
}
$rows=@(foreach($name in $parts){
 Get-ChildItem -LiteralPath (Join-Path $candidate $name) -File -Recurse | ForEach-Object {
  $relative=$_.FullName.Substring($candidate.Length+1).Replace('\','/')
  $digest=(Get-FileHash -LiteralPath $_.FullName).Hash.ToLowerInvariant()
  if((Get-FileHash -LiteralPath (Join-Path $baseline $relative)).Hash.ToLowerInvariant() -ne $digest){throw ('Baseline differs '+$relative)}
  if((Get-FileHash -LiteralPath (Join-Path $workspace $relative)).Hash.ToLowerInvariant() -ne $digest){throw ('Root changed during freeze '+$relative)}
  [ordered]@{path=$relative;sha256=$digest}
 }
})
$utf8=New-Object Text.UTF8Encoding($false)
[IO.File]::WriteAllText((Join-Path $Evidence 'snapshot-source-manifest.json'),($rows|ConvertTo-Json -Depth 4),$utf8)
$run=Join-Path $candidate 'build/nether-g11-run'
[IO.Directory]::CreateDirectory($run)|Out-Null
[IO.File]::WriteAllText((Join-Path $run 'eula.txt'),"eula=true`n",$utf8)
$properties=@'
level-name=saves/nether_g11f
level-seed=20261112
level-type=minecraft:normal
max-tick-time=-1
online-mode=false
simulation-distance=3
view-distance=3
server-port=25567
spawn-protection=0
gamemode=creative
difficulty=peaceful
allow-flight=true
sync-chunk-writes=true
'@
[IO.File]::WriteAllText((Join-Path $run 'server.properties'),$properties,$utf8)
Write-Output ('Frozen F sources='+$rows.Count+' candidate='+$candidate)
