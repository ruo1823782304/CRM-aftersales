param([string]$LibDirectory = 'tmp/record-sort-check/lib')
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    $out = Join-Path $repo 'tmp/market-promotion-dashboard-check'
    New-Item -ItemType Directory -Force -Path $out | Out-Null
    $modules = Get-ChildItem RuoYi-Vue-master -Directory | ForEach-Object { Join-Path $_.FullName 'target/classes' }
    $cp = (@($out) + $modules + @((Join-Path (Resolve-Path -LiteralPath $LibDirectory).Path '*'))) -join ';'
    $system = 'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/'
    $sources = @('domain/CrmMarketPromotion.java','mapper/CrmMarketPromotionMapper.java','service/CrmMarketPromotionService.java',
        'utils/CrmDashboardQueryScope.java','utils/CrmDashboardYearScope.java','utils/CrmContractDashboardScope.java',
        'utils/CrmBusinessPromotionPermissionUtils.java','utils/CrmDataScopeUtils.java','utils/CrmNamedDataExemption.java','utils/CrmRoleLevelUtils.java','mapper/SysUserMapper.java',
        'service/impl/CrmDashboardServiceImpl.java','service/impl/CrmDashboardDetailServiceImpl.java') | ForEach-Object { $system + $_ }
    $sources += @('RuoYi-Vue-master/ruoyi-common/src/main/java/com/ruoyi/common/utils/poi/CrmExcelDates.java',
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmDashboardController.java',
        'RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/controller/CrmContractWorkspaceCheck.java',
        'RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/controller/CrmMarketPromotionDashboardCheck.java')
    & javac -encoding UTF-8 -cp $cp -d $out @sources
    if ($LASTEXITCODE -ne 0) { throw 'Market dashboard targeted compilation failed' }
    & java '-Dfile.encoding=UTF-8' -ea -cp $cp com.ruoyi.system.controller.CrmMarketPromotionDashboardCheck
    if ($LASTEXITCODE -ne 0) { throw 'Market dashboard regression failed' }
    & node scripts/check-market-promotion-dashboard.cjs
    if ($LASTEXITCODE -ne 0) { throw 'Market dashboard frontend regression failed' }
} finally { Pop-Location }
