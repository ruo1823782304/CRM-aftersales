param([string]$LibDirectory = 'tmp/record-sort-check/lib', [switch]$Database)
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    $checkDir = Join-Path $repo 'tmp/dashboard-batch4-check'
    New-Item -ItemType Directory -Force -Path $checkDir | Out-Null
    $moduleDirs = Get-ChildItem -LiteralPath 'RuoYi-Vue-master' -Directory | ForEach-Object { Join-Path $_.FullName 'target/classes' }
    $classpath = (@($checkDir) + $moduleDirs + @((Join-Path (Resolve-Path -LiteralPath $LibDirectory).Path '*'))) -join ';'
    $system = 'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/'
    $sources = @(
        'domain/CrmBusinessLead.java', 'domain/CrmBusinessPromotion.java', 'domain/CrmWeeklyUpdateLog.java', 'domain/CrmMarketPromotion.java'
        'mapper/CrmMarketPromotionMapper.java'
        'mapper/CrmBusinessLeadMapper.java', 'mapper/CrmWeeklyUpdateLogMapper.java', 'mapper/CrmDashboardMapper.java'
        'service/ICrmDashboardService.java', 'service/ICrmWeeklyReportService.java'
        'utils/CrmLeadModificationSummary.java', 'utils/CrmPromotionWeeklySubmission.java', 'utils/CrmWeeklyDataValidator.java'
        'service/impl/CrmBusinessLeadServiceImpl.java', 'service/impl/CrmBusinessPromotionServiceImpl.java'
        'service/impl/CrmWeeklyReportServiceImpl.java', 'service/impl/CrmDashboardServiceImpl.java'
    ) | ForEach-Object { $system + $_ }
    $sources += @(
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmImportUtils.java'
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmBusinessPromotionController.java'
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmWeeklyReportController.java'
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmDashboardController.java'
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/agent/CrmAgentData.java'
        'RuoYi-Vue-master/ruoyi-system/src/test/java/com/ruoyi/system/service/impl/CrmDashboardBatch4Check.java'
    )
    & javac -encoding UTF-8 -cp $classpath -d $checkDir @sources
    if ($LASTEXITCODE -ne 0) { throw 'Batch 4 targeted compilation failed' }
    $checkArgs = @()
    if ($Database) {
        if (-not $env:MYSQL_PWD) { throw 'Set MYSQL_PWD for database temporary-table checks' }
        $checkArgs = @('jdbc:mysql://localhost:3306/crm_db?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true', 'root')
    }
    & java '-Dfile.encoding=UTF-8' -ea -cp $classpath com.ruoyi.system.service.impl.CrmDashboardBatch4Check @checkArgs
    if ($LASTEXITCODE -ne 0) { throw 'Batch 4 check failed' }
} finally { Pop-Location }
