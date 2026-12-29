param([string]$LibDirectory = 'tmp/record-sort-check/lib')
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    $checkDir = Join-Path $repo 'tmp/customer-defaults-check'
    New-Item -ItemType Directory -Force -Path $checkDir | Out-Null
    $moduleDirs = Get-ChildItem -LiteralPath 'RuoYi-Vue-master' -Directory | ForEach-Object { Join-Path $_.FullName 'target/classes' }
    $cp = (@($checkDir) + $moduleDirs + @((Join-Path (Resolve-Path -LiteralPath $LibDirectory).Path '*'))) -join ';'
    $system = 'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/'
    $sources = @('domain/CrmCustomer.java','mapper/CrmCustomerMapper.java','mapper/CrmMojiadiMapper.java',
        'mapper/CrmIssueMapper.java','service/ICrmIssueService.java',
        'mapper/SysUserMapper.java','utils/CrmCustomerNames.java','utils/CrmDataScopeUtils.java','utils/CrmRecordSort.java',
        'service/impl/CrmCustomerServiceImpl.java','service/impl/CrmContractServiceImpl.java',
        'service/impl/CrmInvoiceServiceImpl.java','service/impl/CrmPaymentServiceImpl.java',
        'service/impl/CrmInvoiceChangeServiceImpl.java','service/impl/CrmPaymentChangeServiceImpl.java',
        'service/impl/CrmIssueServiceImpl.java','service/impl/CrmPatchServiceImpl.java',
        'service/impl/CrmBusinessLeadServiceImpl.java','service/impl/CrmBusinessPromotionServiceImpl.java',
        'service/impl/CrmBidInfoServiceImpl.java','service/impl/CrmSigningChangeServiceImpl.java',
        'service/impl/CrmProjectHandoverServiceImpl.java','service/impl/CrmMojiadiServiceImpl.java',
        'service/impl/CrmCustomerServiceServiceImpl.java','service/impl/CrmCustomerServiceDoneServiceImpl.java',
        'service/impl/CrmVisitServiceImpl.java','service/impl/CrmInspectionServiceImpl.java',
        'service/impl/CrmOtherServiceServiceImpl.java','service/impl/CrmForecastServiceImpl.java',
        'service/impl/CrmProjectForecastServiceImpl.java','service/impl/CrmCompletedServiceImpl.java',
        'service/impl/CrmDispatchServiceImpl.java') | ForEach-Object { $system + $_ }
    $sources += @('CrmCustomerController.java','CrmBidInfoController.java','CrmImportUtils.java') | ForEach-Object { 'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/' + $_ }
    $sources += @('ExcelUtil.java','CrmExcelDates.java') | ForEach-Object { 'RuoYi-Vue-master/ruoyi-common/src/main/java/com/ruoyi/common/utils/poi/' + $_ }
    $sources += 'RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/controller/CrmBidInfoControllerTest.java'
    $sources += 'RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/controller/CrmCustomerDefaultsCheck.java'
    & javac -encoding UTF-8 -cp $cp -d $checkDir @sources
    if ($LASTEXITCODE -ne 0) { throw 'Customer/default-scope targeted compilation failed' }
    if (-not $env:MYSQL_PWD) { throw 'Set MYSQL_PWD for connection-local temporary-table checks' }
    & java '-Dfile.encoding=UTF-8' -ea -cp $cp com.ruoyi.system.controller.CrmCustomerDefaultsCheck
    if ($LASTEXITCODE -ne 0) { throw 'Customer/default-scope checks failed' }
} finally { Pop-Location }
