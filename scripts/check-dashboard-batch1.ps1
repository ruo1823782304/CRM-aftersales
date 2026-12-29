param([string]$Jdbc, [string]$DbUser = 'root', [string]$LibDirectory, [switch]$AnomalyCustomersOnly)
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    $checkDir = Join-Path $repo 'tmp/dashboard-batch1-check'
    New-Item -ItemType Directory -Path $checkDir -Force | Out-Null
    if (-not $LibDirectory) {
        $LibDirectory = Join-Path $checkDir 'lib'
        New-Item -ItemType Directory -Path $LibDirectory -Force | Out-Null
        $jar = [System.IO.Compression.ZipFile]::OpenRead((Join-Path $repo 'RuoYi-Vue-master/ruoyi-admin/target/ruoyi-admin.jar'))
        try {
            foreach ($entry in $jar.Entries) {
                if ($entry.FullName.StartsWith('BOOT-INF/lib/') -and $entry.Name.EndsWith('.jar')) {
                    [System.IO.Compression.ZipFileExtensions]::ExtractToFile($entry, (Join-Path $LibDirectory $entry.Name), $true)
                }
            }
        } finally { $jar.Dispose() }
    }
    $LibDirectory = (Resolve-Path -LiteralPath $LibDirectory).Path
    $cp = "$checkDir;RuoYi-Vue-master/ruoyi-admin/target/classes;RuoYi-Vue-master/ruoyi-system/target/classes;RuoYi-Vue-master/ruoyi-common/target/classes;RuoYi-Vue-master/ruoyi-framework/target/classes;$LibDirectory/*"
    $sources = @(
        'ruoyi-system/src/main/java/com/ruoyi/system/mapper/CrmDashboardMapper.java',
        'ruoyi-system/src/main/java/com/ruoyi/system/utils/CrmCompletedCategoryUtils.java',
        'ruoyi-system/src/main/java/com/ruoyi/system/service/ICrmDashboardService.java',
        'ruoyi-system/src/main/java/com/ruoyi/system/service/ICrmDashboardDetailService.java',
        'ruoyi-system/src/main/java/com/ruoyi/system/service/impl/CrmDashboardServiceImpl.java',
        'ruoyi-system/src/main/java/com/ruoyi/system/service/impl/CrmDashboardDetailServiceImpl.java',
        'ruoyi-admin/src/main/java/com/ruoyi/controller/CrmDashboardController.java',
        'ruoyi-admin/src/test/java/com/ruoyi/controller/CrmDashboardBatchOneCheck.java'
    ) | ForEach-Object { Join-Path 'RuoYi-Vue-master' $_ }
    & javac -encoding UTF-8 -cp $cp -d $checkDir @sources
    if ($LASTEXITCODE -ne 0) { throw 'Batch 1 targeted compilation failed' }
    $checkArgs = @()
    if ($AnomalyCustomersOnly -and -not $Jdbc) { throw 'Anomaly customer SQL checks require -Jdbc' }
    if ($Jdbc) { $checkArgs = @($Jdbc, $DbUser) }
    if ($AnomalyCustomersOnly) { $checkArgs += 'anomalyCustomers' }
    & java '-Dfile.encoding=UTF-8' -cp $cp com.ruoyi.system.controller.CrmDashboardBatchOneCheck @checkArgs
    if ($LASTEXITCODE -ne 0) { throw 'Batch 1 backend check failed' }
    $frontendCheck = if ($AnomalyCustomersOnly) { 'scripts/check-dashboard-card-updates.cjs' } else { 'scripts/check-dashboard-batch1.cjs' }
    & node $frontendCheck
    if ($LASTEXITCODE -ne 0) { throw 'Batch 1 dashboard/report check failed' }
} finally { Pop-Location }
