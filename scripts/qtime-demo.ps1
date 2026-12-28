# 迭代 4 · Q-Time 引擎闭环实时演示脚本（NFR-04 时效验证）
# 前置：后端已启动（http://localhost:8080），MySQL/Redis 运行中，Kafka 可选
# 场景：Q-Time 规则（预警 0 分钟 / 硬超时 1 分钟）→ Track-Out 进入等待
#       → 预警即时触发 → 60 秒后系统自动 Hold → 放行恢复
# 用法：powershell -ExecutionPolicy Bypass -File scripts\qtime-demo.ps1

$ErrorActionPreference = "Stop"
$base = "http://localhost:8080"
$sfx = [guid]::NewGuid().ToString("N").Substring(0, 8)

function Invoke-Api($method, $url, $body) {
    $params = @{ Method = $method; Uri = "$base$url"; ContentType = "application/json" }
    if ($body) { $params.Body = $body | ConvertTo-Json -Depth 6 -Compress }
    $resp = Invoke-RestMethod @params
    if ($resp.code -ne "00000") { throw "API 失败 $url -> $($resp.code) $($resp.message)" }
    return $resp.data
}

Write-Host "==== Q-Time 引擎闭环演示 (sfx=$sfx) ====" -ForegroundColor Cyan

# 1. 建模数据：产品 / 机台 / 机台组 / 路线（两道工序）
$product = Invoke-Api POST "/api/products" @{ productCode = "QP-$sfx"; productName = "QTime演示产品" }
$machine = Invoke-Api POST "/api/machines" @{ machineCode = "QM-$sfx"; machineName = "QTime演示机台"; maxQty = 25; status = "IDLE" }
$group = Invoke-Api POST "/api/machine-groups" @{ groupCode = "QG-$sfx"; groupName = "QTime演示机台组"; machineIds = @($machine.id) }
$route = Invoke-Api POST "/api/routes" @{
    routeCode = "QR-$sfx"; routeName = "QTime演示路线"; productId = $product.id
    steps = @(
        @{ stepSeq = 1; stepCode = "QS1-$sfx"; stepName = "氧化"; machineGroupId = $group }
        @{ stepSeq = 2; stepCode = "QS2-$sfx"; stepName = "光刻"; machineGroupId = $group }
    )
}
Write-Host "[1] 建模完成: product=$($product.id) machine=$($machine.id) route=$route"

# 2. Q-Time 规则：预警 0 分钟（立即）、硬超时 1 分钟
$rule = Invoke-Api POST "/api/qtime-rules" @{
    routeId = $route; routeVersion = 1; fromStepSeq = 1; toStepSeq = 2
    warningMinutes = 0; timeoutMinutes = 1; enabled = $true
}
Write-Host "[2] Q-Time 规则: id=$rule (预警 0min / 硬超时 1min)"

# 3. Lot 生命周期：创建 → 投料 → 进站 → 出站（进入工序 2 等待）
$lot = Invoke-Api POST "/api/lots" @{ productId = $product.id; routeId = $route; qty = 25; operator = "demo" }
Invoke-Api POST "/api/lots/$lot/release" @{ requestId = "R1-$sfx"; operator = "demo" } | Out-Null
Invoke-Api POST "/api/lots/$lot/track-in" @{ machineId = $machine.id; requestId = "R2-$sfx"; operator = "demo" } | Out-Null
Invoke-Api POST "/api/lots/$lot/track-out" @{ requestId = "R3-$sfx"; operator = "demo" } | Out-Null
$trackOutAt = Get-Date
Write-Host "[3] Track-Out 完成 ($($trackOutAt.ToString('HH:mm:ss.fff')))，Lot 进入工序 2 等待: $lot"

# 4. 观察 Q-Time 任务状态迁移（WARNING → 自动 HELD）
$warnAt = $null; $holdAt = $null
$deadline = (Get-Date).AddSeconds(95)
while ((Get-Date) -lt $deadline) {
    Start-Sleep -Milliseconds 300
    $tasks = Invoke-Api GET "/api/qtime-tasks?lotId=$lot&pageSize=1"
    $task = $tasks.records | Select-Object -First 1
    if (-not $warnAt -and $task.status -eq "WARNING") { $warnAt = Get-Date }
    $detail = Invoke-Api GET "/api/lots/$lot"
    if ($detail.lot.status -eq "HELD") { $holdAt = Get-Date; break }
}

if (-not $holdAt) { throw "95 秒内未观察到自动 Hold" }
$dueTimeoutAt = [datetime]$task.dueTimeoutAt
$warnLatency = if ($warnAt) { ($warnAt - $trackOutAt).TotalMilliseconds } else { -1 }
$holdLatency = ($holdAt - $dueTimeoutAt).TotalMilliseconds
Write-Host ""
Write-Host "==== NFR-04 时效实测 ====" -ForegroundColor Cyan
Write-Host ("预警触发延迟 (FR-04-3, 阈值≤1s) : {0:N0} ms" -f $warnLatency)
Write-Host ("自动 Hold 延迟 (FR-04-4, 阈值≤2s): {0:N0} ms (超时时刻起)" -f $holdLatency)

# 5. 放行恢复 → 新 Q-Time 窗口
Invoke-Api POST "/api/lots/$lot/release-hold" @{ requestId = "R4-$sfx"; operator = "engineer" } | Out-Null
$detail = Invoke-Api GET "/api/lots/$lot"
$active = Invoke-Api GET "/api/qtime-tasks?lotId=$lot&pageSize=10"
$activeCount = @($active.records | Where-Object { $_.status -in @("REGISTERED", "WARNING") }).Count
Write-Host ""
Write-Host "[5] 放行恢复: lot=$($detail.lot.status)，重新注册 Q-Time 任务 x$activeCount"

# 6. 证据链
$holdEvents = @($detail.history | Where-Object { $_.event -eq "HOLD" })
Write-Host "证据链: history HOLD 事件 x$($holdEvents.Count)（不双 Hold）"
Write-Host "演示完成。"
