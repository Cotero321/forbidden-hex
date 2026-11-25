param([Parameter(Mandatory=$true)][string]$Evidence,[Parameter(Mandatory=$true)][string]$Name,[ValidatePattern('^v[0-9]+$')][string]$Version='v3')
$ErrorActionPreference='Stop'
$workspace=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..')).TrimEnd('\','/')
$candidate=Join-Path $workspace ('build/nether-g11c-snapshot-'+$Version)
$rows=@(foreach($part in @('build/classes/java/main','build/resources/main')){
 Get-ChildItem -LiteralPath (Join-Path $candidate $part) -File -Recurse | ForEach-Object {
  [pscustomobject]@{path=$_.FullName.Substring($candidate.Length+1).Replace('\','/');sha256=(Get-FileHash -LiteralPath $_.FullName).Hash.ToLowerInvariant()}
 }
})|Sort-Object path
$utf8=New-Object Text.UTF8Encoding($false)
$text=(@($rows|ForEach-Object {$_.path+' '+$_.sha256}) -join "`n")+"`n"
$sha=[Security.Cryptography.SHA256]::Create()
try{$digest=([BitConverter]::ToString($sha.ComputeHash($utf8.GetBytes($text)))).Replace('-','').ToLowerInvariant()}finally{$sha.Dispose()}
$result=[ordered]@{count=$rows.Count;digest=$digest;algorithm='UTF8 sorted relative-path SPACE sha256 LF, final LF';files=$rows}
[IO.File]::WriteAllText((Join-Path $Evidence $Name),($result|ConvertTo-Json -Depth 5),$utf8)
Write-Output ('Runtime outputs='+$rows.Count+' digest='+$digest)
