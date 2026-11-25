param([Parameter(Mandatory=$true)][string]$Evidence,[string]$Version='v2')
$ErrorActionPreference='Stop'
$workspace=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..')).TrimEnd('\','/')
$candidate=[IO.Path]::GetFullPath((Join-Path $workspace ("build/nether-g11c-snapshot-"+$Version)))
if(-not $candidate.StartsWith($workspace+'\build\',[StringComparison]::OrdinalIgnoreCase)){throw 'Candidate outside build'}
if(Test-Path -LiteralPath $candidate){throw 'Candidate already exists'}
[IO.Directory]::CreateDirectory($candidate) | Out-Null
foreach($name in @('src','gradle','build.gradle','gradle.properties','settings.gradle','gradlew','gradlew.bat')){
 Copy-Item -LiteralPath (Join-Path $workspace $name) -Destination $candidate -Recurse
}
$rows=@(foreach($name in @('src','gradle','build.gradle','gradle.properties','settings.gradle','gradlew','gradlew.bat')){
 Get-ChildItem -LiteralPath (Join-Path $candidate $name) -File -Recurse | ForEach-Object {
  [ordered]@{path=$_.FullName.Substring($candidate.Length+1).Replace('\','/');sha256=(Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash.ToLowerInvariant()}
 }
})
$utf8=New-Object Text.UTF8Encoding($false)
[IO.File]::WriteAllText((Join-Path $Evidence ("snapshot-"+$Version+"-source-manifest.json")),($rows|ConvertTo-Json -Depth 5),$utf8)
$run=Join-Path $candidate 'build/nether-g11-run'
[IO.Directory]::CreateDirectory($run) | Out-Null
[IO.File]::WriteAllText((Join-Path $run 'eula.txt'),"eula=true`n",$utf8)
$properties=@'
level-name=saves/nether_g11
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
Write-Output ('Frozen G11c sources='+$rows.Count)
