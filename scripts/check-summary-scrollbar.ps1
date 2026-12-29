# Run with the frontend running: powershell -File scripts/check-summary-scrollbar.ps1
# All API responses are isolated fixtures; no backend data is read or changed.
param([string]$BaseUrl = 'http://localhost:8088')
$ErrorActionPreference = 'Stop'
$session = "crm-summary-scroll-$PID"
$browserExe = (Get-Command agent-browser).Source
if ($browserExe -match '\.(ps1|cmd)$') {
    $browserExe = Join-Path (Split-Path $browserExe) 'node_modules/agent-browser/bin/agent-browser-win32-x64.exe'
}
function Browser([string[]]$Command) {
    $raw = & $browserExe --session $session --json @Command
    if ($LASTEXITCODE -ne 0) { throw ($raw -join "`n") }
    $result = ($raw -join "`n") | ConvertFrom-Json
    if (!$result.success) { throw $result.error }
    return $result.data
}
function Js([string]$Code) {
    $wrapped = '(() => eval(' + (ConvertTo-Json $Code -Compress) + '))()'
    $encoded = [Convert]::ToBase64String([Text.Encoding]::UTF8.GetBytes($wrapped))
    return (Browser @('eval', '-b', $encoded)).result
}
function Route([string]$Pattern, $Data) {
    Browser @('network', 'route', $Pattern, '--body', (ConvertTo-Json -Depth 12 -Compress @{ code = 200; data = $Data })) | Out-Null
}
function CheckScrollbar {
    Js "document.querySelector('main').scrollTop = 0" | Out-Null
    Js "Array.from(document.querySelectorAll('.ant-table-body')).filter(e => e.clientWidth > 0).forEach(e => { e.scrollLeft = 0; e.dispatchEvent(new Event('scroll')); })" | Out-Null
    Browser @('wait', '--fn', "Array.from(document.querySelectorAll('.ant-table-sticky-scroll-bar')).some(e => { const r = e.getBoundingClientRect(); return r.width > 0 && r.top > 0 && r.bottom <= innerHeight; })") | Out-Null
    $point = Js @'
const bar = Array.from(document.querySelectorAll('.ant-table-sticky-scroll-bar')).find(e => e.getBoundingClientRect().width > 0);
const r = bar.getBoundingClientRect();
const body = bar.closest('.ant-table').querySelector('.ant-table-body');
if (body.getBoundingClientRect().bottom <= innerHeight) throw Error('Fixture must extend below the first screen');
const x = r.x + r.width / 2, y = r.y + r.height / 2;
if (document.elementFromPoint(x, y) !== bar) throw Error('Scrollbar is clipped or covered');
({ x: Math.round(x), y: Math.round(y), right: Math.floor(body.getBoundingClientRect().right - 2) });
'@
    Browser @('mouse', 'move', "$($point.x)", "$($point.y)") | Out-Null
    Browser @('mouse', 'down') | Out-Null
    Browser @('mouse', 'move', "$($point.right)", "$($point.y)") | Out-Null
    Browser @('mouse', 'up') | Out-Null
    Browser @('wait', '--fn', "Array.from(document.querySelectorAll('.ant-table-body')).some(e => e.clientWidth > 0 && e.scrollLeft >= e.scrollWidth - e.clientWidth - 3)") | Out-Null
    Js "const body = Array.from(document.querySelectorAll('.ant-table-body')).find(e => e.clientWidth > 0); if (Math.abs(body.closest('.ant-table').querySelector('.ant-table-header').scrollLeft - body.scrollLeft) > 3) throw Error('Header did not follow horizontal scrolling')" | Out-Null
    Js "document.querySelector('main').scrollTop = 450" | Out-Null
    Browser @('wait', '--fn', "Array.from(document.querySelectorAll('.ant-table-sticky-scroll-bar')).some(e => { const r = e.getBoundingClientRect(); return r.width > 0 && r.bottom <= innerHeight; })") | Out-Null
}
$columns = @(1..20 | ForEach-Object { @{ title = "Column $_"; dataIndex = "c$_" } })
$rows = @(1..60 | ForEach-Object {
    $index = $_
    $values = @{}
    @(1, 20) | ForEach-Object { $values["c$_"] = "row $index / col $_" }
    @{ id = $index; completeStatus = '预测本月完成'; dataJson = (ConvertTo-Json -Compress $values) }
})
try {
    $launchLog = [IO.Path]::GetTempFileName()
    $launchError = [IO.Path]::GetTempFileName()
    $launch = Start-Process -FilePath $browserExe -ArgumentList @('--session', $session, 'open', $BaseUrl) -PassThru -WindowStyle Hidden -RedirectStandardOutput $launchLog -RedirectStandardError $launchError
    $launch.WaitForExit()
    Browser @('set', 'viewport', '1440', '900') | Out-Null
    Js "localStorage.setItem('token', 'isolated-scrollbar-check')" | Out-Null
    Route '**/api/crm/scope/info' @{ roleLevel = 'admin'; isLeader = $true; canSystemSettings = $true }
    Browser @('network', 'route', '**/api/getInfo', '--body', '{"code":200,"user":{"nickName":"Scrollbar check"}}') | Out-Null
    Route '**/api/crm/fieldMaintenance/effective*' @{ installed = $true; fields = @() }
    Route '**/api/crm/forecast/filterOptions' @{ roleLevel = 'admin'; canManage = $true; currentMonth = '2026-10' }
    Route '**/api/crm/forecast/months' @('2026-10')
    Route '**/api/crm/forecast/sheetColumns/*' $columns
    Route '**/api/crm/forecast/sheetData*' $rows
    Route '**/api/crm/completed/latest' @{ id = 1; fileName = 'scrollbar-check.xlsx' }
    Route '**/api/crm/completed/sheetColumns/*' $columns
    Route '**/api/crm/completed/sheetData*' $rows
    Route '**/api/crm/**' @()
    foreach ($page in @(
        @{ path = 'forecast-analysis'; tabs = @('预测新签', '预测存量开票', '预测存量回款') },
        @{ path = 'completed'; tabs = @('新签-标准维护', '新签制度包-产品维度', '新签-工单', '新签商务明细表-产品维度', '开票', '回款') }
    )) {
        Browser @('open', "$BaseUrl/task-summary/$($page.path)") | Out-Null
        Browser @('wait', '--text', 'row 1 / col 20') | Out-Null
        foreach ($tab in $page.tabs) {
            $literal = ConvertTo-Json $tab -Compress
            Js "Array.from(document.querySelectorAll('[role=tab]')).find(e => e.textContent.startsWith($literal)).click()" | Out-Null
            Browser @('wait', '--fn', "Array.from(document.querySelectorAll('.ant-tabs-tabpane-active .ant-table-body')).some(e => e.clientWidth > 0 && e.textContent.includes('row 1 / col 20'))") | Out-Null
            CheckScrollbar
            Write-Host "PASS: $($page.path) / $tab first-screen dragging and vertical scrolling"
        }
        Browser @('set', 'viewport', '1280', '720') | Out-Null
        CheckScrollbar
        Js "document.querySelector('main').scrollTop = 0" | Out-Null
        Browser @('screenshot', (Join-Path $PSScriptRoot "../output/scrollbar-$($page.path).png")) | Out-Null
        Browser @('set', 'viewport', '1440', '900') | Out-Null
    }
    foreach ($count in @(2, 0)) {
        Browser @('network', 'unroute', '**/api/crm/**') | Out-Null
        Browser @('network', 'unroute', '**/api/crm/completed/sheetData*') | Out-Null
        Route '**/api/crm/completed/sheetData*' @($rows | Select-Object -First $count)
        Route '**/api/crm/**' @()
        Browser @('open', "$BaseUrl/task-summary/completed") | Out-Null
        if ($count) {
            Browser @('wait', '--text', 'row 1 / col 20') | Out-Null
            Browser @('wait', '--fn', "document.querySelector('.ant-table-body')?.getBoundingClientRect().bottom < innerHeight && !document.querySelector('.ant-table-sticky-scroll-bar')") | Out-Null
        } else {
            Browser @('wait', '--text', '该sheet暂无数据') | Out-Null
            Js "if (document.querySelector('.ant-table-sticky-scroll-bar')) throw Error('Empty table left a floating scrollbar')" | Out-Null
        }
        Write-Host "PASS: $count rows have no redundant floating scrollbar"
    }
} catch {
    Browser @('screenshot', (Join-Path $PSScriptRoot '../output/scrollbar-failure.png')) | Out-Null
    throw
} finally {
    Browser @('close') | Out-Null
    Remove-Item -LiteralPath $launchLog, $launchError -ErrorAction SilentlyContinue
}
