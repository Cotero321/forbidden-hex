param([Parameter(Mandatory=$true)][string]$Evidence)
$ErrorActionPreference='Stop'
$workspace=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..')).TrimEnd('\','/')
$candidate=[IO.Path]::GetFullPath((Join-Path $workspace 'build/nether-g11a-snapshot-v1'))
if(-not $candidate.StartsWith($workspace+'\build\',[StringComparison]::OrdinalIgnoreCase)){throw 'Candidate outside build'}
if(Test-Path -LiteralPath $candidate){throw 'Candidate already exists; do not overwrite a frozen candidate'}
New-Item -ItemType Directory -Path $candidate | Out-Null
foreach($name in @('src','gradle','build.gradle','gradle.properties','settings.gradle','gradlew','gradlew.bat')){
 Copy-Item -LiteralPath (Join-Path $workspace $name) -Destination $candidate -Recurse
}
$rows=@(foreach($name in @('src','gradle','build.gradle','gradle.properties','settings.gradle','gradlew','gradlew.bat')){
 Get-ChildItem -LiteralPath (Join-Path $candidate $name) -File -Recurse | ForEach-Object {
  [ordered]@{path=$_.FullName.Substring($candidate.Length+1).Replace('\','/');sha256=(Get-FileHash -LiteralPath $_.FullName -Algorithm SHA256).Hash.ToLowerInvariant()}
 }
})
[IO.File]::WriteAllText((Join-Path $Evidence 'snapshot-source-manifest.json'),($rows|ConvertTo-Json -Depth 5),(New-Object Text.UTF8Encoding($false)))
$run=Join-Path $candidate 'build/nether-g11-run'
New-Item -ItemType Directory -Path $run -Force | Out-Null
$settings=@'
eula=true
'@
[IO.File]::WriteAllText((Join-Path $run 'eula.txt'),$settings)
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
[IO.File]::WriteAllText((Join-Path $run 'server.properties'),$properties)
Write-Output ('Frozen candidate sources='+$rows.Count+' root='+$candidate)
