$t=New-Item -ItemType Directory (Join-Path .runtime ([guid]::NewGuid().ToString('N')))
Copy-Item Setup.java $t
Get-Content artifacts.lock -First 1 | Set-Content "$t/artifacts.lock" -Encoding ascii
Push-Location $t
foreach($case in 'Missing','Modified'){
 if($case -eq 'Modified'){
  $f=Join-Path .runtime ((Get-Content artifacts.lock -First 1).Substring(65))
  New-Item -ItemType File -Path $f -Force | Out-Null
 }
 & "$env:JAVA_HOME/bin/java.exe" Setup.java offline *> "$case.log"
 if(!$LASTEXITCODE -or !(Select-String "$case.log" -Pattern "$case artifact")){throw 'Expected cache failure'}
 Write-Output "$case artifact correctly rejected exit $LASTEXITCODE"
}
Pop-Location
