param([string]$LibDirectory)
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    $checkDir = Join-Path $repo 'tmp/department-isolation-check'
    New-Item -ItemType Directory -Path $checkDir -Force | Out-Null
    if (-not $LibDirectory) { $LibDirectory = Join-Path $repo 'tmp/record-sort-check/lib' }
    if (-not (Test-Path -LiteralPath $LibDirectory)) {
        $LibDirectory = Join-Path $checkDir 'lib'
        New-Item -ItemType Directory -Path $LibDirectory -Force | Out-Null
        Add-Type -AssemblyName System.IO.Compression.FileSystem
        $jar = [System.IO.Compression.ZipFile]::OpenRead((Join-Path $repo 'RuoYi-Vue-master/ruoyi-admin/target/ruoyi-admin.jar'))
        try {
            foreach ($entry in $jar.Entries) {
                if ($entry.FullName.StartsWith('BOOT-INF/lib/') -and $entry.Name.EndsWith('.jar')) {
                    [System.IO.Compression.ZipFileExtensions]::ExtractToFile($entry, (Join-Path $LibDirectory $entry.Name), $true)
                }
            }
        } finally { $jar.Dispose() }
    }
    $moduleDirs = Get-ChildItem -LiteralPath 'RuoYi-Vue-master' -Directory | ForEach-Object { Join-Path $_.FullName 'target/classes' }
    $classpath = (@($checkDir) + $moduleDirs + @((Join-Path (Resolve-Path -LiteralPath $LibDirectory).Path '*'))) -join ';'
    $sources = @(
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/mapper/SysUserMapper.java'
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/domain/CrmCustomer.java'
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/mapper/CrmCustomerMapper.java'
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/utils/CrmCustomerNames.java'
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/mapper/CrmMojiadiMapper.java'
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/impl/CrmMojiadiServiceImpl.java'
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmScopeController.java'
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/utils/CrmResponsibleUserUtils.java'
        'RuoYi-Vue-master/ruoyi-system/src/test/java/com/ruoyi/system/service/impl/CrmProjectForecastServiceImplTest.java'
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/agent/CrmAgentAnnualAudit.java'
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/agent/CrmAgentBusinessData.java'
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/agent/CrmAgentCompletedLedger.java'
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/agent/CrmAgentData.java'
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/agent/CrmAgentService.java'
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/agent/CrmAgentTradeAudit.java'
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmBidInfoController.java'
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmCompletedController.java'
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmCustomerServiceController.java'
        'RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/agent/CrmAgentCheck.java'
        'RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/controller/CrmDepartmentIsolationCheck.java'
        'RuoYi-Vue-master/ruoyi-framework/src/main/java/com/ruoyi/framework/aspectj/DataScopeAspect.java'
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/mapper/CrmCustomerServiceDoneMapper.java'
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/mapper/CrmCustomerServiceMapper.java'
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/mapper/CrmDispatchTaskMapper.java'
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/mapper/CrmForecastDataMapper.java'
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/mapper/CrmInvoiceMapper.java'
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/mapper/CrmPaymentMapper.java'
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/mapper/CrmContractMapper.java'
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/CrmFieldMaintenanceService.java'
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/CrmSignForecastService.java'
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/CrmSignForecastRules.java'
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/impl/CrmBusinessLeadServiceImpl.java'
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/impl/CrmBusinessPromotionServiceImpl.java'
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/impl/CrmBusinessPromotionTaskServiceImpl.java'
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/impl/CrmCompletedServiceImpl.java'
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/impl/CrmCustomerServiceImpl.java'
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/impl/CrmCustomerServiceTaskService.java'
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/impl/CrmDispatchServiceImpl.java'
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/impl/CrmForecastServiceImpl.java'
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/impl/CrmPatchTaskServiceImpl.java'
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/impl/CrmProjectForecastServiceImpl.java'
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/impl/SysDeptServiceImpl.java'
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/impl/SysRoleServiceImpl.java'
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/impl/SysUserServiceImpl.java'
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/utils/CrmBusinessLeadPermissionUtils.java'
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/utils/CrmDataScopeUtils.java'
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/utils/CrmNamedDataExemption.java'
        'RuoYi-Vue-master/ruoyi-system/src/test/java/com/ruoyi/system/service/impl/CrmCompletedDepartmentTest.java'
        'RuoYi-Vue-master/ruoyi-system/src/test/java/com/ruoyi/system/service/impl/CrmCompletedSyncTest.java'
        'RuoYi-Vue-master/ruoyi-system/src/test/java/com/ruoyi/system/utils/CrmBusinessLeadPermissionUtilsTest.java'
        'RuoYi-Vue-master/ruoyi-system/src/test/java/com/ruoyi/system/utils/CrmNamedPersonnelScopeTest.java'
    )
    & javac -encoding UTF-8 -cp $classpath -d $checkDir @sources
    if ($LASTEXITCODE -ne 0) { throw 'Department isolation targeted compilation failed' }
    foreach ($test in @('com.ruoyi.system.controller.CrmDepartmentIsolationCheck',
        'com.ruoyi.system.utils.CrmNamedPersonnelScopeTest',
        'com.ruoyi.system.service.impl.CrmCompletedDepartmentTest',
        'com.ruoyi.system.service.impl.CrmCompletedSyncTest',
        'com.ruoyi.system.service.impl.CrmProjectForecastServiceImplTest',
        'com.ruoyi.system.utils.CrmBusinessLeadPermissionUtilsTest')) {
        & java '-Dfile.encoding=UTF-8' -ea -cp $classpath $test
        if ($LASTEXITCODE -ne 0) { throw "Department isolation regression failed: $test" }
    }
    # MYSQL_PWD enables additional EXPLAIN checks against crm_db; no statements are executed for mutation.
} finally { Pop-Location }
