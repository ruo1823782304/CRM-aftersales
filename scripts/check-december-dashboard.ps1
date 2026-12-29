param([switch]$Database)
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    $out = Join-Path $repo 'tmp/december-dashboard-check'
    New-Item -ItemType Directory -Force -Path $out | Out-Null
    $modules = Get-ChildItem -LiteralPath 'RuoYi-Vue-master' -Directory | ForEach-Object { Join-Path $_.FullName 'target/classes' }
    $classpath = (@($out) + $modules + @((Join-Path $repo 'tmp/record-sort-check/lib/*'))) -join ';'
    $system = 'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/'
    & javac -encoding UTF-8 -cp $classpath -d $out @(
        'RuoYi-Vue-master/ruoyi-common/src/main/java/com/ruoyi/common/core/domain/BaseEntity.java'
        'RuoYi-Vue-master/ruoyi-framework/src/main/java/com/ruoyi/framework/web/service/CrmEditBodyAdvice.java'
        ($system + 'utils/CrmCompletedTemplateConfig.java')
        ($system + 'utils/CrmCompletedWorkbookUtils.java')
        ($system + 'service/impl/CrmContractServiceImpl.java')
        ($system + 'domain/CrmBidInfo.java')
        ($system + 'mapper/CrmDashboardMapper.java')
        ($system + 'utils/CrmRecordSort.java')
        ($system + 'service/impl/CrmDashboardServiceImpl.java')
        ($system + 'service/impl/CrmDashboardDetailServiceImpl.java')
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmBidInfoController.java'
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmImportUtils.java'
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmContractController.java'
        'RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/controller/CrmContractControllerTest.java'
        'RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/controller/CrmBidInfoControllerTest.java'
        'RuoYi-Vue-master/ruoyi-system/src/test/java/com/ruoyi/system/service/impl/CrmCompletedServiceImplTest.java'
        'RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/controller/CrmDecemberDashboardCheck.java'
    )
    if ($LASTEXITCODE -ne 0) { throw 'Targeted Java compilation failed' }
    $checkArgs = @()
    if ($Database) {
        if (-not $env:MYSQL_PWD) { throw 'Set MYSQL_PWD for temporary-table checks' }
        $checkArgs = @('--database')
    }
    & java '-Dfile.encoding=UTF-8' -ea -cp $classpath com.ruoyi.system.controller.CrmDecemberDashboardCheck @checkArgs
    if ($LASTEXITCODE -ne 0) { throw 'December dashboard checks failed' }
    & java '-Dfile.encoding=UTF-8' -ea -cp $classpath com.ruoyi.system.controller.CrmContractControllerTest
    if ($LASTEXITCODE -ne 0) { throw 'Contract edit rules failed' }
    & java '-Dfile.encoding=UTF-8' -ea -cp $classpath com.ruoyi.system.service.impl.CrmCompletedServiceImplTest
    if ($LASTEXITCODE -ne 0) { throw 'Completed import rules failed' }
} finally { Pop-Location }
