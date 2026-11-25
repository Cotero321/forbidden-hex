param(
 [Parameter(Mandatory=$true)][string]$Evidence,
 [Parameter(Mandatory=$true)][int]$ProcessId,
 [ValidateSet('Capture','Escape','Move','Debug','HideHud','Screenshot','Click','Close','FlyUp','Inventory','Chat','Text','Use','PickSlotOne','SelectAll','FocusPause')][string]$Action='Capture',
 [int]$X=0,[int]$Y=0,[string]$Text=''
)
$ErrorActionPreference='Stop'
Add-Type -AssemblyName System.Drawing
Add-Type @'
using System;
using System.Runtime.InteropServices;
public static class GroundcoverWindow {
 [StructLayout(LayoutKind.Sequential)] public struct Rect { public int Left,Top,Right,Bottom; }
 [DllImport("user32.dll")] public static extern bool GetWindowRect(IntPtr h,out Rect r);
 [DllImport("user32.dll")] public static extern bool GetClientRect(IntPtr h,out Rect r);
 [DllImport("user32.dll")] public static extern bool ShowWindow(IntPtr h,int n);
 [DllImport("user32.dll")] public static extern bool SetForegroundWindow(IntPtr h);
 [DllImport("user32.dll")] public static extern IntPtr GetForegroundWindow();
 [DllImport("user32.dll")] public static extern bool PostMessage(IntPtr h,uint m,IntPtr w,IntPtr l);
}
'@
$candidate=Join-Path ([IO.Path]::GetFullPath((Join-Path $PSScriptRoot '../..'))) 'build/nether-g11e-snapshot-v1'
$proc=Get-CimInstance Win32_Process -Filter "ProcessId=$ProcessId"
if(!$proc -or $proc.Name -ne 'java.exe' -or !$proc.CommandLine.Contains('nether-g11e-snapshot-v1')){throw 'Not the task-owned candidate client'}
$window=(Get-Process -Id $ProcessId).MainWindowHandle
if($window -eq [IntPtr]::Zero){throw 'No client window'}
[void][GroundcoverWindow]::ShowWindow($window,9)
[void](New-Object -ComObject WScript.Shell).AppActivate($ProcessId)
[void][GroundcoverWindow]::SetForegroundWindow($window)
Start-Sleep -Milliseconds 350
if([GroundcoverWindow]::GetForegroundWindow() -ne $window){throw 'Task client is not foreground; no input or desktop capture'}
function Send-Key([int]$Key,[int]$Scan,[int]$Hold=80){
 [void][GroundcoverWindow]::PostMessage($window,0x100,[IntPtr]$Key,[IntPtr]([long]$Scan*65536+1))
 Start-Sleep -Milliseconds $Hold
 [void][GroundcoverWindow]::PostMessage($window,0x101,[IntPtr]$Key,[IntPtr](3221225472+[long]$Scan*65536+1))
}
switch($Action){
 'Escape' {Send-Key 27 1}
 'Move' {Send-Key 87 17 450}
 'FlyUp' {Send-Key 32 57 1100}
 'Debug' {Send-Key 114 61}
 'HideHud' {Send-Key 112 59}
 'FocusPause' {
  [void][GroundcoverWindow]::PostMessage($window,0x100,[IntPtr]114,[IntPtr]3997697)
  Start-Sleep -Milliseconds 150
  Send-Key 80 25
  [void][GroundcoverWindow]::PostMessage($window,0x101,[IntPtr]114,[IntPtr]3225223169)
 }
 'Screenshot' {Send-Key 113 60}
 'Inventory' {Send-Key 69 18}
 'Text' {foreach($ch in $Text.ToCharArray()){[void][GroundcoverWindow]::PostMessage($window,0x102,[IntPtr][int]$ch,[IntPtr]1)}}
 'PickSlotOne' {Send-Key 49 2}
 'SelectAll' {
  [void][GroundcoverWindow]::PostMessage($window,0x100,[IntPtr]17,[IntPtr]1900545)
  Send-Key 65 30
  [void][GroundcoverWindow]::PostMessage($window,0x101,[IntPtr]17,[IntPtr]3223126017)
 }
 'Use' {
  [void][GroundcoverWindow]::PostMessage($window,0x204,[IntPtr]2,[IntPtr]1)
  Start-Sleep -Milliseconds 1900
  [void][GroundcoverWindow]::PostMessage($window,0x205,[IntPtr]::Zero,[IntPtr]1)
 }
 'Chat' {
  if(!$Text.StartsWith('/') -or $Text -match '[^\x20-\x7e]'){throw 'Only explicit ASCII fixture commands supported'}
  Send-Key 84 20
  Start-Sleep -Milliseconds 150
  foreach($ch in $Text.ToCharArray()){[void][GroundcoverWindow]::PostMessage($window,0x102,[IntPtr][int]$ch,[IntPtr]1)}
  Start-Sleep -Milliseconds 150
  Send-Key 13 28
 }
 'Close' {[void][GroundcoverWindow]::PostMessage($window,0x10,[IntPtr]::Zero,[IntPtr]::Zero);return}
 'Click' {
  $rect=New-Object GroundcoverWindow+Rect
  if(-not [GroundcoverWindow]::GetClientRect($window,[ref]$rect)){throw 'No client rectangle'}
  if($X -le 0 -or $Y -le 0 -or $X -ge $rect.Right -or $Y -ge $rect.Bottom){throw 'Click outside own client'}
  $point=[IntPtr]([long]$Y*65536+$X)
  [void][GroundcoverWindow]::PostMessage($window,0x200,[IntPtr]::Zero,$point)
  [void][GroundcoverWindow]::PostMessage($window,0x201,[IntPtr]1,$point)
  [void][GroundcoverWindow]::PostMessage($window,0x202,[IntPtr]::Zero,$point)
 }
}
Start-Sleep -Milliseconds 700
if([GroundcoverWindow]::GetForegroundWindow() -ne $window){throw 'Foreground changed; no desktop capture'}
$r=New-Object GroundcoverWindow+Rect
if(-not [GroundcoverWindow]::GetWindowRect($window,[ref]$r)){throw 'No window rectangle'}
$bitmap=[Drawing.Bitmap]::new($r.Right-$r.Left,$r.Bottom-$r.Top)
$graphics=[Drawing.Graphics]::FromImage($bitmap)
try {
 $graphics.CopyFromScreen($r.Left,$r.Top,0,0,$bitmap.Size)
 $output=Join-Path $Evidence ('client-'+$Action+'-'+[DateTimeOffset]::Now.ToUnixTimeMilliseconds()+'.png')
 $bitmap.Save($output,[Drawing.Imaging.ImageFormat]::Png)
 $output
} finally {$graphics.Dispose();$bitmap.Dispose()}
