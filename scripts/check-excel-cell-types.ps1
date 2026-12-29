param([string]$LibDirectory = 'tmp/record-sort-check/lib')
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    & node scripts/check-current.cjs check_java_module_boundaries.py
    if ($LASTEXITCODE -ne 0) { throw 'Module boundaries failed' }
    $out = Join-Path $repo 'tmp/excel-cell-types-check'
    $common = Join-Path $out 'common'
    $system = Join-Path $out 'system'
    $admin = Join-Path $out 'admin'
    New-Item -ItemType Directory -Force -Path $common, $system, $admin | Out-Null
    $libs = Get-ChildItem -LiteralPath $LibDirectory -Filter '*.jar' | Where-Object { $_.Name -notlike 'ruoyi-*' } | ForEach-Object FullName
    $cp = (@($common, 'RuoYi-Vue-master/ruoyi-common/target/classes') + $libs) -join ';'
    & javac -encoding UTF-8 -proc:none -cp $cp -d $common 'RuoYi-Vue-master/ruoyi-common/src/main/java/com/ruoyi/common/utils/poi/ExcelUtil.java'
    if ($LASTEXITCODE -ne 0) { throw 'Common isolated compilation failed' }
    $cp = (@($system, $common, 'RuoYi-Vue-master/ruoyi-system/target/classes', 'RuoYi-Vue-master/ruoyi-common/target/classes') + $libs) -join ';'
    $sources = @('utils/CrmFieldWorkbookRules.java', 'utils/CrmCompletedTemplateConfig.java', 'utils/CrmCompletedWorkbookUtils.java', 'service/impl/CrmCompletedServiceImpl.java', 'service/impl/CrmForecastServiceImpl.java', 'service/CrmSignForecastRules.java', 'service/CrmSignForecastService.java') | ForEach-Object { "RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/$_" }
    $systemTests = @('utils/CrmExcelReadOnlyColorTest', 'service/impl/CrmForecastMonthPolicyTest', 'service/impl/CrmForecastInvoiceClassificationTest', 'service/impl/CrmForecastDiffDetailTest')
    $sources += $systemTests | ForEach-Object { "RuoYi-Vue-master/ruoyi-system/src/test/java/com/ruoyi/system/$_.java" }
    & javac -encoding UTF-8 -proc:none -cp $cp -sourcepath 'RuoYi-Vue-master/ruoyi-system/src/main/java' -d $system @sources
    if ($LASTEXITCODE -ne 0) { throw 'System isolated compilation failed' }
    foreach ($test in $systemTests) {
        & java '-Dfile.encoding=UTF-8' -ea -cp $cp ("com.ruoyi.system." + $test.Replace('/', '.'))
        if ($LASTEXITCODE -ne 0) { throw "System regression failed: $test" }
    }
    $cp = (@($admin, $system, $common) + (@('ruoyi-admin', 'ruoyi-framework', 'ruoyi-system', 'ruoyi-common') | ForEach-Object { "RuoYi-Vue-master/$_/target/classes" }) + $libs) -join ';'
    $sources = @('CrmImportUtils', 'CrmContractController', 'CrmCustomerController', 'CrmCustomerServiceController', 'CrmCustomerServiceDoneController', 'CrmDispatchController', 'CrmInvoiceController', 'CrmInvoiceChangeController', 'CrmPaymentController', 'CrmPaymentChangeController', 'CrmIssueController', 'CrmMojiadiController', 'CrmPatchController', 'CrmProjectHandoverController', 'CrmBusinessLeadController', 'CrmBusinessPromotionController', 'CrmMarketPromotionController', 'CrmSigningChangeController', 'CrmForecastController', 'CrmCompletedController', 'CrmCompletedAnalysisController', 'CrmDashboardController', 'CrmSignForecastController') | ForEach-Object { "RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/$_.java" }
    $adminTests = @('CrmExcelCellTypesTest', 'CrmBusinessDateRulesTest', 'CrmImportUtilsTest', 'CrmForecastCalculationCheck', 'CrmSignForecastBatch5Check')
    $sources += $adminTests | ForEach-Object { "RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/controller/$_.java" }
    $sources += 'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmSignForecastFormulaCheck.java'
    & javac -encoding UTF-8 -proc:none -cp $cp -d $admin @sources
    if ($LASTEXITCODE -ne 0) { throw 'Admin isolated compilation failed' }
    foreach ($test in $adminTests) {
        & java '-Dfile.encoding=UTF-8' -ea -cp $cp "com.ruoyi.system.controller.$test"
        if ($LASTEXITCODE -ne 0) { throw "Excel regression failed: $test" }
    }
} finally { Pop-Location }
