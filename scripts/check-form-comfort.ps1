# Run after starting the frontend: pwsh -File scripts/check-form-comfort.ps1
# Uses agent-browser with isolated API fixtures; never writes to the real backend.
param([string]$BaseUrl = 'http://localhost:8088')
$ErrorActionPreference = 'Stop'
$session = "crm-form-comfort-$PID"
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
function Click([string]$Text) {
    $literal = ConvertTo-Json $Text -Compress
    Js "const button = Array.from(document.querySelectorAll('button')).find(b => b.textContent.trim() === $literal); if (!button) throw Error('Missing button: ' + $literal); button.click();" | Out-Null
}
function Route([string]$Pattern, $Body) {
    Browser @('network', 'route', $Pattern, '--body', (ConvertTo-Json -Depth 12 -Compress $Body)) | Out-Null
}
function MockApi([string]$Role, [int]$UserId = 2, [string]$UserName = $Role) {
    Browser @('network', 'unroute') | Out-Null
    # agent-browser matches the first registered route, so specific routes come first.
    Route '**/api/crm/scope/info' @{ code = 200; data = @{ roleLevel = $Role; currentUserId = $UserId; writableAll = $true; scopeOptions = @() } }
    Route '**/api/crm/fieldMaintenance/effective*' @{ code = 200; data = @{ version = 1; fields = @(); installed = $true } }
    Route '**/api/crm/issue/importData' @{ code = 200; data = @{ successCount = 1; failCount = 0; failDetails = @() } }
    Route '**/api/crm/*/list*' @{ code = 200; rows = @($row); total = 1 }
    Route '**/api/getInfo' @{ code = 200; user = @{ userName = $UserName; nickName = '测试用户' } }
    Route '**/api/crm/**' @{ code = 200; data = @(); rows = @(); total = 0 }
}
$row = @{
    id = 1; customerName = '测试客户'; contractName = '年度维护合同'; responsible = '测试经理'
    contractNo = 'WH-TEST-001'; paymentRound = 'WH-TEST-001-2'; paymentType = '维护'
    focus = '2周'; contractAmount = 195000; amount = 48750; paymentCondition = '周期结束后'
    invoiceDueDate = '2026-10-31'; paymentDueDate = '2026-10-31'
    firstInvoiceTime = '2026-10-01'; firstPaymentTime = '2026-10-01'
    expectedInvoiceTime = '2026-10-31'; expectedPaymentTime = '2026-10-31'
    changedTime = '2026-11-15'; expectedChangeTime = '2026-11-15'
    needChange = '是'; generateChange = '否'; changeCount = 1
    changeReason = '原始原因'; status = '待提交'; canEdit = $true; canSubmit = $true
}
try {
    # Redirect the initial launch to files: the Windows daemon can inherit stdout handles.
    $launchLog = [IO.Path]::GetTempFileName()
    $launchError = [IO.Path]::GetTempFileName()
    $launch = Start-Process -FilePath $browserExe -ArgumentList @('--session', $session, 'open', $BaseUrl) -PassThru -WindowStyle Hidden -RedirectStandardOutput $launchLog -RedirectStandardError $launchError
    $launch.WaitForExit()
    Browser @('set', 'viewport', '1440', '1100') | Out-Null
    foreach ($role in @('admin', 'team_lead', 'staff')) {
        Write-Host "Checking change pages as $role..."
        MockApi $role
        foreach ($module in @('invoice', 'payment')) {
            Browser @('network', 'requests', '--clear') | Out-Null
            Browser @('open', "$BaseUrl/$module/change") | Out-Null
            Browser @('wait', '--text', '展开编辑') | Out-Null
            $requests = (Browser @('network', 'requests', '--filter', "/api/crm/${module}Change/list")).requests
            if (!$requests.Count) { throw "Missing $module list request" }
            foreach ($request in $requests) {
                if ([Uri]::UnescapeDataString($request.url) -notmatch 'status=待提交') { throw "Wrong initial filter for $module/$role" }
            }
            if ($role -ne 'admin') { continue }
            Click '展开编辑'
            Browser @('wait', '--fn', "document.querySelector('.semi-modal textarea')?.getBoundingClientRect().width >= 650") | Out-Null
            $width = Js "document.querySelector('.semi-modal textarea').getBoundingClientRect().width"
            if ($width -lt 650) { throw 'Expanded reason editor is too narrow' }
            $longReason = ('已与客户沟通付款流程，正在等待内部审批。' * 30) + "`n补充说明：下周继续跟进。"
            Browser @('fill', '.semi-modal textarea', $longReason) | Out-Null
            Click '取消'
            Browser @('wait', '--fn', "!document.querySelector('.semi-modal textarea')") | Out-Null
            if ((Js "document.querySelector('textarea.semi-input-textarea').value") -ne $row.changeReason) { throw 'Cancel changed the row' }
            foreach ($action in @('保存', '提交')) {
                Click '展开编辑'
                Browser @('fill', '.semi-modal textarea', $longReason) | Out-Null
                Click '应用到本行'
                Browser @('wait', '--fn', "!document.querySelector('.semi-modal textarea')") | Out-Null
                if ((Js "document.querySelector('textarea.semi-input-textarea').value") -ne $longReason) { throw 'Apply lost long text or newlines' }
                Click '展开编辑'
                if ((Js "document.querySelector('.semi-modal textarea').value") -ne $longReason) { throw 'Reopen lost the applied draft' }
                Click '取消'
                Browser @('wait', '--fn', "!document.querySelector('.semi-modal textarea')") | Out-Null
                Click $action
                $endpoint = if ($action -eq '保存') { 'save' } else { 'submit' }
                $requests = (Browser @('network', 'requests', '--filter', "/api/crm/${module}Change/$endpoint")).requests
                $detail = Browser @('network', 'request', $requests[-1].requestId)
                if (($detail.postData | ConvertFrom-Json).changeReason -ne $longReason) { throw "$action sent an outdated reason" }
                Browser @('wait', '--text', '展开编辑') | Out-Null
            }
        }
    }
    foreach ($module in @('invoice', 'payment')) {
        Write-Host "Checking $module edit layout..."
        Browser @('set', 'viewport', '1440', '900') | Out-Null
        Browser @('open', "$BaseUrl/$module/list") | Out-Null
        Browser @('wait', '--text', '编辑') | Out-Null
        Click '编辑'
        Browser @('wait', '--fn', "!!document.querySelector('.crm-finance-edit-grid')") | Out-Null
        Js @'
const grid = document.querySelector('.crm-finance-edit-grid');
const field = label => Array.from(grid.children).find(e => e.querySelector('.semi-compat-form-label')?.textContent.startsWith(label));
for (const [left, right] of [['关注标识', '客户名称'], ['预计变更时间', '本次变更次数']]) {
    const a = field(left).getBoundingClientRect(), b = field(right).getBoundingClientRect();
    if (Math.abs(a.top - b.top) > 2 || b.left <= a.left) throw Error(left + ' / ' + right + ' must share a row');
    if (Math.abs(a.width - b.width) > 1) throw Error(left + ' / ' + right + ' must have equal widths');
}
if (field('变更原因').getBoundingClientRect().width < grid.getBoundingClientRect().width - 2) throw Error('Reason must span the form');
const modal = document.querySelector('.semi-modal').getBoundingClientRect();
if (modal.top < 0 || modal.bottom > innerHeight) throw Error('Finance dialog is outside the viewport');
'@ | Out-Null
        Browser @('set', 'viewport', '390', '844') | Out-Null
        Js @'
const grid = document.querySelector('.crm-finance-edit-grid');
if (getComputedStyle(grid).gridTemplateColumns.split(' ').length !== 1) throw Error('Mobile form must use one column');
if (grid.getBoundingClientRect().right > innerWidth) throw Error('Form overflows the mobile viewport');
'@ | Out-Null
        Browser @('set', 'viewport', '1440', '1100') | Out-Null
    }
    Write-Host 'Checking customer service form alignment...'
    $row.focus = '预计本季完成'
    MockApi 'staff'
    Browser @('open', "$BaseUrl/care/done") | Out-Null
    Browser @('wait', '--text', '修改') | Out-Null
    Click '修改'
    Browser @('wait', '--fn', "!!document.querySelector('.crm-service-edit-grid')") | Out-Null
    Js @'
const grid = document.querySelector('.crm-service-edit-grid');
const field = label => Array.from(grid.querySelectorAll('.semi-compat-form-item')).find(e => e.querySelector('.semi-compat-form-label')?.textContent.startsWith(label)).getBoundingClientRect();
for (const [a, b] of [['客户名称', '客户经理'], ['计划年份', '服务次数'], ['下发日期', '截止日期'], ['完成时间', '客户对接人']]) {
    const left = field(a), right = field(b);
    if (Math.abs(left.width - right.width) > 1 || Math.abs(left.top - right.top) > 1) throw Error('Unequal two-column row: ' + a);
    if (Math.abs(left.left - grid.getBoundingClientRect().left) > 1 || Math.abs(right.right - grid.getBoundingClientRect().right) > 1) throw Error('Row edges are not aligned');
}
const triple = ['关注标识', '服务类型', '完成方式'].map(field);
if (triple.some(r => Math.abs(r.width - triple[0].width) > 1 || Math.abs(r.top - triple[0].top) > 1)) throw Error('Unequal three-column row');
if (Math.abs(triple[2].right - grid.getBoundingClientRect().right) > 1) throw Error('Third column does not fill the row');
'@ | Out-Null
    Browser @('screenshot', (Join-Path $PSScriptRoot '../output/form-comfort-service-done.png')) | Out-Null
    Browser @('set', 'viewport', '390', '844') | Out-Null
    Browser @('screenshot', (Join-Path $PSScriptRoot '../output/form-comfort-service-done-mobile.png')) | Out-Null
    Js @'
const grid = document.querySelector('.crm-service-edit-grid');
const modal = document.querySelector('.semi-modal').getBoundingClientRect();
if (getComputedStyle(grid).gridTemplateColumns.split(' ').length !== 1 || getComputedStyle(document.querySelector('.crm-service-edit-triple')).gridTemplateColumns.split(' ').length !== 1) throw Error('Mobile service form must use one column');
if (modal.left < 0 || modal.right > innerWidth || modal.top < 0 || modal.bottom > innerHeight) throw Error('Mobile dialog is out of view: ' + JSON.stringify(modal));
'@ | Out-Null
    Browser @('set', 'viewport', '1440', '1100') | Out-Null
    $uploadFixture = Join-Path ([IO.Path]::GetTempPath()) ('crm-import-' + [guid]::NewGuid().ToString('N') + '.xlsx')
    [IO.File]::WriteAllText($uploadFixture, 'UI fixture only; import API is mocked.')
    foreach ($account in @(@{ Role = 'admin'; Id = 1; Name = 'admin' }, @{ Role = 'data_entry'; Id = 999; Name = 'new-department-admin' }, @{ Role = 'sysadmin'; Id = 2; Name = 'other-admin' }, @{ Role = 'staff'; Id = 3; Name = 'staff' })) {
        Write-Host "Checking issue import for $($account.Role)..."
        MockApi $account.Role $account.Id $account.Name
        Browser @('open', "$BaseUrl/issue/list") | Out-Null
        Browser @('wait', '--fn', "Array.from(document.querySelectorAll('button')).some(b => b.textContent.trim() === '导入' && !b.disabled)") | Out-Null
        Browser @('network', 'requests', '--clear') | Out-Null
        Write-Host '  Selecting the import file...'
        Browser @('upload', 'input[type=file][accept=".xlsx,.xls"]', $uploadFixture) | Out-Null
        if ($account.Id -eq 1 -or $account.Role -eq 'data_entry') {
            Write-Host '  Waiting for admin confirmation...'
            Browser @('wait', '--text', '导入确认') | Out-Null
            if ((Browser @('network', 'requests', '--filter', '/api/crm/issue/importData')).requests.Count) { throw 'Admin upload ran before confirmation' }
            Js "if (!document.querySelector('.semi-modal').textContent.includes('全部数据（包括异常问题）')) throw Error('Admin confirmation is inaccurate')" | Out-Null
            Click '取消'
            Browser @('wait', '--fn', "!document.querySelector('.semi-modal')") | Out-Null
            if ((Browser @('network', 'requests', '--filter', '/api/crm/issue/importData')).requests.Count) { throw 'Cancel uploaded the file' }
            Browser @('upload', 'input[type=file][accept=".xlsx,.xls"]', $uploadFixture) | Out-Null
            Browser @('wait', '--text', '导入确认') | Out-Null
            Click '确认导入'
        }
        Write-Host '  Waiting for import result...'
        Browser @('wait', '--text', '导入结果') | Out-Null
        $requests = (Browser @('network', 'requests', '--filter', '/api/crm/issue/importData')).requests
        if ($requests.Count -ne 1) { throw 'Expected exactly one upload' }
        Js "if (Array.from(document.querySelectorAll('.semi-modal')).some(e => e.textContent.includes('导入确认'))) throw Error('Unexpected import confirmation')" | Out-Null
    }
    Write-Host 'PASS: finance/service layouts, mobile width, pending defaults, long text editing and account-specific import confirmation.'
} catch {
    Browser @('screenshot', (Join-Path $PSScriptRoot '../output/form-comfort-failure.png')) | Out-Null
    Write-Host (Browser @('get', 'url') | ConvertTo-Json -Compress)
    Write-Host (Browser @('errors') | ConvertTo-Json -Compress)
    throw
} finally {
    Browser @('close') | Out-Null
    Remove-Item -LiteralPath $launchLog, $launchError -ErrorAction SilentlyContinue
    if ($uploadFixture) { Remove-Item -LiteralPath $uploadFixture -ErrorAction SilentlyContinue }
}
