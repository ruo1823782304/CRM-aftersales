param([switch]$Database, [string]$LibDirectory = 'tmp/record-sort-check/lib')
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    & node scripts/check-current.cjs check_java_module_boundaries.py
    if ($LASTEXITCODE -ne 0) { throw 'Java module boundary check failed' }
    $checkDir = Join-Path $repo 'tmp/lead-summary-read-check'
    $systemDir = Join-Path $checkDir 'system'
    $adminDir = Join-Path $checkDir 'admin'
    New-Item -ItemType Directory -Force -Path $systemDir, $adminDir | Out-Null
    $libs = Get-ChildItem -LiteralPath $LibDirectory -Filter '*.jar' | Where-Object { $_.Name -notlike 'ruoyi-*' } | ForEach-Object FullName
    $systemCp = (@($systemDir, 'RuoYi-Vue-master/ruoyi-system/target/classes', 'RuoYi-Vue-master/ruoyi-common/target/classes') + $libs) -join ';'
    $sources = @('domain/CrmBusinessLead.java', 'mapper/CrmBusinessLeadMapper.java', 'service/ICrmBusinessLeadService.java',
        'service/impl/CrmBusinessLeadServiceImpl.java', 'utils/CrmLeadModificationSummary.java', 'utils/CrmBusinessLeadPermissionUtils.java') |
        ForEach-Object { 'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/' + $_ }
    $sources += 'RuoYi-Vue-master/ruoyi-system/src/test/java/com/ruoyi/system/service/impl/CrmDashboardBatch4Check.java'
    & javac -parameters -encoding UTF-8 -cp $systemCp -d $systemDir @sources
    if ($LASTEXITCODE -ne 0) { throw 'Lead summary system-only compilation failed' }
    & java '-Dfile.encoding=UTF-8' -ea -cp $systemCp com.ruoyi.system.service.impl.CrmDashboardBatch4Check --summaries-only
    if ($LASTEXITCODE -ne 0) { throw 'Lead change history checks failed' }
    $modules = @('ruoyi-admin', 'ruoyi-framework', 'ruoyi-system', 'ruoyi-common', 'ruoyi-quartz', 'ruoyi-generator') |
        ForEach-Object { Join-Path $repo "RuoYi-Vue-master/$_/target/classes" }
    $adminCp = (@($adminDir, $systemDir) + $modules + @($libs)) -join ';'
    $sources = @('RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmBusinessLeadController.java',
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmImportUtils.java',
        'RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/controller/CrmLeadSummaryReadCheck.java')
    & javac -parameters -encoding UTF-8 -cp $adminCp -d $adminDir @sources
    if ($LASTEXITCODE -ne 0) { throw 'Lead summary admin compilation failed' }
    $checkArgs = @()
    if ($Database) {
        if (-not $env:MYSQL_PWD) { throw 'Set MYSQL_PWD for connection-local temporary-table checks' }
        $checkArgs = @('jdbc:mysql://127.0.0.1:3306/crm_db?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true')
    }
    & java '-Dfile.encoding=UTF-8' -ea -cp $adminCp com.ruoyi.system.controller.CrmLeadSummaryReadCheck @checkArgs
    if ($LASTEXITCODE -ne 0) { throw 'Lead summary read checks failed' }
} finally { Pop-Location }
