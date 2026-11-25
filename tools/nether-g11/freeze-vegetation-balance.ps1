param([Parameter(Mandatory=$true)][string]$Evidence,[ValidatePattern('^v[0-9]+$')][string]$Version='v4',[ValidatePattern('^v[0-9]+$')][string]$BaseVersion='v3')
$ErrorActionPreference='Stop'
$workspace=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..')).TrimEnd('\','/')
$baseline=Join-Path $workspace ('build/nether-g11c-snapshot-'+$BaseVersion)
$candidate=Join-Path $workspace ('build/nether-g11c-snapshot-'+$Version)
if(Test-Path -LiteralPath $candidate){throw 'Candidate already exists'}
[IO.Directory]::CreateDirectory($candidate)|Out-Null
$inputs=@('src','gradle','build.gradle','gradle.properties','settings.gradle','gradlew','gradlew.bat')
foreach($name in $inputs){Copy-Item -LiteralPath (Join-Path $baseline $name) -Destination $candidate -Recurse}
$overrides=@(
 'src/main/java/com/example/akaishi/forbidden/nether/worldgen/LayeredNetherPatchFeature.java',
 'src/main/java/com/example/akaishi/forbidden/nether/worldgen/NetherVegetationFeature.java',
 'src/main/java/com/example/akaishi/forbidden/forge/nether/NetherPatchGameTests.java',
 'src/main/java/com/example/akaishi/forbidden/forge/nether/NetherVegetationGameTests.java',
 'src/main/java/com/example/akaishi/forbidden/forge/nether/NetherPatchServerProbe.java',
 'src/main/java/com/example/akaishi/forbidden/forge/nether/NetherPatchClientReview.java'
)
foreach($path in $overrides){Copy-Item -LiteralPath (Join-Path $workspace $path) -Destination (Join-Path $candidate $path)}
$rows=@(foreach($name in $inputs){Get-ChildItem -LiteralPath (Join-Path $candidate $name) -File -Recurse|ForEach-Object {
 [ordered]@{path=$_.FullName.Substring($candidate.Length+1).Replace('\','/');sha256=(Get-FileHash -LiteralPath $_.FullName).Hash.ToLowerInvariant()}
}})
$utf8=New-Object Text.UTF8Encoding($false)
[IO.File]::WriteAllText((Join-Path $Evidence ('snapshot-'+$Version+'-source-manifest.json')),($rows|ConvertTo-Json -Depth 5),$utf8)
$run=Join-Path $candidate 'build/nether-g11-run'
[IO.Directory]::CreateDirectory($run)|Out-Null
[IO.File]::WriteAllText((Join-Path $run 'eula.txt'),"eula=true`n",$utf8)
Copy-Item -LiteralPath (Join-Path $baseline 'build/nether-g11-run/server.properties') -Destination (Join-Path $run 'server.properties')
$test=Join-Path $candidate 'build/ore-gametest-run'
[IO.Directory]::CreateDirectory($test)|Out-Null
[IO.File]::WriteAllText((Join-Path $test 'eula.txt'),"eula=true`n",$utf8)
Write-Output ('Frozen G11c '+$Version+': '+$BaseVersion+' plus six explicit source overrides, files='+$rows.Count)
