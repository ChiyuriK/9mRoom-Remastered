param(
    [string]$Server = 'http://127.0.0.1:5080'
)

$ErrorActionPreference = 'Stop'
$base = $Server.TrimEnd('/')

function Assert-True([bool]$Condition, [string]$Message) {
    if (-not $Condition) {
        throw "ASSERT FAILED: $Message"
    }
    Write-Host "  [OK] $Message"
}

Write-Host "1. Create sync space"
$createBody = @{
    deviceId = 'smoke-win-1'
    deviceType = 'windows'
    deviceName = 'SmokePC'
} | ConvertTo-Json
$created = Invoke-RestMethod -Uri "$base/api/sync/spaces" -Method Post -ContentType 'application/json' -Body $createBody
Assert-True ($created.syncKey -match '^9mr_[0-9a-f]{40}$') "syncKey format valid: $($created.syncKey)"

$headers = @{ 'X-Sync-Key' = $created.syncKey }

Write-Host "2. Reject invalid sync key"
$rejected = $false
try {
    Invoke-RestMethod -Uri "$base/api/sync/spaces/me" -Method Get -Headers @{ 'X-Sync-Key' = '9mr_0000000000000000000000000000000000000000' } | Out-Null
}
catch {
    if ($_.Exception.Response.StatusCode.value__ -eq 401) {
        $rejected = $true
    }
}
Assert-True $rejected "Unknown sync key returns 401"

Write-Host "3. Fetch space overview"
$me = Invoke-RestMethod -Uri "$base/api/sync/spaces/me" -Method Get -Headers $headers
Assert-True ($me.valid -eq $true) "Space overview valid"
Assert-True ($me.devices.Count -ge 1) "Device registered on creation"

Write-Host "4. Generic blob sync + optimistic concurrency"
$blob1 = @{
    baseRevision = 0
    deviceId = 'smoke-win-1'
    payload = @{ nodes = @(@{ id = 'n1'; title = '电子宵禁' }) }
} | ConvertTo-Json -Depth 5
$put1 = Invoke-RestMethod -Uri "$base/api/sync/blobs/rsip" -Method Put -Headers $headers -ContentType 'application/json' -Body $blob1
Assert-True ($put1.revision -eq 1) "First blob write gets revision 1"

$conflict = $false
try {
    Invoke-RestMethod -Uri "$base/api/sync/blobs/rsip" -Method Put -Headers $headers -ContentType 'application/json' -Body $blob1 | Out-Null
}
catch {
    if ($_.Exception.Response.StatusCode.value__ -eq 409) {
        $conflict = $true
    }
}
Assert-True $conflict "Stale baseRevision returns 409 Conflict"

$gotBlob = Invoke-RestMethod -Uri "$base/api/sync/blobs/rsip" -Method Get -Headers $headers
Assert-True ($gotBlob.revision -eq 1 -and $gotBlob.payload.nodes[0].id -eq 'n1') "Read back rsip blob"

Write-Host "5. Multi-device daily usage sync"
$today = (Get-Date).ToString('yyyy-MM-dd')
$winUsage = @{
    deviceId = 'smoke-win-1'
    deviceType = 'windows'
    deviceName = 'SmokePC'
    totalSeconds = 7200
    categories = @{ coding = 5400; browsing = 1800 }
    topApps = @(
        @{ appId = 'vscode'; name = 'Visual Studio Code'; category = 'coding'; seconds = 5400 }
    )
} | ConvertTo-Json -Depth 5
$andUsage = @{
    deviceId = 'smoke-and-1'
    deviceType = 'android'
    deviceName = 'SmokePhone'
    totalSeconds = 1800
    categories = @{ reading = 1200; media = 600 }
    topApps = @(
        @{ appId = 'bilibili'; name = '哔哩哔哩'; category = 'media'; seconds = 600 }
    )
} | ConvertTo-Json -Depth 5

$u1 = Invoke-RestMethod -Uri "$base/api/sync/usage/daily/$today" -Method Put -Headers $headers -ContentType 'application/json' -Body $winUsage
$u2 = Invoke-RestMethod -Uri "$base/api/sync/usage/daily/$today" -Method Put -Headers $headers -ContentType 'application/json' -Body $andUsage
Assert-True ($u1.ok -and $u2.ok) "Uploaded both windows and android daily summaries"

$summary = Invoke-RestMethod -Uri "$base/api/sync/usage/daily?days=7" -Method Get -Headers $headers
Assert-True ($summary.entries.Count -eq 2) "Received both device entries for today"
$total = ($summary.entries | Measure-Object -Property totalSeconds -Sum).Sum
Assert-True ($total -eq 9000) "Merged totalSeconds equals 9000 (got $total)"

Write-Host "ALL SYNC SMOKE TESTS PASSED!"
