param([ValidateSet('evidence','target')][string]$Capture='evidence')
$ErrorActionPreference='Stop'
$run=[guid]::NewGuid().ToString('N')
$env:JAVA_TOOL_OPTIONS="-Dbilling.probe=true -Dbilling.testId=$run"
$id=[guid]::NewGuid().ToString()
foreach($round in 1,2){
 $start=Get-Date
 $log="evidence\$run-$round.log"
 $psi=New-Object System.Diagnostics.ProcessStartInfo
 $psi.FileName=$env:ComSpec
 $psi.Arguments="/d /c run.bat > $log 2>&1"
 $psi.WorkingDirectory=$pwd.Path
 $psi.UseShellExecute=$false
 $psi.CreateNoWindow=$true
 $proc=[Diagnostics.Process]::Start($psi)
 $signal=$null
 try {
  for($i=0;$i -lt 180;$i++){
   if($proc.HasExited){Get-Content $log -Tail 20; throw 'Launcher exited'}
   $signal=Get-ChildItem .runtime -Filter "probe-$run-*" | Where-Object {$_.LastWriteTime -gt $start -and $_.Name -match '^probe-[a-f0-9]+-\d+$' -and $_.Length} | Select-Object -First 1
   if($signal){break}
   Start-Sleep -Milliseconds 500
  }
  if(!$signal){throw 'Startup timeout'}
  $url="http://127.0.0.1:$(Get-Content $signal.FullName)"
  function Submit-Item($op,$n,$key=[guid]::NewGuid().ToString()){
    $route=if($op -in 'PAID','FAILED'){'webhook'}else{'command'}
    Invoke-RestMethod "$url/api/$route" -Method Post -Headers @{'X-Lab'='local'} -ContentType application/json -Body (@{id=$key;action=$op;value=$n}|ConvertTo-Json)
  }
  if($round -eq 1){
   Submit-Item PAID 1 $id|Out-Null
   Submit-Item ADVANCE 10|Out-Null
   Submit-Item CHANGE 1|Out-Null
   Submit-Item USAGE 13|Out-Null
   Submit-Item ADVANCE 5|Out-Null
   Submit-Item CHANGE 0|Out-Null
   Submit-Item FAILED 2|Out-Null
   Submit-Item ADVANCE 16|Out-Null
   try{Submit-Item USAGE -1;throw 'accepted invalid event'}catch{if([int]$_.Exception.Response.StatusCode -ne 400){throw}}
  }
  if((Submit-Item PAID 1 $id).applied){throw 'duplicate payment'}
  $data=Invoke-RestMethod "$url/api/state"
  if($data.earned -ne 4165 -or $data.billed -ne 7265 -or $data.documents.Count -ne 5){throw 'balance mismatch'}
  (Invoke-WebRequest "$url/api/state" -UseBasicParsing).Content | & $env:BILLING_PYTHON -IB report.py
  if($LASTEXITCODE){throw 'Python report failed'}
  Write-Output "Round $round 5 documents, 4165 earned, 3100 deferred"
  if($round -eq 2){
   foreach($mode in 'light','dark'){
    $edge='C:\Program Files (x86)\Microsoft\Edge\Application\msedge.exe'
    $argsList="--headless --disable-gpu --disable-background-networking --no-first-run --user-data-dir=""$pwd\.runtime\$run-$mode"" --window-size=1400,950 --virtual-time-budget=3000 --screenshot=""$pwd\$Capture\$mode.png"" $url/#$mode"
    $browser=Start-Process -FilePath $edge -WindowStyle Hidden -ArgumentList $argsList -PassThru
    if(!$browser.WaitForExit(30000) -or !(Test-Path "$Capture/$mode.png")){throw 'Capture failed'}
   }
  }
 } finally {
  if($signal){New-Item -ItemType File ($signal.FullName+'.stop') | Out-Null}
  if(!$proc.WaitForExit(30000)){throw 'Shutdown timeout'}
  Write-Output "Launcher exit $($proc.ExitCode) in $(((Get-Date)-$start).TotalSeconds)s $log"
  if($proc.ExitCode -ne 0){throw 'Launcher failed'}
 }
}
