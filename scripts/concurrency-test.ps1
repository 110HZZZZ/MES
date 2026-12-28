# ============================================================
# MES Iteration-3 Concurrency Verification (NFR-01 / 02 / 03)
# Phase A: 50 parallel Track-In on ONE lot -> exactly 1 success (zero double-posting)
# Phase B: 20 lots Track-In to machine with capacity 2 -> success <= 2, current_qty <= 2
# Phase C: 100 lots Track-In -> rough TPS measurement
# Requires: backend running on http://localhost:8080, mysql root/123456
# ============================================================
$ErrorActionPreference = 'Stop'
$base = 'http://localhost:8080'
$mysql = 'C:\Program Files\MySQL\MySQL Server 8.0\bin\mysql.exe'
$env:MYSQL_PWD = '123456'
$stamp = (Get-Date -Format 'HHmmss')

function Post-Json($url, $body) {
    Invoke-RestMethod -Uri $url -Method Post -Body ($body | ConvertTo-Json -Depth 5) `
        -ContentType 'application/json' -TimeoutSec 30
}

function SqlScalar($sql) {
    (& $mysql -uroot -N -e $sql)
}

Write-Host '===== Setup test data ====='
$product = Post-Json "$base/api/products" @{ productCode = "P-T3-$stamp"; productName = "ConcTestProduct" }
$productId = $product.data.id
$m1 = Post-Json "$base/api/machines" @{ machineCode = "M-T3A-$stamp"; machineName = "MachineA"; maxQty = 5 }
$m2 = Post-Json "$base/api/machines" @{ machineCode = "M-T3B-$stamp"; machineName = "MachineB"; maxQty = 2 }
$m3 = Post-Json "$base/api/machines" @{ machineCode = "M-T3C-$stamp"; machineName = "MachineC"; maxQty = 100 }
$g = Post-Json "$base/api/machine-groups" @{ groupCode = "G-T3-$stamp"; groupName = "GroupT3"; machineIds = @($m1.data.id, $m2.data.id, $m3.data.id) }
$groupId = $g.data
$route = Post-Json "$base/api/routes" @{
    routeCode = "RT-T3-$stamp"; routeName = "ConcTestRoute"; productId = $productId
    steps = @(@{ stepSeq = 1; stepCode = "S1"; stepName = "Step1"; machineGroupId = $groupId })
}
$routeId = $route.data
$routeDetail = Invoke-RestMethod "$base/api/routes/$routeId"
$stepId = $routeDetail.data.steps[0].id
$recipe = Post-Json "$base/api/recipes" @{ recipeCode = "RCP-T3-$stamp"; recipeName = "ConcTestRecipe"; productId = $productId; routeStepId = $stepId }
$recipeId = $recipe.data
# bind default recipe into route step (route not referenced by lots yet -> editable)
$null = Invoke-RestMethod -Uri "$base/api/routes/$routeId/steps" -Method Put -Body (@{
    version = 1
    steps = @(@{ stepSeq = 1; stepCode = "S1"; stepName = "Step1"; machineGroupId = $groupId; defaultRecipeId = $recipeId })
} | ConvertTo-Json -Depth 5) -ContentType 'application/json'
# load recipe into all three machines
foreach ($mid in @($m1.data.id, $m2.data.id, $m3.data.id)) {
    $null = Invoke-RestMethod -Uri "$base/api/machines/$mid/recipe?recipeId=$recipeId" -Method Put
}
Write-Host "Setup done. productId=$productId routeId=$routeId recipeId=$recipeId"

Add-Type -AssemblyName System.Net.Http
$client = New-Object System.Net.Http.HttpClient
$client.Timeout = [TimeSpan]::FromSeconds(60)

function Fire-Parallel($url, $jsonList) {
    $tasks = @()
    foreach ($json in $jsonList) {
        $content = New-Object System.Net.Http.StringContent($json, [System.Text.Encoding]::UTF8, 'application/json')
        $tasks += $client.PostAsync($url, $content)
    }
    [System.Threading.Tasks.Task]::WaitAll($tasks)
    return $tasks | ForEach-Object {
        ($_.Result.Content.ReadAsStringAsync().Result | ConvertFrom-Json).code
    }
}

# ---------------- Phase A: zero double-posting ----------------
Write-Host ''
Write-Host '===== Phase A: 50 parallel Track-In on ONE lot (NFR-01) ====='
$lotA = Post-Json "$base/api/lots" @{ productId = $productId; routeId = $routeId; qty = 25; operator = "load" }
$lotAId = $lotA.data
$null = Post-Json "$base/api/lots/$lotAId/release" @{ requestId = "rel-A"; operator = "load" }

$jsons = 1..50 | ForEach-Object { '{"machineId":' + $m1.data.id + ',"requestId":"ci-A-' + $_ + '","operator":"load"}' }
$sw = [System.Diagnostics.Stopwatch]::StartNew()
$codesA = Fire-Parallel "$base/api/lots/$lotAId/track-in" $jsons
$sw.Stop()
$okA = ($codesA | Where-Object { $_ -eq '00000' }).Count
Write-Host ("Phase A result: success={0}/50, elapsed={1}ms" -f $okA, $sw.ElapsedMilliseconds)
$hist = [int](SqlScalar "SELECT COUNT(*) FROM mes_core.lot_state_history WHERE lot_id='$lotAId' AND event='TRACK_IN';")
$qty1 = [int](SqlScalar "SELECT current_qty FROM mes_core.machine WHERE id=$($m1.data.id);")
Write-Host ("Verify DB: TRACK_IN history={0} (expect 1), machineA current_qty={1} (expect 1)" -f $hist, $qty1)
$passA = ($okA -eq 1) -and ($hist -eq 1) -and ($qty1 -eq 1)
Write-Host ("Phase A => " + $(if ($passA) { 'PASS (zero double-posting)' } else { 'FAIL' }))

# ---------------- Phase B: capacity never exceeded ----------------
Write-Host ''
Write-Host '===== Phase B: 20 lots -> machine capacity=2 (NFR-03) ====='
$lotIdsB = @()
for ($i = 1; $i -le 20; $i++) {
    $r = Post-Json "$base/api/lots" @{ productId = $productId; routeId = $routeId; qty = 25; operator = "load" }
    $lotIdsB += $r.data
    $null = Post-Json "$base/api/lots/$($r.data)/release" @{ requestId = "rel-B-$i"; operator = "load" }
}
$jsonsB = $lotIdsB | ForEach-Object { $lid = $_; '{"machineId":' + $m2.data.id + ',"requestId":"ci-B-' + $lid + '","operator":"load"}' }
# fire each lot's own request in parallel
$tasksB = @()
foreach ($lid in $lotIdsB) {
    $json = '{"machineId":' + $m2.data.id + ',"requestId":"ci-B-' + $lid + '","operator":"load"}'
    $content = New-Object System.Net.Http.StringContent($json, [System.Text.Encoding]::UTF8, 'application/json')
    $tasksB += $client.PostAsync("$base/api/lots/$lid/track-in", $content)
}
[System.Threading.Tasks.Task]::WaitAll($tasksB)
$okB = ($tasksB | Where-Object { ($_.Result.Content.ReadAsStringAsync().Result | ConvertFrom-Json).code -eq '00000' }).Count
$qty2 = [int](SqlScalar "SELECT current_qty FROM mes_core.machine WHERE id=$($m2.data.id);")
Write-Host ("Phase B result: success={0}/20, machineB current_qty={1} (must be <= 2)" -f $okB, $qty2)
$passB = ($okB -le 2) -and ($qty2 -le 2)
Write-Host ("Phase B => " + $(if ($passB) { 'PASS (capacity never exceeded)' } else { 'FAIL' }))

# ---------------- Phase C: rough TPS ----------------
Write-Host ''
Write-Host '===== Phase C: 100 lots Track-In to machineC (maxQty=100), TPS measurement ====='
$lotIdsC = @()
for ($i = 1; $i -le 100; $i++) {
    $r = Post-Json "$base/api/lots" @{ productId = $productId; routeId = $routeId; qty = 25; operator = "load" }
    $lotIdsC += $r.data
    $null = Post-Json "$base/api/lots/$($r.data)/release" @{ requestId = "rel-C-$i"; operator = "load" }
}
$tasksC = @()
foreach ($lid in $lotIdsC) {
    $json = '{"machineId":' + $m3.data.id + ',"requestId":"ci-C-' + $lid + '","operator":"load"}'
    $content = New-Object System.Net.Http.StringContent($json, [System.Text.Encoding]::UTF8, 'application/json')
    $tasksC += $client.PostAsync("$base/api/lots/$lid/track-in", $content)
}
$swC = [System.Diagnostics.Stopwatch]::StartNew()
[System.Threading.Tasks.Task]::WaitAll($tasksC)
$swC.Stop()
$okC = ($tasksC | Where-Object { ($_.Result.Content.ReadAsStringAsync().Result | ConvertFrom-Json).code -eq '00000' }).Count
$tps = [math]::Round($okC / $swC.Elapsed.TotalSeconds, 1)
Write-Host ("Phase C result: success={0}/100, elapsed={1}ms, TPS~{2}" -f $okC, $swC.ElapsedMilliseconds, $tps)

# ---------------- Summary ----------------
Write-Host ''
Write-Host '===== Summary ====='
Write-Host ("NFR-01 zero double-posting : " + $(if ($passA) { 'PASS' } else { 'FAIL' }))
Write-Host ("NFR-03 capacity not exceed : " + $(if ($passB) { 'PASS' } else { 'FAIL' }))
Write-Host ("NFR-02 rough TPS           : ~$tps (target >= 500, see notes)")
