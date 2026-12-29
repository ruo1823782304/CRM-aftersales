param([switch]$Database, [string]$LibDirectory = 'tmp/record-sort-check/lib')
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    & node scripts/check-current.cjs check_java_module_boundaries.py
    if ($LASTEXITCODE -ne 0) { throw 'Java module boundary check failed' }
    $checkDir = Join-Path $repo 'tmp/lead-export-check'
    $commonDir = Join-Path $checkDir 'common'
    $systemDir = Join-Path $checkDir 'system'
    $adminDir = Join-Path $checkDir 'admin'
    New-Item -ItemType Directory -Force -Path $commonDir, $systemDir, $adminDir | Out-Null
    $libs = (Get-ChildItem -LiteralPath (Resolve-Path -LiteralPath $LibDirectory).Path -Filter '*.jar' |
        Where-Object { $_.Name -notlike 'ruoyi-*' } | ForEach-Object FullName) -join ';'
    $commonCp = @($commonDir, 'RuoYi-Vue-master/ruoyi-common/target/classes', $libs) -join ';'
    $sources = @('ExcelUtil.java', 'CrmExcelDates.java') | ForEach-Object { 'RuoYi-Vue-master/ruoyi-common/src/main/java/com/ruoyi/common/utils/poi/' + $_ }
    & javac -encoding UTF-8 -cp $commonCp -d $commonDir @sources
    if ($LASTEXITCODE -ne 0) { throw 'Lead export common-only compilation failed' }
    $systemCp = @($systemDir, 'RuoYi-Vue-master/ruoyi-system/target/classes', $commonCp) -join ';'
    $sources = @('mapper/SysUserMapper.java','domain/CrmBusinessLead.java','mapper/CrmDashboardMapper.java',
        'service/impl/CrmBusinessLeadServiceImpl.java','service/impl/CrmSigningChangeServiceImpl.java',
        'service/impl/CrmDashboardDetailServiceImpl.java','service/CrmFieldMaintenanceService.java',
        'utils/CrmRecordSort.java','utils/CrmSigningChangeRules.java','utils/CrmRoleLevelUtils.java',
        'utils/CrmBusinessLeadPermissionUtils.java','utils/CrmDataScopeUtils.java','utils/CrmFieldWorkbookRules.java') |
        ForEach-Object { 'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/' + $_ }
    $sources += 'RuoYi-Vue-master/ruoyi-system/src/test/java/com/ruoyi/system/service/impl/CrmBusinessLeadServiceImplTest.java'
    & javac -encoding UTF-8 -cp $systemCp -d $systemDir @sources
    if ($LASTEXITCODE -ne 0) { throw 'Lead export system-only compilation failed' }
    & java '-Dfile.encoding=UTF-8' -ea -cp $systemCp com.ruoyi.system.service.impl.CrmBusinessLeadServiceImplTest --signed-follow-up
    if ($LASTEXITCODE -ne 0) { throw 'Signed follow-up regression failed' }
    $modules = @('ruoyi-admin', 'ruoyi-framework', 'ruoyi-quartz', 'ruoyi-generator') |
        ForEach-Object { Join-Path $repo "RuoYi-Vue-master/$_/target/classes" }
    $cp = (@($adminDir, $systemCp) + $modules) -join ';'
    $sources = @('RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmBusinessLeadController.java',
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmImportUtils.java',
        'RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/controller/CrmLeadExportCheck.java')
    & javac -encoding UTF-8 -cp $cp -d $adminDir @sources
    if ($LASTEXITCODE -ne 0) { throw 'Lead export targeted compilation failed' }
    $checkArgs = @()
    if ($Database) {
        if (-not $env:MYSQL_PWD) { throw 'Set MYSQL_PWD for read-only database export checks' }
        $checkArgs = @('jdbc:mysql://localhost:3306/crm_db?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true')
    }
    & java '-Dfile.encoding=UTF-8' -ea -cp $cp com.ruoyi.system.controller.CrmLeadExportCheck @checkArgs
    if ($LASTEXITCODE -ne 0) { throw 'Lead export check failed' }
    & node scripts/check-download-response.cjs
    if ($LASTEXITCODE -ne 0) { throw 'Download response regression failed' }
} finally { Pop-Location }
