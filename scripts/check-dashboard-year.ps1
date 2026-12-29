param([switch]$Baseline)
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    $out = Join-Path $repo 'tmp/cross-year-check'
    New-Item -ItemType Directory -Force -Path $out | Out-Null
    $modules = Get-ChildItem -LiteralPath 'RuoYi-Vue-master' -Directory | ForEach-Object { Join-Path $_.FullName 'target/classes' }
    $cp = (@($out) + $modules + @((Join-Path $repo 'tmp/record-sort-check/lib/*'))) -join ';'
    $system = 'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/'
    $sources = @('utils/CrmDashboardYearScope.java','utils/CrmContractDashboardScope.java','utils/CrmDashboardQueryScope.java',
        'utils/CrmCompletedTemplateConfig.java','mapper/CrmCompletedDataMapper.java','service/ICrmCompletedService.java',
        'service/impl/CrmCompletedServiceImpl.java','service/impl/CrmDashboardServiceImpl.java','service/impl/CrmDashboardDetailServiceImpl.java') | ForEach-Object { $system + $_ }
    $sources += @('RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmDashboardController.java',
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmCompletedAnalysisController.java',
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmInvoiceController.java',
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmPaymentController.java',
        'RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/controller/CrmDashboardYearCheck.java')
    & javac -encoding UTF-8 -cp $cp -d $out @sources
    if ($LASTEXITCODE -ne 0) { throw 'Cross-year targeted compilation failed' }
    $checkArgs = @()
    if ($Baseline) {
        if (-not $env:MYSQL_PWD) { throw 'Set MYSQL_PWD for read-only baseline comparison' }
        $old = Join-Path $out 'before'
        New-Item -ItemType Directory -Force -Path $old | Out-Null
        & javac -encoding UTF-8 -cp $cp -d $old ('tmp/cross-year-before/' + $system + 'service/impl/CrmDashboardServiceImpl.java')
        if ($LASTEXITCODE -ne 0) { throw 'Baseline targeted compilation failed' }
        $checkArgs = @($old)
    }
    & java '-Dfile.encoding=UTF-8' -ea -cp $cp com.ruoyi.system.controller.CrmDashboardYearCheck @checkArgs
    if ($LASTEXITCODE -ne 0) { throw 'Cross-year regression failed' }
    & node scripts/check-dashboard-unified.cjs
    if ($LASTEXITCODE -ne 0) { throw 'Year selector regression failed' }
} finally { Pop-Location }
