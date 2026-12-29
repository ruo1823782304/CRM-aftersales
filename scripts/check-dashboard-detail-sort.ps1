param([string]$LibDirectory = 'tmp/record-sort-check/lib')
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    $checkDir = Join-Path $repo 'tmp/dashboard-detail-sort-check'
    New-Item -ItemType Directory -Force -Path $checkDir | Out-Null
    $moduleDirs = Get-ChildItem -LiteralPath 'RuoYi-Vue-master' -Directory | ForEach-Object { Join-Path $_.FullName 'target/classes' }
    $classpath = (@($checkDir) + $moduleDirs + @((Join-Path (Resolve-Path -LiteralPath $LibDirectory).Path '*'))) -join ';'
    & javac -encoding UTF-8 -cp $classpath -d $checkDir @(
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/mapper/CrmDashboardMapper.java',
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/ICrmDashboardDetailService.java',
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/impl/CrmDashboardDetailServiceImpl.java',
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmDashboardController.java',
        'RuoYi-Vue-master/ruoyi-system/src/test/java/com/ruoyi/system/service/impl/CrmDashboardDetailSortCheck.java'
    )
    if ($LASTEXITCODE -ne 0) { throw 'Dashboard detail sort targeted compilation failed' }
    & java '-Dfile.encoding=UTF-8' -ea -cp $classpath com.ruoyi.system.service.impl.CrmDashboardDetailSortCheck
    if ($LASTEXITCODE -ne 0) { throw 'Dashboard detail sort check failed' }
} finally { Pop-Location }
