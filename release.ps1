param([switch]$Online)
$ErrorActionPreference='Stop'
$root=$PSScriptRoot
Set-Location $root
if(!$env:BILLING_PYTHON){$env:BILLING_PYTHON=(Resolve-Path ../../.tools/python-3.14/python.exe).Path}
$src=@(git -c core.quotepath=false ls-files --cached --others --exclude-standard -- .)
if($LASTEXITCODE -or !$src -or ($src -match '(^|/)(\.runtime|\.release|target|\.env|secrets)(/|$)|\.(log|err|key|pem|pfx|jar|exe)$')){throw 'Unsafe source list'}
$base=New-Item -ItemType Directory (Join-Path $root ('.release/'+[guid]::NewGuid().ToString('N').Substring(0,7)))
$copy=New-Item -ItemType Directory (Join-Path $base.FullName ('Test '+[char]233))
function Measure-Source($folder){
 foreach($f in $src){(Get-FileHash -LiteralPath (Join-Path $folder $f)).Hash+"  $f"}
}
function Invoke-Step($label,$exe,[string[]]$options){
 $timer=[Diagnostics.Stopwatch]::StartNew()
 & $exe @options *> "$($base.FullName)/$label.log"
 $code=$LASTEXITCODE
 $summary="$label $exe $options exit=$code seconds=$($timer.Elapsed.TotalSeconds)"
 $summary | Add-Content "$($base.FullName)/steps.txt"
 Write-Output $summary
 if($code){Get-Content "$($base.FullName)/$label.log" -Tail 12; throw $label}
}
Write-Output $base.Name
$before=Measure-Source $root
$before | Set-Content "$($base.FullName)/before.sha256" -Encoding ascii
foreach($f in $src){
 $dest=Join-Path $copy.FullName $f
 [IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($dest)) | Out-Null
 [IO.File]::Copy((Join-Path $root $f),$dest)
}
if(Compare-Object $before (Measure-Source $copy.FullName)){throw 'Export mismatch'}
Set-Location $copy.FullName
if(!$Online){
 foreach($entry in Get-Content artifacts.lock){
  $f='.runtime/'+$entry.Substring(65)
  $dest=Join-Path $pwd.Path $f
  [IO.Directory]::CreateDirectory([IO.Path]::GetDirectoryName($dest)) | Out-Null
  [IO.File]::Copy((Join-Path $root $f),$dest)
 }
}
Invoke-Step setup .\setup.bat @(if(!$Online){'offline'})
Invoke-Step fast .\verify.bat @('fast')
Invoke-Step full .\verify.bat @('full')
Invoke-Step launcher powershell @('-NoProfile','-ExecutionPolicy','Bypass','-File','probe.ps1','-Capture','target')
$after=Measure-Source $pwd.Path
$after | Set-Content "$($base.FullName)/after.sha256" -Encoding ascii
if((Compare-Object $before $after) -or (Compare-Object $before (Measure-Source $root))){throw 'Source changed'}
Add-Type -AssemblyName System.IO.Compression.FileSystem
$hashes=foreach($i in 1,2){
 $zipPath="$($base.FullName)/source-$i.zip"
 $archive=[IO.Compression.ZipFile]::Open($zipPath,'Create')
 try{
  foreach($f in $src){
   $entry=$archive.CreateEntry($f)
   $entry.LastWriteTime=[DateTimeOffset]::Parse('2000-01-01T00:00:00Z')
   $stream=$entry.Open()
   try{$stream.Write([IO.File]::ReadAllBytes((Join-Path $pwd.Path $f)))}finally{$stream.Dispose()}
  }
 }finally{$archive.Dispose()}
 (Get-FileHash $zipPath).Hash
}
if($hashes[0] -ne $hashes[1]){throw 'Non deterministic'}
$hashes | Set-Content "$($base.FullName)/zip.sha256"
$hashes
