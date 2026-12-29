param([string]$LibDirectory = 'tmp/record-sort-check/lib')
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    $checkDir = Join-Path $repo 'tmp/finance-import-owner-check'
    New-Item -ItemType Directory -Force -Path $checkDir | Out-Null
    $modules = Get-ChildItem -LiteralPath 'RuoYi-Vue-master' -Directory | ForEach-Object { Join-Path $_.FullName 'target/classes' }
    $classpath = (@($checkDir) + $modules + @((Join-Path (Resolve-Path -LiteralPath $LibDirectory).Path '*'))) -join ';'
    $sources = @('utils/CrmFieldWorkbookRules.java', 'utils/CrmResponsibleUserUtils.java', 'utils/CrmRoleLevelUtils.java', 'utils/CrmDataScopeUtils.java', 'utils/CrmNamedDataExemption.java', 'mapper/SysUserMapper.java') |
        ForEach-Object { 'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/' + $_ }
    foreach ($kind in @('Invoice', 'Payment')) {
        foreach ($file in @("domain/Crm$kind.java", "domain/Crm${kind}Anomaly.java", "domain/Crm${kind}Change.java", "service/impl/Crm${kind}ServiceImpl.java")) {
            $sources += "RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/$file"
        }
        $sources += "RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/Crm${kind}Controller.java"
    }
    $sources += @('RuoYi-Vue-master/ruoyi-common/src/main/java/com/ruoyi/common/utils/poi/ExcelUtil.java',
        'RuoYi-Vue-master/ruoyi-common/src/main/java/com/ruoyi/common/utils/poi/CrmFieldWorkbookHook.java',
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmCompletedAnalysisController.java',
        'RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/controller/CrmFinanceImportOwnerCheck.java')
    & javac -encoding UTF-8 -cp $classpath -d $checkDir @sources
    if ($LASTEXITCODE -ne 0) { throw 'Finance import targeted compilation failed' }
    & java '-Dfile.encoding=UTF-8' -ea -cp $classpath com.ruoyi.system.controller.CrmFinanceImportOwnerCheck
    if ($LASTEXITCODE -ne 0) { throw 'Finance import ownership regression failed' }
    & node scripts/check-biweek.cjs
    if ($LASTEXITCODE -ne 0) { throw 'Completed analysis owner regression failed' }
    & python scripts/check_field_schema.py
    if ($LASTEXITCODE -ne 0) { throw 'Field catalog/schema regression failed' }
} finally { Pop-Location }
