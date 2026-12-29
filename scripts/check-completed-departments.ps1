param([string]$LibDirectory, [switch]$FinanceOnly)
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    $checkDir = Join-Path $repo 'tmp/completed-department-check'
    New-Item -ItemType Directory -Path $checkDir -Force | Out-Null
    if (-not $LibDirectory) {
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
    $libs = @(Get-ChildItem -LiteralPath $LibDirectory -Filter '*.jar' | Where-Object { $_.Name -notlike 'ruoyi-*' } | ForEach-Object FullName)
    $classpath = (@($checkDir, 'RuoYi-Vue-master/ruoyi-system/target/classes', 'RuoYi-Vue-master/ruoyi-common/target/classes') + $libs) -join ';'
    $sources = @('CrmRoleLevelUtils', 'CrmDataScopeUtils', 'CrmNamedDataExemption', 'CrmChangeApprovalUtils') | ForEach-Object {
        "RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/utils/$_.java"
    }
    $sources += @('SysUserMapper', 'CrmCompletedDataMapper', 'CrmCompletedUploadMapper') | ForEach-Object {
        "RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/mapper/$_.java"
    }
    $sources += 'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/domain/CrmCompletedUpload.java'
    $sources += 'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/utils/CrmCompletedTemplateConfig.java'
    $sources += 'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/impl/CrmCompletedServiceImpl.java'
    $sources += @('CrmDashboardServiceImpl', 'CrmDashboardDetailServiceImpl', 'CrmForecastServiceImpl') | ForEach-Object {
        "RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/impl/$_.java"
    }
    $sources += 'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/CrmMarketPromotionService.java'
    $sources += 'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/utils/CrmDashboardQueryScope.java'
    $sources += @('CrmInvoiceAnomalyServiceImpl', 'CrmPaymentAnomalyServiceImpl') | ForEach-Object {
        "RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/impl/$_.java"
    }
    $sources += 'RuoYi-Vue-master/ruoyi-system/src/test/java/com/ruoyi/system/service/impl/CrmCompletedDepartmentTest.java'
    $sources += 'RuoYi-Vue-master/ruoyi-system/src/test/java/com/ruoyi/system/service/impl/CrmCompletedServiceImplTest.java'
    $sources += 'RuoYi-Vue-master/ruoyi-system/src/test/java/com/ruoyi/system/utils/CrmCompletedWorkbookUtilsTest.java'
    & node scripts/check-current.cjs check_java_module_boundaries.py
    if ($LASTEXITCODE -ne 0) { throw 'Java module boundary check failed' }
    & javac -encoding UTF-8 -proc:none -cp $classpath -sourcepath 'RuoYi-Vue-master/ruoyi-system/src/main/java' -d $checkDir @sources
    if ($LASTEXITCODE -ne 0) { throw 'Completed department targeted compilation failed' }
    $checkArgs = @()
    if ($FinanceOnly) { $checkArgs += '--finance-only' }
    & java '-Dfile.encoding=UTF-8' -cp $classpath com.ruoyi.system.service.impl.CrmCompletedDepartmentTest @checkArgs
    if ($LASTEXITCODE -ne 0) { throw 'Completed department regression failed' }
    foreach ($check in @('utils.CrmCompletedWorkbookUtilsTest', 'service.impl.CrmCompletedServiceImplTest')) {
        $checkOptions = @()
        if ($check -eq 'utils.CrmCompletedWorkbookUtilsTest') { $checkOptions = @('--keys-only') }
        & java '-Dfile.encoding=UTF-8' -cp $classpath "com.ruoyi.system.$check" @checkOptions
        if ($LASTEXITCODE -ne 0) { throw "Completed key/template regression failed: $check" }
    }
    & node scripts/check-completed-upload.cjs
    if ($LASTEXITCODE -ne 0) { throw 'Completed upload UI regression failed' }
} finally { Pop-Location }
