param([string]$LibDirectory = 'tmp/record-sort-check/lib')
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    $checkDir = Join-Path $repo 'tmp/weekly-required-fields-check'
    $systemDir = Join-Path $checkDir 'system'
    $adminDir = Join-Path $checkDir 'admin'
    New-Item -ItemType Directory -Force -Path $systemDir, $adminDir | Out-Null
    $libs = (Get-ChildItem -LiteralPath (Resolve-Path -LiteralPath $LibDirectory).Path -Filter '*.jar' |
        Where-Object { $_.Name -notlike 'ruoyi-*' } | ForEach-Object FullName) -join ';'
    $systemCp = @($systemDir, 'RuoYi-Vue-master/ruoyi-system/target/classes', 'RuoYi-Vue-master/ruoyi-common/target/classes', $libs) -join ';'
    $sources = @('CrmContract', 'CrmInvoice', 'CrmPayment', 'CrmIssue', 'CrmPatch', 'CrmCustomerServiceDone',
        'CrmProjectHandover', 'CrmMojiadi', 'CrmBusinessPromotion', 'CrmBusinessLead', 'CrmBidInfo') |
        ForEach-Object { "RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/domain/$_.java" }
    $sources += @('CrmWeeklyDataValidator', 'CrmSigningChangeRules', 'CrmCustomerServiceTaskPlanner') |
        ForEach-Object { "RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/utils/$_.java" }
    $sources += 'RuoYi-Vue-master/ruoyi-system/src/test/java/com/ruoyi/system/utils/CrmWeeklyDataValidatorTest.java'
    & javac -parameters -encoding UTF-8 -cp $systemCp -d $systemDir @sources
    if ($LASTEXITCODE -ne 0) { throw 'Weekly required system isolated compilation failed' }
    & java '-Dfile.encoding=UTF-8' -ea -cp $systemCp com.ruoyi.system.utils.CrmWeeklyDataValidatorTest
    if ($LASTEXITCODE -ne 0) { throw 'Existing weekly validation or required-field metadata regression failed' }
    $adminCp = @($adminDir, $systemDir, 'RuoYi-Vue-master/ruoyi-admin/target/classes',
        'RuoYi-Vue-master/ruoyi-framework/target/classes', 'RuoYi-Vue-master/ruoyi-system/target/classes',
        'RuoYi-Vue-master/ruoyi-common/target/classes', $libs) -join ';'
    $sources = @('RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmFieldMaintenanceController.java',
        'RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/controller/CrmWeeklyRequiredFieldsTest.java')
    & javac -parameters -encoding UTF-8 -cp $adminCp -d $adminDir @sources
    if ($LASTEXITCODE -ne 0) { throw 'Weekly preview admin compilation failed' }
    & java '-Dfile.encoding=UTF-8' -ea -cp $adminCp com.ruoyi.system.controller.CrmWeeklyRequiredFieldsTest
    if ($LASTEXITCODE -ne 0) { throw 'Weekly preview regression failed' }
} finally { Pop-Location }
