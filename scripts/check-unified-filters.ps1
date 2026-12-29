param([switch]$Database)
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    & node scripts/check-unified-filters.cjs
    if ($LASTEXITCODE -ne 0) { throw 'Frontend filter check failed' }
    $checkDir = Join-Path $repo 'tmp/unified-filters-check'
    $libDir = Join-Path $repo 'tmp/record-sort-check/lib'
    New-Item -ItemType Directory -Path $checkDir -Force | Out-Null
    if (-not (Test-Path -LiteralPath $libDir)) {
        New-Item -ItemType Directory -Path $libDir -Force | Out-Null
        Add-Type -AssemblyName System.IO.Compression.FileSystem
        $jar = [System.IO.Compression.ZipFile]::OpenRead((Join-Path $repo 'RuoYi-Vue-master/ruoyi-admin/target/ruoyi-admin.jar'))
        try {
            foreach ($entry in $jar.Entries) {
                if ($entry.FullName.StartsWith('BOOT-INF/lib/') -and $entry.Name.EndsWith('.jar')) {
                    [System.IO.Compression.ZipFileExtensions]::ExtractToFile($entry, (Join-Path $libDir $entry.Name), $true)
                }
            }
        } finally { $jar.Dispose() }
    }
    $modules = Get-ChildItem -LiteralPath 'RuoYi-Vue-master' -Directory | ForEach-Object { Join-Path $_.FullName 'target/classes' }
    $classpath = (@($checkDir) + $modules + @("$libDir/*")) -join ';'
    $system = 'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/'
    $sources = @('mapper/SysUserMapper.java','utils/CrmRecordSort.java','utils/CrmDataScopeUtils.java','service/CrmSignForecastService.java','service/impl/CrmProjectForecastServiceImpl.java') | ForEach-Object { $system + $_ }
    $sources += @('RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmScopeController.java','RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmForecastController.java','RuoYi-Vue-master/ruoyi-system/src/test/java/com/ruoyi/system/utils/CrmUnifiedFiltersTest.java','RuoYi-Vue-master/ruoyi-system/src/test/java/com/ruoyi/system/utils/CrmManagerFilterOptionsTest.java')
    & javac -encoding UTF-8 -cp $classpath -d $checkDir @sources
    if ($LASTEXITCODE -ne 0) { throw 'Targeted Java compilation failed' }
    & java '-Dfile.encoding=UTF-8' -cp $classpath com.ruoyi.system.utils.CrmUnifiedFiltersTest
    if ($LASTEXITCODE -ne 0) { throw 'Backend filter check failed' }
    if ($Database) {
        if (-not $env:MYSQL_PWD) { throw 'Set MYSQL_PWD for connection-local temporary-table checks' }
        & java '-Dfile.encoding=UTF-8' -ea -cp $classpath com.ruoyi.system.utils.CrmManagerFilterOptionsTest
        if ($LASTEXITCODE -ne 0) { throw 'Manager filter database check failed' }
    }
} finally { Pop-Location }
