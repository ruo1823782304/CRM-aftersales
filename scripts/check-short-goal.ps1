param([switch]$Database, [string]$LibDirectory = 'tmp/record-sort-check/lib')
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    $checkDir = Join-Path $repo 'tmp/short-goal-check'
    New-Item -ItemType Directory -Force -Path $checkDir | Out-Null
    if (-not (Test-Path -LiteralPath $LibDirectory)) {
        $LibDirectory = Join-Path $checkDir 'lib'
        New-Item -ItemType Directory -Force -Path $LibDirectory | Out-Null
        $jar = [System.IO.Compression.ZipFile]::OpenRead((Join-Path $repo 'RuoYi-Vue-master/ruoyi-admin/target/ruoyi-admin.jar'))
        try {
            foreach ($entry in $jar.Entries) {
                if ($entry.FullName.StartsWith('BOOT-INF/lib/') -and $entry.Name.EndsWith('.jar')) {
                    [System.IO.Compression.ZipFileExtensions]::ExtractToFile($entry, (Join-Path $LibDirectory $entry.Name), $true)
                }
            }
        } finally { $jar.Dispose() }
    }
    $systemDir = Join-Path $checkDir 'system'
    $adminDir = Join-Path $checkDir 'admin'
    New-Item -ItemType Directory -Force -Path $systemDir, $adminDir | Out-Null
    $libs = Join-Path (Resolve-Path -LiteralPath $LibDirectory).Path '*'
    $systemCp = (@($systemDir, 'RuoYi-Vue-master/ruoyi-system/target/classes', 'RuoYi-Vue-master/ruoyi-common/target/classes', $libs)) -join ';'
    $systemSources = @(
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/CrmShortGoalService.java',
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/impl/CrmWeeklyReportServiceImpl.java',
        'RuoYi-Vue-master/ruoyi-system/src/test/java/com/ruoyi/system/service/impl/CrmWeeklyReportServiceImplTest.java'
    )
    & javac -parameters -encoding UTF-8 -cp $systemCp -d $systemDir @systemSources
    if ($LASTEXITCODE -ne 0) { throw 'Short goal system-only compilation failed' }
    $modules = @('ruoyi-admin', 'ruoyi-framework', 'ruoyi-system', 'ruoyi-common', 'ruoyi-quartz', 'ruoyi-generator') |
        ForEach-Object { Join-Path $repo "RuoYi-Vue-master/$_/target/classes" }
    $cp = (@($adminDir, $systemDir) + $modules + @($libs)) -join ';'
    $sources = @(
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmShortGoalController.java',
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmWeeklyReportController.java',
        'RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/system/service/CrmShortGoalCheck.java'
    )
    & javac -parameters -encoding UTF-8 -cp $cp -d $adminDir @sources
    if ($LASTEXITCODE -ne 0) { throw 'Short goal targeted compilation failed' }
    if ($Database -and -not $env:MYSQL_PWD) { throw 'Set MYSQL_PWD for connection-local temporary-table checks' }
    $previousPassword = $env:MYSQL_PWD
    try {
        if (-not $Database) { Remove-Item Env:MYSQL_PWD -ErrorAction SilentlyContinue }
        & java '-Dfile.encoding=UTF-8' -ea -cp $cp com.ruoyi.system.service.CrmShortGoalCheck
        if ($LASTEXITCODE -ne 0) { throw 'Short goal checks failed' }
        & java '-Dfile.encoding=UTF-8' -ea -cp $systemCp com.ruoyi.system.service.impl.CrmWeeklyReportServiceImplTest
        if ($LASTEXITCODE -ne 0) { throw 'Weekly report regression checks failed' }
    } finally { $env:MYSQL_PWD = $previousPassword }
    & node scripts/check-module-menu.cjs
    if ($LASTEXITCODE -ne 0) { throw 'Module menu checks failed' }
} finally { Pop-Location }
