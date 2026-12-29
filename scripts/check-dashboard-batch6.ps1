param([string]$LibDirectory = 'tmp/record-sort-check/lib')
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    $checkDir = Join-Path $repo 'tmp/dashboard-batch6-check'
    New-Item -ItemType Directory -Force -Path $checkDir | Out-Null
    $moduleDirs = Get-ChildItem -LiteralPath 'RuoYi-Vue-master' -Directory | ForEach-Object { Join-Path $_.FullName 'target/classes' }
    $classpath = (@($checkDir) + $moduleDirs + @((Join-Path (Resolve-Path -LiteralPath $LibDirectory).Path '*'))) -join ';'
    & javac -encoding UTF-8 -cp $classpath -d $checkDir @(
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/mapper/CrmDashboardMapper.java',
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/utils/CrmBusinessPromotionPermissionUtils.java',
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/impl/CrmDashboardServiceImpl.java',
        'RuoYi-Vue-master/ruoyi-system/src/test/java/com/ruoyi/system/service/impl/CrmDashboardGenerationDateCheck.java'
    )
    if ($LASTEXITCODE -ne 0) { throw 'Batch 6 targeted Java compilation failed' }
    & java '-Dfile.encoding=UTF-8' -ea -cp $classpath com.ruoyi.system.service.impl.CrmDashboardGenerationDateCheck
    if ($LASTEXITCODE -ne 0) { throw 'Batch 6 generation date check failed' }
    & node scripts/check-dashboard-batch6.cjs
    if ($LASTEXITCODE -ne 0) { throw 'Batch 6 table/report check failed' }
} finally { Pop-Location }
