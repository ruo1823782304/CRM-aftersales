param([string]$LibDirectory = 'tmp/record-sort-check/lib', [switch]$Database)
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    # 分模块定向编译，不打包、不重启、不连接业务数据库。
    $checkDir = Join-Path $repo 'tmp/customer-service-excel-check'
    $commonDir = Join-Path $checkDir 'common'
    $systemDir = Join-Path $checkDir 'system'
    $adminDir = Join-Path $checkDir 'admin'
    New-Item -ItemType Directory -Force -Path $commonDir, $systemDir, $adminDir | Out-Null
    $libs = (Get-ChildItem -LiteralPath (Resolve-Path -LiteralPath $LibDirectory).Path -Filter '*.jar' |
        Where-Object { $_.Name -notlike 'ruoyi-*' } | ForEach-Object FullName) -join ';'
    $commonCp = @($commonDir, 'RuoYi-Vue-master/ruoyi-common/target/classes', $libs) -join ';'
    $sources = @('CrmExcelDates.java', 'CrmFieldWorkbookHook.java', 'ExcelUtil.java') |
        ForEach-Object { 'RuoYi-Vue-master/ruoyi-common/src/main/java/com/ruoyi/common/utils/poi/' + $_ }
    & javac -parameters -encoding UTF-8 -cp $commonCp -d $commonDir @sources
    if ($LASTEXITCODE -ne 0) { throw 'Customer service common-only compilation failed' }
    $systemCp = @($systemDir, $commonDir, 'RuoYi-Vue-master/ruoyi-system/target/classes', 'RuoYi-Vue-master/ruoyi-common/target/classes', $libs) -join ';'
    $sources = @('domain/CrmCustomerServiceDone.java', 'mapper/CrmCustomerServiceDoneMapper.java',
        'service/impl/CrmCustomerServiceDoneServiceImpl.java', 'service/impl/CrmCustomerServiceTaskService.java', 'utils/CrmRecordSort.java',
        'service/impl/CrmWeeklyReportServiceImpl.java', 'mapper/CrmWeeklyUpdateLogMapper.java', 'utils/CrmWeeklyDataValidator.java',
        'utils/CrmCustomerServiceTaskPlanner.java', 'mapper/CrmDashboardMapper.java',
        'service/impl/CrmDashboardServiceImpl.java', 'service/impl/CrmDashboardDetailServiceImpl.java') |
        ForEach-Object { 'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/' + $_ }
    $sources += @('service/impl/CrmCustomerServiceTaskServiceTest.java', 'service/impl/CrmCustomerServiceDoneServiceImplTest.java',
        'service/impl/CrmCustomerServiceSubmissionTest.java', 'service/impl/CrmCustomerServiceDashboardTest.java') |
        ForEach-Object { 'RuoYi-Vue-master/ruoyi-system/src/test/java/com/ruoyi/system/' + $_ }
    & javac -parameters -encoding UTF-8 -cp $systemCp -sourcepath 'RuoYi-Vue-master/ruoyi-system/src/main/java' -d $systemDir @sources
    if ($LASTEXITCODE -ne 0) { throw 'Customer service system-only compilation failed' }
    & java '-Dfile.encoding=UTF-8' -ea -cp $systemCp com.ruoyi.system.service.impl.CrmCustomerServiceDoneServiceImplTest
    if ($LASTEXITCODE -ne 0) { throw 'Customer service save checks failed' }
    & java '-Dfile.encoding=UTF-8' -ea -cp $systemCp com.ruoyi.system.service.impl.CrmCustomerServiceSubmissionTest
    if ($LASTEXITCODE -ne 0) { throw 'Customer service submission snapshot checks failed' }
    $databaseArgs = @()
    if ($Database) {
        if (-not $env:MYSQL_PWD) { throw 'Set MYSQL_PWD for connection-local temporary-table checks' }
        $databaseArgs = @('--database')
    }
    & java '-Dfile.encoding=UTF-8' -ea -cp $systemCp com.ruoyi.system.service.impl.CrmCustomerServiceDashboardTest @databaseArgs
    if ($LASTEXITCODE -ne 0) { throw 'Customer service dashboard checks failed' }
    $modules = @('ruoyi-admin', 'ruoyi-framework', 'ruoyi-system', 'ruoyi-common', 'ruoyi-quartz', 'ruoyi-generator') |
        ForEach-Object { Join-Path $repo "RuoYi-Vue-master/$_/target/classes" }
    $adminCp = (@($adminDir, $systemDir, $commonDir) + $modules + @($libs)) -join ';'
    $sources = @('RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmCustomerServiceDoneController.java',
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmImportUtils.java',
        'RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/controller/CrmCustomerServiceDoneControllerTest.java',
        'RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/controller/CrmBusinessDateRulesTest.java',
        'RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/controller/CrmImportUtilsTest.java')
    $sources += @('CrmIssueController', 'CrmPatchController', 'CrmMojiadiController', 'CrmBidInfoController',
        'CrmProjectForecastController', 'CrmBusinessLeadController', 'CrmProjectHandoverController', 'CrmDispatchController') |
        ForEach-Object { "RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/$_.java" }
    & javac -parameters -encoding UTF-8 -cp $adminCp -d $adminDir @sources
    if ($LASTEXITCODE -ne 0) { throw 'Customer service admin compilation failed' }
    foreach ($check in @('CrmCustomerServiceDoneControllerTest', 'CrmBusinessDateRulesTest', 'CrmImportUtilsTest')) {
        & java '-Dfile.encoding=UTF-8' -ea -cp $adminCp "com.ruoyi.system.controller.$check"
        if ($LASTEXITCODE -ne 0) { throw "Customer service Excel/date check failed: $check" }
    }
} finally { Pop-Location }
