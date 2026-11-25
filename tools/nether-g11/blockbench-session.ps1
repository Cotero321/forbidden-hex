param([Parameter(Mandatory=$true)][string]$Evidence,[string]$ToolName,[string]$ArgumentsFile)
$ErrorActionPreference='Stop'
$uri='http://127.0.0.1:3000/bb-mcp'
$headers=@{Accept='application/json, text/event-stream'}
$utf8=New-Object Text.UTF8Encoding($false)
function Rpc($payload){
 $body=$payload|ConvertTo-Json -Depth 60 -Compress
 $response=Invoke-WebRequest -UseBasicParsing -Uri $uri -Method Post -Headers $headers -ContentType 'application/json' -Body ([Text.Encoding]::UTF8.GetBytes($body)) -TimeoutSec 45
 if($response.Headers['mcp-session-id']){$headers['mcp-session-id']=$response.Headers['mcp-session-id']}
 $raw=$response.Content
 if($response.RawContentStream -is [IO.MemoryStream]){$raw=[Text.Encoding]::UTF8.GetString($response.RawContentStream.ToArray())}
 if($raw -is [byte[]]){$raw=[Text.Encoding]::UTF8.GetString($raw)}
 if([string]::IsNullOrWhiteSpace($raw)){return $null}
 if($raw.TrimStart().StartsWith('{')){return ($raw|ConvertFrom-Json)}
 $found=@($raw -split "`n"|Where-Object {$_.StartsWith('data:')}|ForEach-Object {$_.Substring(5).Trim()}|Where-Object {$_}|ForEach-Object {$_|ConvertFrom-Json})
 if(!$found.Count){throw ('Unexpected MCP response '+$raw.Substring(0,[Math]::Min(200,$raw.Length)))}
 return $found[-1]
}
[IO.Directory]::CreateDirectory($Evidence)|Out-Null
$hello=Rpc @{jsonrpc='2.0';id=1;method='initialize';params=@{protocolVersion='2024-11-05';capabilities=@{};clientInfo=@{name='forbidden-hex-g11d';version='1'}}}
if($hello.error){throw ($hello.error|ConvertTo-Json -Compress)}
[void](Rpc @{jsonrpc='2.0';method='notifications/initialized'})
if(!$ToolName){
 $list=Rpc @{jsonrpc='2.0';id=2;method='tools/list';params=@{}}
 [IO.File]::WriteAllText((Join-Path $Evidence 'blockbench-tools-current.json'),($list|ConvertTo-Json -Depth 60),$utf8)
 $list.result.tools|Where-Object {$_.name -match 'project|cube|texture|export|camera|screenshot|capabilit|dialog|action|checkpoint'}|ForEach-Object {$_.name}
}else{
 $arguments=@{}
 if($ArgumentsFile){$arguments=[IO.File]::ReadAllText($ArgumentsFile)|ConvertFrom-Json}
 $result=Rpc @{jsonrpc='2.0';id=2;method='tools/call';params=@{name=$ToolName;arguments=$arguments}}
 $stamp=[DateTime]::UtcNow.ToString('yyyyMMddTHHmmssfff')
 $out=Join-Path $Evidence ($stamp+'-'+$ToolName+'.json')
 [IO.File]::WriteAllText($out,($result|ConvertTo-Json -Depth 60),$utf8)
 Write-Output ('Evidence '+$out)
 if($result.error){$result.error|ConvertTo-Json -Depth 15 -Compress}
 elseif($result.result.structuredContent){$result.result.structuredContent|ConvertTo-Json -Depth 25 -Compress}
 else{$result.result|ConvertTo-Json -Depth 25 -Compress}
}
