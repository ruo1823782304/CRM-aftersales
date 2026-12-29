param([string]$LibDirectory = 'tmp/record-sort-check/lib', [switch]$Database)
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    & node scripts/check-current.cjs check_java_module_boundaries.py
    if ($LASTEXITCODE -ne 0) { throw 'Java module boundary check failed' }
    $checkDir = Join-Path $repo 'tmp/sign-forecast-batch5-check'
    $systemDir = Join-Path $checkDir 'system'
    New-Item -ItemType Directory -Force -Path $checkDir, $systemDir | Out-Null
    $libs = Get-ChildItem -LiteralPath $LibDirectory -Filter '*.jar' |
        Where-Object { $_.Name -notlike 'ruoyi-*' } | ForEach-Object FullName
    $systemClasspath = (@($systemDir, 'RuoYi-Vue-master/ruoyi-system/target/classes', 'RuoYi-Vue-master/ruoyi-common/target/classes') + $libs) -join ';'
    $systemSources = @(
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/mapper/SysUserMapper.java'
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/CrmSignForecastRules.java'
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/CrmSignForecastService.java'
    )
    & javac -encoding UTF-8 -cp $systemClasspath -d $systemDir @systemSources
    if ($LASTEXITCODE -ne 0) { throw 'Batch5 system-only compilation failed' }
    $modules = Get-ChildItem -LiteralPath 'RuoYi-Vue-master' -Directory | ForEach-Object { Join-Path $_.FullName 'target/classes' }
    $classpath = (@($systemDir, $checkDir) + $modules + $libs) -join ';'
    $sources = @(
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmImportUtils.java'
        'RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/controller/CrmImportUtilsTest.java'
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmSignForecastFormulaCheck.java'
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmSignForecastController.java'
        'RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/controller/CrmSignForecastBatch5Check.java'
    )
    & javac -encoding UTF-8 -cp $classpath -d $checkDir @sources
    if ($LASTEXITCODE -ne 0) { throw 'Batch5 targeted compilation failed' }
    & java '-Dfile.encoding=UTF-8' -ea -cp $classpath com.ruoyi.system.controller.CrmImportUtilsTest
    if ($LASTEXITCODE -ne 0) { throw 'Import utility check failed' }
    $checkArgs = @()
    if ($Database) {
        if (-not $env:MYSQL_PWD) { throw 'Set MYSQL_PWD for the connection-local temporary-table check' }
        $checkArgs += '--database'
    }
    & java '-Dfile.encoding=UTF-8' -ea -cp $classpath com.ruoyi.system.controller.CrmSignForecastBatch5Check @checkArgs
    if ($LASTEXITCODE -ne 0) { throw 'Batch5 check failed' }
} finally { Pop-Location }
