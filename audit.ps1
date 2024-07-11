$queries=@(foreach($line in Get-Content artifacts.lock){
 if($line.EndsWith('.jar')){
 $parts=$line.Substring(70).Split('/')
 $group=$parts[0..($parts.Length-4)] -join '.'
 @{package=@{ecosystem='Maven';name=$group+':'+$parts[-3]};version=$parts[-2]}
 }
})
$body=@{queries=$queries} | ConvertTo-Json -Depth 6 -Compress
$result=Invoke-RestMethod -Method Post -Uri https://api.osv.dev/v1/querybatch -ContentType application/json -Body $body -TimeoutSec 40
if($result.results.Count -ne $queries.Count){throw "Incomplete response"}
$rows=for($i=0;$i -lt $queries.Count;$i++){
 [pscustomobject]@{coordinate=$queries[$i].package.name;version=$queries[$i].version;findings=($result.results[$i].vulns.id -join ',');next=$result.results[$i].next_page_token}
}
$rows | Export-Csv evidence/osv.csv -NoTypeInformation
$rows.Count
$rows | Where-Object findings | Select-Object -First 12
