param(
 [Parameter(Mandatory=$true)][ValidateSet('Build','GameTests','Server','Client','RootBuild')][string]$Stage,
 [Parameter(Mandatory=$true)][string]$Log
)
$ErrorActionPreference='Stop'
$workspace=[IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..')).TrimEnd('\','/')
$candidate=Join-Path $workspace 'build/nether-g11f-snapshot-v1'
$working=if($Stage -eq 'RootBuild'){$workspace}else{$candidate}
if(Test-Path -LiteralPath $Log){throw 'Log already exists; use a new evidence path'}
$owned=@(Get-CimInstance Win32_Process | Where-Object {$_.Name -match '^java(w)?\.exe$' -and $_.CommandLine.Contains('nether-g11f-snapshot-v1')})
if($owned.Count){throw 'F Java process is already running; no output rewrite or duplicate launch'}
$env:JAVA_HOME='C:/Program Files/Eclipse Adoptium/jdk-17.0.21.9-hotspot'
$env:GRADLE_USER_HOME=Join-Path $workspace '.gradle-home'
$env:PATH=$env:JAVA_HOME+'/bin;'+$env:PATH
$gradleArguments=@('--offline','--no-daemon','--console=plain','-Dsun.net.client.defaultConnectTimeout=15000','-Dsun.net.client.defaultReadTimeout=30000')
switch($Stage){
 'Build' {$gradleArguments+=@('compileJava','build')}
 'RootBuild' {$gradleArguments+=@('compileJava','build')}
 'GameTests' {$gradleArguments+='runGameTestServer'}
 'Server' {$gradleArguments+=@('-PnetherPatchProbe','runServer')}
 'Client' {$gradleArguments+='runClient'}
}
Push-Location -LiteralPath $working
try {
 $ErrorActionPreference='Continue'
 & (Join-Path $working 'gradlew.bat') @gradleArguments *> $Log
 $code=$LASTEXITCODE
 $ErrorActionPreference='Stop'
 Write-Output ('Stage='+$Stage+' native_exit='+$code+' log='+$Log)
 exit $code
} finally {Pop-Location}
