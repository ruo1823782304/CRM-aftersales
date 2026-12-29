param([string]$LibDirectory = 'tmp/record-sort-check/lib')
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    & node scripts/check-current.cjs check_java_module_boundaries.py
    if ($LASTEXITCODE -ne 0) { throw 'Java module boundary check failed' }
    $checkDir = Join-Path $repo 'tmp/forecast-calculation-check'
    $commonDir = Join-Path $checkDir 'common'
    $systemDir = Join-Path $checkDir 'system'
    $adminDir = Join-Path $checkDir 'admin'
    New-Item -ItemType Directory -Force -Path $commonDir, $systemDir, $adminDir | Out-Null
    $libs = Get-ChildItem -LiteralPath $LibDirectory -Filter '*.jar' | Where-Object { $_.Name -notlike 'ruoyi-*' } | ForEach-Object FullName
    $commonCp = (@($commonDir, 'RuoYi-Vue-master/ruoyi-common/target/classes') + $libs) -join ';'
    & javac -encoding UTF-8 -proc:none -cp $commonCp -sourcepath 'RuoYi-Vue-master/ruoyi-common/src/main/java' -d $commonDir `
        'RuoYi-Vue-master/ruoyi-common/src/main/java/com/ruoyi/common/utils/poi/ExcelUtil.java' `
        'RuoYi-Vue-master/ruoyi-common/src/main/java/com/ruoyi/common/utils/poi/CrmExcelDates.java'
    if ($LASTEXITCODE -ne 0) { throw 'Forecast calculation common-only compilation failed' }
    $systemCp = (@($systemDir, $commonDir, 'RuoYi-Vue-master/ruoyi-system/target/classes', 'RuoYi-Vue-master/ruoyi-common/target/classes') + $libs) -join ';'
    $system = 'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/'
    $sources = @('mapper/SysUserMapper.java','mapper/CrmCustomerMapper.java','mapper/CrmForecastDataMapper.java',
        'utils/CrmRoleLevelUtils.java','utils/CrmDataScopeUtils.java','utils/CrmNamedDataExemption.java',
        'utils/CrmCustomerNames.java','utils/CrmForecastDiffUtils.java','utils/CrmForecastOverviewUtils.java',
        'service/impl/CrmForecastServiceImpl.java','service/impl/CrmDashboardServiceImpl.java','service/impl/CrmDashboardDetailServiceImpl.java') | ForEach-Object { $system + $_ }
    $sources += 'RuoYi-Vue-master/ruoyi-system/src/test/java/com/ruoyi/system/utils/CrmForecastDiffUtilsTest.java'
    $sources += @('CrmForecastMonthPolicyTest','CrmForecastInvoiceClassificationTest','CrmForecastDiffDetailTest','CrmDashboardMonthlyForecastTest') | ForEach-Object {
        "RuoYi-Vue-master/ruoyi-system/src/test/java/com/ruoyi/system/service/impl/$_.java"
    }
    & javac -encoding UTF-8 -proc:none -cp $systemCp -sourcepath 'RuoYi-Vue-master/ruoyi-system/src/main/java' -d $systemDir @sources
    if ($LASTEXITCODE -ne 0) { throw 'Forecast calculation system-only compilation failed' }
    foreach ($test in @('com.ruoyi.system.utils.CrmForecastDiffUtilsTest',
        'com.ruoyi.system.service.impl.CrmForecastMonthPolicyTest',
        'com.ruoyi.system.service.impl.CrmForecastInvoiceClassificationTest',
        'com.ruoyi.system.service.impl.CrmForecastDiffDetailTest', 'com.ruoyi.system.service.impl.CrmDashboardMonthlyForecastTest')) {
        & java '-Dfile.encoding=UTF-8' -ea -cp $systemCp $test
        if ($LASTEXITCODE -ne 0) { throw "Forecast calculation regression failed: $test" }
    }
    $adminCp = (@($adminDir, $systemDir, $commonDir, 'RuoYi-Vue-master/ruoyi-admin/target/classes',
        'RuoYi-Vue-master/ruoyi-framework/target/classes', 'RuoYi-Vue-master/ruoyi-system/target/classes',
        'RuoYi-Vue-master/ruoyi-common/target/classes') + $libs) -join ';'
    & javac -encoding UTF-8 -proc:none -cp $adminCp -sourcepath 'RuoYi-Vue-master/ruoyi-admin/src/main/java' -d $adminDir `
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmForecastController.java' `
        'RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/controller/CrmForecastCalculationCheck.java'
    if ($LASTEXITCODE -ne 0) { throw 'Forecast calculation admin-only compilation failed' }
    & java '-Dfile.encoding=UTF-8' -ea -cp $adminCp com.ruoyi.system.controller.CrmForecastCalculationCheck
    if ($LASTEXITCODE -ne 0) { throw 'Forecast controller calculation regression failed' }
} finally { Pop-Location }
