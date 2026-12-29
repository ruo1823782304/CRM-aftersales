param([string]$LibDirectory)
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    $checkDir = Join-Path $repo 'tmp/dashboard-batch2-check'
    New-Item -ItemType Directory -Path $checkDir -Force | Out-Null
    if (-not $LibDirectory) { $LibDirectory = Join-Path $repo 'tmp/record-sort-check/lib' }
    if (-not (Test-Path -LiteralPath $LibDirectory)) {
        $LibDirectory = Join-Path $checkDir 'lib'
        New-Item -ItemType Directory -Path $LibDirectory -Force | Out-Null
        Add-Type -AssemblyName System.IO.Compression.FileSystem
        $jar = [System.IO.Compression.ZipFile]::OpenRead((Join-Path $repo 'RuoYi-Vue-master/ruoyi-admin/target/ruoyi-admin.jar'))
        try {
            foreach ($entry in $jar.Entries) {
                if ($entry.FullName.StartsWith('BOOT-INF/lib/') -and $entry.Name.EndsWith('.jar')) {
                    [System.IO.Compression.ZipFileExtensions]::ExtractToFile($entry, (Join-Path $LibDirectory $entry.Name), $true)
                }
            }
        } finally { $jar.Dispose() }
    }
    if (-not $env:CRM_DASHBOARD_CHECK_JDBC) { $env:CRM_DASHBOARD_CHECK_JDBC = 'jdbc:mysql://localhost:3306/crm_db?useUnicode=true&characterEncoding=utf8&serverTimezone=Asia/Shanghai' }
    if (-not $env:CRM_DASHBOARD_CHECK_USER) { $env:CRM_DASHBOARD_CHECK_USER = 'root' }
    if (-not $env:CRM_DASHBOARD_CHECK_PASSWORD) { throw '请设置 CRM_DASHBOARD_CHECK_PASSWORD（仅临时表造数）' }
    $moduleDirs = Get-ChildItem -LiteralPath 'RuoYi-Vue-master' -Directory | ForEach-Object { Join-Path $_.FullName 'target/classes' }
    $classpath = (@($checkDir) + $moduleDirs + @((Join-Path (Resolve-Path -LiteralPath $LibDirectory).Path '*'))) -join ';'
    $sources = @(
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/mapper/CrmDashboardMapper.java'
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/ICrmDashboardDetailService.java'
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/impl/CrmDashboardDetailServiceImpl.java'
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/impl/CrmDashboardServiceImpl.java'
        'RuoYi-Vue-master/ruoyi-system/src/test/java/com/ruoyi/system/service/impl/CrmDashboardBatch2Check.java'
    )
    & javac -encoding UTF-8 -cp $classpath -d $checkDir @sources
    if ($LASTEXITCODE -ne 0) { throw 'Batch 2 targeted compilation failed' }
    & java '-Dfile.encoding=UTF-8' -ea -cp $classpath com.ruoyi.system.service.impl.CrmDashboardBatch2Check
    if ($LASTEXITCODE -ne 0) { throw 'Batch 2 check failed' }
} finally { Pop-Location }
