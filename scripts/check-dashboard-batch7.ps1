param([string]$LibDirectory = 'tmp/record-sort-check/lib', [switch]$Database)
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    $checkDir = Join-Path $repo 'tmp/dashboard-batch7-check'
    New-Item -ItemType Directory -Force -Path $checkDir | Out-Null
    & node scripts/check-current.cjs check_java_module_boundaries.py
    if ($LASTEXITCODE -ne 0) { throw 'Java module boundary check failed' }
    $systemDir = Join-Path $checkDir 'system'
    $adminDir = Join-Path $checkDir 'admin'
    New-Item -ItemType Directory -Force -Path $systemDir, $adminDir | Out-Null
    $libs = Get-ChildItem -LiteralPath $LibDirectory -Filter '*.jar' | Where-Object { $_.Name -notlike 'ruoyi-*' } | ForEach-Object FullName
    $systemCp = (@($systemDir, 'RuoYi-Vue-master/ruoyi-system/target/classes', 'RuoYi-Vue-master/ruoyi-common/target/classes') + $libs) -join ';'
    $system = 'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/'
    $sources = @('utils/CrmDepartmentReportScope.java','utils/CrmDataScopeUtils.java','utils/CrmBusinessLeadPermissionUtils.java','utils/CrmBusinessPromotionPermissionUtils.java','utils/CrmNamedDataExemption.java','mapper/CrmDepartmentReportMapper.java','mapper/CrmDashboardMapper.java','service/impl/CrmCompletedServiceImpl.java','service/impl/CrmDashboardServiceImpl.java','service/impl/CrmDashboardDetailServiceImpl.java') | ForEach-Object { $system + $_ }
    $sources += $system + 'mapper/SysUserMapper.java'
    $sources += $system + 'utils/CrmContractDashboardScope.java'
    $sources += $system + 'utils/CrmDashboardQueryScope.java'
    $sources += 'RuoYi-Vue-master/ruoyi-system/src/test/java/com/ruoyi/system/service/impl/CrmCompletedReportCheck.java'
    & javac -encoding UTF-8 -proc:none -cp $systemCp -sourcepath 'RuoYi-Vue-master/ruoyi-system/src/main/java' -d $systemDir @sources
    if ($LASTEXITCODE -ne 0) { throw 'System-only report compilation failed' }
    & java '-Dfile.encoding=UTF-8' -ea -cp $systemCp com.ruoyi.system.service.impl.CrmCompletedReportCheck
    if ($LASTEXITCODE -ne 0) { throw 'Completed report alignment failed' }
    $classpath = (@($adminDir, $systemDir, 'RuoYi-Vue-master/ruoyi-admin/target/classes',
        'RuoYi-Vue-master/ruoyi-framework/target/classes', 'RuoYi-Vue-master/ruoyi-system/target/classes',
        'RuoYi-Vue-master/ruoyi-common/target/classes') + $libs) -join ';'
    & javac -encoding UTF-8 -proc:none -cp $classpath -sourcepath 'RuoYi-Vue-master/ruoyi-admin/src/main/java' -d $adminDir @(
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmDashboardController.java',
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmDepartmentReportController.java',
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmScopeController.java',
        'RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/controller/CrmDepartmentReportArchiveCheck.java'
    )
    if ($LASTEXITCODE -ne 0) { throw 'Admin-only report compilation failed' }
    $env:CRM_REPORT_ARCHIVE_CHECK_FIXTURE = Join-Path $checkDir 'archive-fixture.json'
    & node scripts/check-department-report.mjs
    if ($LASTEXITCODE -ne 0) { throw 'Department report check failed' }
    if ($Database -and -not $env:MYSQL_PWD) { throw 'Set MYSQL_PWD to enable temporary-table checks' }
    $previousPassword = $env:MYSQL_PWD
    try {
        if (-not $Database) { Remove-Item Env:MYSQL_PWD -ErrorAction SilentlyContinue }
        & java '-Dfile.encoding=UTF-8' -ea -cp $classpath com.ruoyi.system.controller.CrmDepartmentReportArchiveCheck
        if ($LASTEXITCODE -ne 0) { throw 'Batch 7 check failed' }
    } finally { $env:MYSQL_PWD = $previousPassword }
} finally { Remove-Item Env:CRM_REPORT_ARCHIVE_CHECK_FIXTURE -ErrorAction SilentlyContinue; Pop-Location }
