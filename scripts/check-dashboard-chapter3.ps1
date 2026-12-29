param([switch]$Database, [switch]$IssueClosedOnly, [switch]$PeriodsOnly)
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    & node scripts/check-current.cjs check_java_module_boundaries.py
    if ($LASTEXITCODE -ne 0) { throw 'Java module boundary check failed' }
    $out = Join-Path $repo 'tmp/dashboard-chapter3-check'
    $systemOut = Join-Path $out 'system'
    New-Item -ItemType Directory -Force -Path $out, $systemOut | Out-Null
    $modules = @('ruoyi-admin','ruoyi-framework','ruoyi-system','ruoyi-common','ruoyi-quartz','ruoyi-generator') | ForEach-Object { Join-Path $repo "RuoYi-Vue-master/$_/target/classes" }
    $libs = Get-ChildItem -LiteralPath 'tmp/record-sort-check/lib' -Filter '*.jar' | Where-Object { $_.Name -notlike 'ruoyi-*' } | ForEach-Object FullName
    $classpath = (@($systemOut, $out) + $modules + $libs) -join ';'
    $system = 'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/'
    $sources = @('domain/CrmBusinessLead.java','mapper/CrmBusinessLeadMapper.java','mapper/CrmDashboardMapper.java',
        'utils/CrmCompletedTemplateConfig.java','utils/CrmLeadModificationSummary.java',
        'service/ICrmDashboardService.java','service/impl/CrmBusinessLeadServiceImpl.java',
        'service/impl/CrmDashboardServiceImpl.java','service/impl/CrmDashboardDetailServiceImpl.java') | ForEach-Object { $system + $_ }
    $sources += $system + 'utils/CrmContractDashboardScope.java'
    $systemClasspath = (@($systemOut, 'RuoYi-Vue-master/ruoyi-system/target/classes', 'RuoYi-Vue-master/ruoyi-common/target/classes') + $libs) -join ';'
    & javac -encoding UTF-8 -cp $systemClasspath -sourcepath 'RuoYi-Vue-master/ruoyi-system/src/main/java' -d $systemOut @sources
    if ($LASTEXITCODE -ne 0) { throw 'Chapter 3 system-only compilation failed' }
    $sources = @('RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmImportUtils.java',
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmBusinessLeadController.java',
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmDashboardController.java',
        'RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/system/service/impl/CrmDashboardChapter3Check.java')
    if ($IssueClosedOnly) { $sources = @('RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/system/service/impl/CrmDashboardChapter3Check.java') }
    & javac -encoding UTF-8 -cp $classpath -d $out @sources
    if ($LASTEXITCODE -ne 0) { throw 'Chapter 3 targeted Java compilation failed' }
    $checkArgs = @()
    if ($Database -or $IssueClosedOnly -or $PeriodsOnly) {
        if (-not $env:MYSQL_PWD) { throw 'Set MYSQL_PWD for connection-local temporary-table checks' }
        $checkArgs = @('--database')
        if ($IssueClosedOnly) { $checkArgs = @('--issue-closed-only') }
        if ($PeriodsOnly) { $checkArgs = @('--periods-only') }
    }
    & java '-Dfile.encoding=UTF-8' -ea -cp $classpath com.ruoyi.system.service.impl.CrmDashboardChapter3Check @checkArgs
    if ($LASTEXITCODE -ne 0) { throw 'Chapter 3 check failed' }
    & node scripts/check-dashboard-chapter3.cjs
    if ($LASTEXITCODE -ne 0) { throw 'Chapter 3 frontend check failed' }
} finally { Pop-Location }
