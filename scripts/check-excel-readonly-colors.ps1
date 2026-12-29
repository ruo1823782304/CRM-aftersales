param([string]$LibDirectory = 'tmp/record-sort-check/lib')
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    $checkDir = Join-Path $repo 'tmp/excel-readonly-colors-check'
    $commonDir = Join-Path $checkDir 'common'
    $systemDir = Join-Path $checkDir 'system'
    $adminDir = Join-Path $checkDir 'admin'
    New-Item -ItemType Directory -Force -Path $commonDir, $systemDir, $adminDir | Out-Null
    $libs = Join-Path (Resolve-Path -LiteralPath $LibDirectory).Path '*'
    $commonCp = @($commonDir, 'RuoYi-Vue-master/ruoyi-common/target/classes', $libs) -join ';'
    $sources = @('ExcelUtil.java', 'CrmExcelDates.java') |
        ForEach-Object { 'RuoYi-Vue-master/ruoyi-common/src/main/java/com/ruoyi/common/utils/poi/' + $_ }
    & javac -parameters -encoding UTF-8 -cp $commonCp -d $commonDir @sources
    if ($LASTEXITCODE -ne 0) { throw 'Common isolated compilation failed' }
    # system isolation: only this module, common, and external dependency jars.
    $systemCp = @($systemDir, $commonDir, 'RuoYi-Vue-master/ruoyi-system/target/classes', 'RuoYi-Vue-master/ruoyi-common/target/classes', $libs) -join ';'
    $sources = @('domain/vo/CrmFieldMaintenance.java', 'domain/CrmBusinessLead.java',
        'utils/CrmFieldWorkbookRules.java', 'config/CrmFieldWorkbookListener.java') |
        ForEach-Object { 'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/' + $_ }
    $sources += 'RuoYi-Vue-master/ruoyi-system/src/test/java/com/ruoyi/system/utils/CrmExcelReadOnlyColorTest.java'
    & javac -parameters -encoding UTF-8 -cp $systemCp -d $systemDir @sources
    if ($LASTEXITCODE -ne 0) { throw 'System isolated compilation failed' }
    & java '-Dfile.encoding=UTF-8' -ea -cp $systemCp com.ruoyi.system.utils.CrmExcelReadOnlyColorTest
    if ($LASTEXITCODE -ne 0) { throw 'Excel readonly coloring regression failed' }
    $adminCp = @($adminDir, $systemDir, $commonDir, 'RuoYi-Vue-master/ruoyi-admin/target/classes',
        'RuoYi-Vue-master/ruoyi-framework/target/classes', 'RuoYi-Vue-master/ruoyi-system/target/classes',
        'RuoYi-Vue-master/ruoyi-common/target/classes', $libs) -join ';'
    $sources = @('CrmSignForecastController.java', 'CrmImportUtils.java', 'CrmSignForecastFormulaCheck.java') |
        ForEach-Object { 'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/' + $_ }
    & javac -parameters -encoding UTF-8 -cp $adminCp -d $adminDir @sources
    if ($LASTEXITCODE -ne 0) { throw 'Admin targeted compilation failed' }
} finally { Pop-Location }
