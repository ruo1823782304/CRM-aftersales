param([string]$LibDirectory = 'tmp/record-sort-check/lib', [switch]$Database)
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    $checkDir = Join-Path $repo 'tmp/field-update-check'
    New-Item -ItemType Directory -Force -Path $checkDir | Out-Null
    $modules = Get-ChildItem -LiteralPath 'RuoYi-Vue-master' -Directory | ForEach-Object { Join-Path $_.FullName 'target/classes' }
    $cp = (@($checkDir) + $modules + @((Join-Path (Resolve-Path -LiteralPath $LibDirectory).Path '*'))) -join ';'
    $system = 'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/'
    $sources = @('domain/CrmBusinessLead.java', 'mapper/CrmBusinessLeadMapper.java', 'mapper/SysUserMapper.java',
        'utils/CrmCompletedTemplateConfig.java', 'utils/CrmCompletedWorkbookUtils.java', 'utils/CrmWeeklyDataValidator.java',
        'utils/CrmRecordSort.java', 'utils/CrmSigningChangeRules.java', 'utils/CrmRoleLevelUtils.java', 'utils/CrmDataScopeUtils.java',
        'utils/CrmBusinessLeadPermissionUtils.java', 'utils/CrmNamedDataExemption.java', 'utils/CrmLeadModificationSummary.java',
        'service/impl/CrmBusinessLeadServiceImpl.java', 'service/impl/CrmCompletedServiceImpl.java',
        'service/impl/CrmForecastServiceImpl.java', 'service/impl/CrmDashboardServiceImpl.java', 'service/impl/CrmDashboardDetailServiceImpl.java') |
        ForEach-Object { $system + $_ }
    $sources += @('CrmBusinessLeadController.java', 'CrmImportUtils.java') | ForEach-Object { 'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/' + $_ }
    $sources += 'RuoYi-Vue-master/ruoyi-common/src/main/java/com/ruoyi/common/utils/poi/CrmExcelDates.java'
    $sources += 'RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/controller/CrmFieldUpdateCheck.java'
    & javac -encoding UTF-8 -cp $cp -d $checkDir @sources
    if ($LASTEXITCODE -ne 0) { throw 'Field update targeted compilation failed' }
    & java '-Dfile.encoding=UTF-8' '-Duser.timezone=Asia/Shanghai' -ea -cp $cp com.ruoyi.system.controller.CrmFieldUpdateCheck
    if ($LASTEXITCODE -ne 0) { throw 'Field update checks failed' }
    & python scripts/check_field_schema.py
    if ($LASTEXITCODE -ne 0) { throw 'Field catalog/schema mismatch' }
    if ($Database) {
        & python scripts/check_field_update_sql.py
        if ($LASTEXITCODE -ne 0) { throw 'Field update SQL checks failed' }
    }
} finally { Pop-Location }
