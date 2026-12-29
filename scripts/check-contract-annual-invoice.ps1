param([switch]$Database, [string]$LibDirectory = 'tmp/record-sort-check/lib')
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    $out = Join-Path $repo 'tmp/contract-annual-invoice-check'
    New-Item -ItemType Directory -Force -Path $out | Out-Null
    $modules = Get-ChildItem -LiteralPath 'RuoYi-Vue-master' -Directory | ForEach-Object { Join-Path $_.FullName 'target/classes' }
    $cp = (@($out) + $modules + @((Join-Path (Resolve-Path -LiteralPath $LibDirectory).Path '*'))) -join ';'
    $system = 'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/'
    $sources = @('domain/CrmContract.java', 'domain/CrmBusinessLead.java', 'domain/CrmBusinessPromotion.java',
        'domain/CrmBidInfo.java', 'domain/CrmCustomerServiceDone.java', 'domain/CrmInvoice.java',
        'domain/CrmIssue.java', 'domain/CrmMojiadi.java', 'domain/CrmPatch.java', 'domain/CrmPayment.java',
        'domain/CrmProjectHandover.java', 'utils/CrmCustomerServiceTaskPlanner.java',
        'utils/CrmWeeklyDataValidator.java', 'utils/CrmSigningChangeRules.java',
        'utils/CrmRecordSort.java', 'utils/CrmFieldWorkbookRules.java', 'utils/CrmNamedDataExemption.java',
        'utils/CrmDataScopeUtils.java', 'utils/CrmRoleLevelUtils.java', 'mapper/SysUserMapper.java') |
        ForEach-Object { $system + $_ }
    $sources += @(
        'RuoYi-Vue-master/ruoyi-common/src/main/java/com/ruoyi/common/core/domain/BaseEntity.java'
        'RuoYi-Vue-master/ruoyi-common/src/main/java/com/ruoyi/common/utils/poi/ExcelUtil.java'
        'RuoYi-Vue-master/ruoyi-common/src/main/java/com/ruoyi/common/utils/poi/CrmFieldWorkbookHook.java'
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmContractController.java'
        'RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/controller/CrmContractControllerTest.java'
        'RuoYi-Vue-master/ruoyi-system/src/test/java/com/ruoyi/system/utils/CrmWeeklyDataValidatorTest.java'
    )
    & javac -encoding UTF-8 -cp $cp -d $out @sources
    if ($LASTEXITCODE -ne 0) { throw 'Contract annual invoice targeted compilation failed' }
    & java '-Dfile.encoding=UTF-8' -ea -cp $cp com.ruoyi.system.utils.CrmWeeklyDataValidatorTest
    if ($LASTEXITCODE -ne 0) { throw 'Weekly data validation failed' }
    $checkArgs = @()
    if ($Database) {
        if (-not $env:MYSQL_PWD) { throw 'Set MYSQL_PWD for temporary-table checks' }
        $checkArgs = @('--database')
    }
    & java '-Dfile.encoding=UTF-8' -ea -cp $cp com.ruoyi.system.controller.CrmContractControllerTest @checkArgs
    if ($LASTEXITCODE -ne 0) { throw 'Contract edit/Excel check failed' }
    Write-Host 'Contract annual invoice checks passed.'
} finally { Pop-Location }
