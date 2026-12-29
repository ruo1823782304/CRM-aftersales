param([switch]$Database)
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    $out = Join-Path $repo 'tmp/contract-workspace-check'
    New-Item -ItemType Directory -Force $out | Out-Null
    $modules = Get-ChildItem RuoYi-Vue-master -Directory | ForEach-Object { Join-Path $_.FullName 'target/classes' }
    $cp = (@($out) + $modules + @((Join-Path $repo 'tmp/record-sort-check/lib/*'))) -join ';'
    $system = 'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/'
    $sources = @('utils/CrmDashboardQueryScope.java','utils/CrmContractDashboardScope.java','utils/CrmDataScopeUtils.java','utils/CrmNamedDataExemption.java',
        'utils/CrmBusinessLeadPermissionUtils.java','utils/CrmDepartmentReportScope.java','mapper/SysUserMapper.java','mapper/CrmDashboardMapper.java',
        'service/impl/CrmCompletedServiceImpl.java','service/impl/CrmDashboardServiceImpl.java','service/impl/CrmDashboardDetailServiceImpl.java') | ForEach-Object { $system + $_ }
    $sources += @('RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmDashboardController.java',
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmDepartmentReportController.java',
        'RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/controller/CrmContractWorkspaceCheck.java')
    & javac -encoding UTF-8 -cp $cp -d $out @sources
    if ($LASTEXITCODE -ne 0) { throw 'Contract targeted compilation failed' }
    $checkArgs = @()
    if ($Database) {
        if (-not $env:MYSQL_PWD) { throw 'Set MYSQL_PWD for connection-local temporary-table checks' }
        $checkArgs = @('--database')
    }
    & java '-Dfile.encoding=UTF-8' -ea -cp $cp com.ruoyi.system.controller.CrmContractWorkspaceCheck @checkArgs
    if ($LASTEXITCODE -ne 0) { throw 'Contract workspace check failed' }
    & node scripts/check-contract-workspace.cjs
    if ($LASTEXITCODE -ne 0) { throw 'Contract frontend check failed' }
} finally { Pop-Location }
