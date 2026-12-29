param([string]$LibDirectory = 'tmp/record-sort-check/lib')
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    & node scripts/check-current.cjs check_java_module_boundaries.py check-data-validation-notice.cjs
    if ($LASTEXITCODE -ne 0) { throw 'Import diagnostics source checks failed' }
    $out = Join-Path $repo 'tmp/import-diagnostics-check'
    $common = Join-Path $out 'common'
    $system = Join-Path $out 'system'
    $admin = Join-Path $out 'admin'
    New-Item -ItemType Directory -Force -Path $common, $system, $admin | Out-Null
    $libs = Get-ChildItem -LiteralPath $LibDirectory -Filter '*.jar' | Where-Object { $_.Name -notlike 'ruoyi-*' } | ForEach-Object FullName
    $cp = (@($common, 'RuoYi-Vue-master/ruoyi-common/target/classes') + $libs) -join ';'
    & javac -encoding UTF-8 -proc:none -cp $cp -d $common 'RuoYi-Vue-master/ruoyi-common/src/main/java/com/ruoyi/common/utils/poi/CrmExcelDates.java' 'RuoYi-Vue-master/ruoyi-common/src/main/java/com/ruoyi/common/exception/CrmFieldValidationException.java'
    if ($LASTEXITCODE -ne 0) { throw 'Common-only compilation failed' }
    $cp = (@($system, $common, 'RuoYi-Vue-master/ruoyi-system/target/classes', 'RuoYi-Vue-master/ruoyi-common/target/classes') + $libs) -join ';'
    & javac -encoding UTF-8 -proc:none -cp $cp -sourcepath 'RuoYi-Vue-master/ruoyi-system/src/main/java' -d $system 'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/utils/CrmCustomerNames.java'
    if ($LASTEXITCODE -ne 0) { throw 'System-only compilation failed' }
    $modules = @('ruoyi-admin', 'ruoyi-framework', 'ruoyi-system', 'ruoyi-common', 'ruoyi-quartz', 'ruoyi-generator') | ForEach-Object { "RuoYi-Vue-master/$_/target/classes" }
    $cp = (@($admin, $system, $common) + $modules + $libs) -join ';'
    $sources = @(Get-ChildItem -LiteralPath 'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller' -Filter '*.java' |
        Where-Object { Select-String -LiteralPath $_.FullName -Pattern 'CrmImportUtils\.' -Quiet } | ForEach-Object FullName)
    $sources += 'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmImportUtils.java'
    $sources += @('CrmImportDiagnosticsTest', 'CrmImportUtilsTest') | ForEach-Object { "RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/controller/$_.java" }
    & javac -encoding UTF-8 -proc:none -cp $cp -d $admin @sources
    if ($LASTEXITCODE -ne 0) { throw 'Admin-only compilation failed' }
    foreach ($test in @('CrmImportDiagnosticsTest', 'CrmImportUtilsTest')) {
        & java '-Dfile.encoding=UTF-8' -ea -cp $cp "com.ruoyi.system.controller.$test"
        if ($LASTEXITCODE -ne 0) { throw "Import diagnostics regression failed: $test" }
    }
} finally { Pop-Location }
