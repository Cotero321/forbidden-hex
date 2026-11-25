param([Parameter(Mandatory=$true)][string]$Evidence)
$ErrorActionPreference='Stop'
$workspace=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..')).TrimEnd('\','/')
$baseline=Join-Path $workspace 'build/nether-g11c-snapshot-v2'
$candidate=Join-Path $workspace 'build/nether-g11c-snapshot-v3'
if(Test-Path -LiteralPath $candidate){throw 'Candidate already exists'}
[IO.Directory]::CreateDirectory($candidate)|Out-Null
$inputs=@('src','gradle','build.gradle','gradle.properties','settings.gradle','gradlew','gradlew.bat')
foreach($name in $inputs){Copy-Item -LiteralPath (Join-Path $baseline $name) -Destination $candidate -Recurse}
# Only this probe changed after v2. Do not import unrelated concurrent workspace edits.
$probe='src/main/java/com/example/akaishi/forbidden/forge/nether/NetherPatchServerProbe.java'
Copy-Item -LiteralPath (Join-Path $workspace $probe) -Destination (Join-Path $candidate $probe)
$rows=@(foreach($name in $inputs){Get-ChildItem -LiteralPath (Join-Path $candidate $name) -File -Recurse|ForEach-Object {
 [ordered]@{path=$_.FullName.Substring($candidate.Length+1).Replace('\','/');sha256=(Get-FileHash -LiteralPath $_.FullName).Hash.ToLowerInvariant()}
}})
$utf8=New-Object Text.UTF8Encoding($false)
[IO.File]::WriteAllText((Join-Path $Evidence 'snapshot-v3-source-manifest.json'),($rows|ConvertTo-Json -Depth 5),$utf8)
$run=Join-Path $candidate 'build/nether-g11-run'
[IO.Directory]::CreateDirectory($run)|Out-Null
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
Write-Output ('Frozen G11c v3 from v2 plus one probe; sources='+$rows.Count)
