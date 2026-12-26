# CodeSentry end-to-end smoke test (curl based, ASCII comments only)
param(
    [string]$Base = "http://127.0.0.1:18081/api/codesentry/v1",
    [string]$User = "admin",
    [string]$Pass = $env:CS_ADMIN_PASSWORD,
    [int]$ScanTimeoutSec = 180
)

$ErrorActionPreference = "Continue"
if ([string]::IsNullOrWhiteSpace($Pass)) {
    throw "CS_ADMIN_PASSWORD is required. Set it in the environment or pass -Pass."
}
$CodeRoot = Split-Path -Parent $PSScriptRoot
$script:passCount = 0
$script:failCount = 0
$script:token = $null
$script:tmp = Join-Path $env:TEMP ("cs-" + [guid]::NewGuid().ToString("N"))
New-Item -ItemType Directory -Force -Path $script:tmp | Out-Null

function Api {
    param([string]$Method, [string]$Path, $Body, [string]$OutFile)
    $hdr = @("-H", "Accept: application/json")
    if ($script:token) { $hdr += @("-H", "Authorization: Bearer $($script:token)") }
    $curlArgs = @("-s", "-S", "-X", $Method, ($Base + $Path)) + $hdr
    if ($null -ne $Body) {
        $f = Join-Path $script:tmp ("body-" + [guid]::NewGuid().ToString("N") + ".json")
        [System.IO.File]::WriteAllText($f, ($Body | ConvertTo-Json -Depth 8 -Compress), (New-Object System.Text.UTF8Encoding($false)))
        $curlArgs += @("-H", "Content-Type: application/json", "--data-binary", "@$f")
    }
    if ($OutFile) { $curlArgs += @("-o", $OutFile) } 
    $raw = & curl.exe @curlArgs 2>&1 | Out-String
    if ($OutFile) { return $raw }
    if ([string]::IsNullOrWhiteSpace($raw)) { return $null }
    try { return $raw | ConvertFrom-Json } catch { return $null }
}

function Check {
    param([string]$Name, [scriptblock]$Block)
    try {
        $r = & $Block
        if ($r -eq $false -or $null -eq $r) { throw "assert failed" }
        $script:passCount++
        Write-Host ("  [PASS] " + $Name)
        return $r
    } catch {
        $script:failCount++
        Write-Host ("  [FAIL] " + $Name + " -> " + $_.Exception.Message)
        return $null
    }
}

Write-Host "=== 0. health ==="
$h = Api "GET" "/system/health" $null
if ($h) { Write-Host ("     " + $h.data.status + " db=" + $h.data.database.connected) } else { Write-Host "     health empty" }

Write-Host "=== 1. auth ==="
$login = Api "POST" "/auth/login" @{ username = $User; password = $Pass }
if (-not $login -or $login.code -ne "0") {
    Write-Host ("     login failed: " + ($login | ConvertTo-Json -Compress -Depth 5))
    exit 1
}
$script:token = $login.data.accessToken
$script:passCount++
Write-Host ("  [PASS] login (expiresIn=" + $login.data.expiresIn + ")")

$me = Api "GET" "/auth/me" $null
if ($me -and $me.data.username -eq $User) { $script:passCount++; Write-Host "  [PASS] auth/me" } else { $script:failCount++; Write-Host "  [FAIL] auth/me" }

Write-Host "=== 2. projects & repos ==="
$proj = Api "GET" "/projects?page=1&size=10" $null
$projectId = $proj.data.items[0].id
$projectName = $proj.data.items[0].name
if (-not $projectName) { $projectName = $proj.data.items[0].projectName }
Write-Host ("     projectId=" + $projectId + " name=" + $projectName)

$repos = Api "GET" ("/repos?page=1&size=20&projectId=" + $projectId) $null
$repoId = $null
if ($repos -and $repos.data.total -gt 0) { $repoId = $repos.data.items[0].id; Write-Host ("     repoId=" + $repoId + " (existing)") }
if (-not $repoId) {
    $cr = Api "POST" "/repos" @{ projectId = $projectId; repoName = "codesentry-self"; repoUrl = $CodeRoot; protocol = "LOCAL"; defaultBranch = "main" }
    if ($cr -and $cr.code -eq "0") { $repoId = $cr.data.id; $script:passCount++; Write-Host ("  [PASS] create repo id=" + $repoId) }
    else { Write-Host ("     create repo failed: " + ($cr | ConvertTo-Json -Compress -Depth 4)) }
}

$tc = Api "POST" "/repos/test-connection" @{ repoUrl = $CodeRoot; protocol = "LOCAL" }
if ($tc -and $tc.code -eq "0") { $script:passCount++; Write-Host ("  [PASS] test-connection reachable=" + $tc.data.reachable) }
else { $script:failCount++; Write-Host ("  [FAIL] test-connection: " + ($tc | ConvertTo-Json -Compress -Depth 4)) }

$sync = Api "POST" ("/repos/" + $repoId + "/sync") @{}
if ($sync -and $sync.code -eq "0") { $script:passCount++; Write-Host "  [PASS] repo sync" } else { $script:failCount++; Write-Host ("  [FAIL] repo sync: " + ($sync | ConvertTo-Json -Compress -Depth 4)) }

Write-Host "=== 3. scan ==="
$tasks = Api "GET" ("/tasks?page=1&size=10&projectId=" + $projectId) $null
$taskId = $null
if ($tasks -and $tasks.data.total -gt 0) {
    # 优先选全量任务：增量任务在无变更时不会产出问题，冒烟需要稳定样本
    $fullTask = $tasks.data.items | Where-Object { $_.scanScope -eq "FULL" } | Select-Object -First 1
    if (-not $fullTask) { $fullTask = $tasks.data.items[0] }
    $taskId = $fullTask.id
    Write-Host ("     taskId=" + $taskId + " (" + $fullTask.scanScope + ")")
}
if (-not $taskId) {
    $ct = Api "POST" "/tasks" @{ projectId = $projectId; repoId = $repoId; taskName = "SELF-FULL-SCAN"; branch = "main"; scope = "FULL"; triggerType = "MANUAL" }
    if ($ct -and $ct.code -eq "0") { $taskId = $ct.data.id; $script:passCount++; Write-Host ("  [PASS] create task id=" + $taskId) }
    else { Write-Host ("     create task failed: " + ($ct | ConvertTo-Json -Compress -Depth 4)) }
}

$run = Api "POST" ("/tasks/" + $taskId + "/run") @{}
if (-not ($run -and $run.code -eq "0")) { Write-Host ("     trigger failed: " + ($run | ConvertTo-Json -Compress -Depth 4)); $script:failCount++ }
else {
    $runId = $run.data.runId
    $script:passCount++
    Write-Host ("  [PASS] trigger run runId=" + $runId)

    $elapsed = 0; $status = "QUEUED"
    while ($elapsed -lt $ScanTimeoutSec) {
        Start-Sleep -Seconds 3; $elapsed += 3
        $r = Api "GET" ("/runs/" + $runId) $null
        $status = $r.data.status
        if ($status -in @("SUCCESS", "FAILED", "TIMEOUT", "CANCELED")) { break }
    }
    Write-Host ("     run status=" + $status + " elapsed=" + $elapsed + "s")
    $rd = Api "GET" ("/runs/" + $runId) $null
    Write-Host ("     files=" + $rd.data.fileScanned + " issues=" + $rd.data.issueTotal + " gate=" + $rd.data.gateResult)
    if ($status -eq "SUCCESS") { $script:passCount++ } else { $script:failCount++; Write-Host "  [FAIL] scan did not succeed" }
    if ([int]$rd.data.issueTotal -gt 0) { $script:passCount++; Write-Host "  [PASS] scan produced issues" } else { $script:failCount++ }
}

Write-Host "=== 4. issues ==="
$issues = Api "GET" ("/issues?page=1&size=10&runId=" + $runId) $null
if ($issues -and $issues.data.total -gt 0) {
    $script:passCount++
    $issueId = $issues.data.items[0].id
    Write-Host ("  [PASS] list issues total=" + $issues.data.total)
} else { $script:failCount++; Write-Host ("  [FAIL] list issues: " + ($issues | ConvertTo-Json -Compress -Depth 4)) }

if ($issueId) {
    $det = Api "GET" ("/issues/" + $issueId) $null
    Write-Host ("     " + $det.data.severity + " " + $det.data.ruleId + " " + $det.data.filePath + ":" + $det.data.lineStart)
    $ev = Api "GET" ("/issues/" + $issueId + "/events") $null
    if ($ev -and $ev.code -eq "0") { $script:passCount++; Write-Host "  [PASS] issue events" } else { $script:failCount++ }
    $assign = Api "POST" ("/issues/" + $issueId + "/assign") @{ assigneeId = $login.data.user.id }
    if ($assign -and $assign.code -eq "0") { $script:passCount++; Write-Host "  [PASS] assign issue" } else { $script:failCount++; Write-Host ("  [FAIL] assign: " + ($assign | ConvertTo-Json -Compress -Depth 4)) }
}

Write-Host "=== 5. gate ==="
$gate = Api "POST" "/gate/evaluate" @{ projectId = $projectId; runId = $runId }
if ($gate -and $gate.code -eq "0") { $script:passCount++; Write-Host ("  [PASS] gate evaluate -> " + $gate.data.result + " blocked=" + $gate.data.blockedCount) }
else { $script:failCount++; Write-Host ("  [FAIL] gate: " + ($gate | ConvertTo-Json -Compress -Depth 4)) }

Write-Host "=== 6. reports (3 formats) ==="
foreach ($fmt in @("PDF", "EXCEL", "WORD")) {
    $rep = Api "POST" "/reports" @{ reportType = "PATROL"; format = $fmt; projectId = $projectId; runId = $runId }
    if (-not ($rep -and $rep.code -eq "0")) { $script:failCount++; Write-Host ("  [FAIL] create report " + $fmt + ": " + ($rep | ConvertTo-Json -Compress -Depth 4)); continue }
    $rid = $rep.data.id
    $try = 0; $st = "GENERATING"
    while ($try -lt 20) { Start-Sleep -Milliseconds 700; $try++; $st = (Api "GET" ("/reports/" + $rid) $null).data.status; if ($st -in @("DONE","COMPLETED","SUCCESS","FAILED")) { break } }
    $file = Join-Path $script:tmp ("report-" + $fmt + ".bin")
    Api "GET" ("/reports/" + $rid + "/download") $null $file | Out-Null
    if ((Test-Path $file) -and (Get-Item $file).Length -gt 1024) {
        $bytes = [System.IO.File]::ReadAllBytes($file)
        $head = [System.Text.Encoding]::ASCII.GetString($bytes[0..3])
        $script:passCount++
        Write-Host ("  [PASS] report " + $fmt + " status=" + $st + " size=" + $bytes.Length + " head=" + $head)
    } else { $script:failCount++; Write-Host ("  [FAIL] report download " + $fmt + " status=" + $st) }
}

Write-Host "=== 7. audit ==="
$aud = Api "GET" ("/audit/results?page=1&size=10&projectId=" + $projectId) $null
if ($aud -and $aud.code -eq "0") { $script:passCount++; Write-Host ("  [PASS] audit results total=" + $aud.data.total) } else { $script:failCount++; Write-Host ("  [FAIL] audit: " + ($aud | ConvertTo-Json -Compress -Depth 4)) }
if ($issueId) {
    $tl = Api "GET" ("/audit/results/" + $issueId + "/timeline") $null
    if ($tl -and $tl.code -eq "0") { $script:passCount++; Write-Host ("  [PASS] audit timeline broken=" + $tl.data.broken) } else { $script:failCount++; Write-Host ("  [FAIL] timeline: " + ($tl | ConvertTo-Json -Compress -Depth 4)) }
}
$exp = Api "POST" "/audit/exports" @{ projectId = $projectId; rangeStart = (Get-Date).AddDays(-7).ToString("yyyy-MM-dd HH:mm:ss"); rangeEnd = (Get-Date).AddDays(1).ToString("yyyy-MM-dd HH:mm:ss") }
if ($exp -and $exp.code -eq "0") { $script:passCount++; Write-Host ("  [PASS] audit export no=" + $exp.data.exportNo) } else { $script:failCount++; Write-Host ("  [FAIL] audit export: " + ($exp | ConvertTo-Json -Compress -Depth 4)) }

Write-Host "=== 8. exclusions & dashboard & prefs ==="
$ruleRef = "CS-JAVA-SQLI-001"
if ($det -and $det.data -and $det.data.ruleId) { $ruleRef = $det.data.ruleId }
$ex = Api "POST" "/result-exclusions" @{ projectId = $projectId; type = "BLACK"; scope = "RULE"; targetRef = $ruleRef; reason = "关键规则受保护，禁止被抑制或豁免"; validFrom = (Get-Date).ToString("yyyy-MM-dd HH:mm:ss"); validTo = (Get-Date).AddDays(30).ToString("yyyy-MM-dd HH:mm:ss") }
if ($ex -and $ex.code -eq "0") { $script:passCount++; Write-Host ("  [PASS] create exclusion status=" + $ex.data.status) }
elseif ($ex -and $ex.code -eq "CS-ISS-5016") { $script:passCount++; Write-Host "  [PASS] create exclusion (已存在同类名单，幂等跳过)" }
else { $script:failCount++; Write-Host ("  [FAIL] exclusion: " + ($ex | ConvertTo-Json -Compress -Depth 4)) }

$ov = Api "GET" ("/dashboard/overview?projectId=" + $projectId) $null
if ($ov -and $ov.code -eq "0") { $script:passCount++; Write-Host ("  [PASS] dashboard total=" + $ov.data.total + " critical=" + $ov.data.critical) } else { $script:failCount++; Write-Host ("  [FAIL] dashboard: " + ($ov | ConvertTo-Json -Compress -Depth 4)) }

$pref = Api "GET" "/users/me/preferences" $null
if ($pref -and $pref.code -eq "0") { $script:passCount++; Write-Host ("  [PASS] prefs theme=" + $pref.data.themeMode + "/" + $pref.data.themeColor) } else { $script:failCount++ }
$pu = Api "PUT" "/users/me/preferences" @{ themeMode = "DARK"; themeColor = "INDIGO"; timezone = "Asia/Shanghai"; showClock = $true }
if ($pu -and $pu.code -eq "0") { $script:passCount++; Write-Host "  [PASS] update prefs" } else { $script:failCount++; Write-Host ("  [FAIL] update prefs: " + ($pu | ConvertTo-Json -Compress -Depth 4)) }

Write-Host ""
Write-Host ("=== RESULT: " + $script:passCount + " passed, " + $script:failCount + " failed ===")
if ($script:failCount -gt 0) { exit 1 } else { exit 0 }


