param([string]$LibDirectory = 'tmp/record-sort-check/lib', [switch]$ExcelOnly)
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    $out = Join-Path $repo 'tmp/promotion-signing-check'
    New-Item -ItemType Directory -Force -Path $out | Out-Null
    $modules = Get-ChildItem -LiteralPath 'RuoYi-Vue-master' -Directory | ForEach-Object { Join-Path $_.FullName 'target/classes' }
    $cp = (@($out) + $modules + @((Join-Path (Resolve-Path -LiteralPath $LibDirectory).Path '*'))) -join ';'
    $system = 'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/'
    $sources = @('domain/CrmBusinessPromotion.java','domain/CrmBusinessLead.java','domain/CrmContract.java',
        'domain/CrmInvoice.java','domain/CrmPayment.java','domain/CrmIssue.java','domain/CrmPatch.java','domain/CrmCustomerServiceDone.java',
        'domain/CrmMojiadi.java','domain/CrmProjectHandover.java','domain/CrmBidInfo.java',
        'mapper/CrmDashboardMapper.java','mapper/SysUserMapper.java','utils/CrmWeeklyDataValidator.java',
        'utils/CrmSigningChangeRules.java','utils/CrmCustomerServiceTaskPlanner.java','utils/CrmFieldWorkbookRules.java',
        'utils/CrmRecordSort.java','utils/CrmBusinessPromotionPermissionUtils.java','utils/CrmBusinessLeadPermissionUtils.java',
        'utils/CrmContractDashboardScope.java','utils/CrmDepartmentReportScope.java','utils/CrmRoleLevelUtils.java',
        'utils/CrmDataScopeUtils.java','utils/CrmNamedDataExemption.java',
        'service/impl/CrmBusinessPromotionServiceImpl.java','service/impl/CrmDashboardServiceImpl.java') | ForEach-Object { $system + $_ }
    $sources += @(
        'RuoYi-Vue-master/ruoyi-common/src/main/java/com/ruoyi/common/utils/poi/CrmExcelDates.java'
        'RuoYi-Vue-master/ruoyi-common/src/main/java/com/ruoyi/common/utils/poi/ExcelUtil.java'
        'RuoYi-Vue-master/ruoyi-common/src/main/java/com/ruoyi/common/utils/poi/CrmFieldWorkbookHook.java'
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmBusinessPromotionController.java'
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmBusinessLeadController.java'
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmImportUtils.java'
        'RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/system/service/impl/CrmDashboardChapter3Check.java'
        'RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/system/service/impl/CrmPromotionSigningCheck.java'
    )
    & javac -encoding UTF-8 -cp $cp -d $out @sources
    if ($LASTEXITCODE -ne 0) { throw 'Promotion signing targeted compilation failed' }
    if (-not $ExcelOnly -and -not $env:MYSQL_PWD) { throw 'Set MYSQL_PWD for connection-local temporary-table checks' }
    if ($ExcelOnly) { & java '-Dfile.encoding=UTF-8' -ea -cp $cp com.ruoyi.system.service.impl.CrmPromotionSigningCheck '--excel-only' }
    else { & java '-Dfile.encoding=UTF-8' -ea -cp $cp com.ruoyi.system.service.impl.CrmPromotionSigningCheck }
    if ($LASTEXITCODE -ne 0) { throw 'Promotion signing check failed' }
} finally { Pop-Location }
