param([switch]$Database, [string]$LibDirectory = 'tmp/record-sort-check/lib')
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    $checkDir = Join-Path $repo 'tmp/market-promotion-check'
    New-Item -ItemType Directory -Force -Path $checkDir | Out-Null
    $modules = Get-ChildItem -LiteralPath 'RuoYi-Vue-master' -Directory | ForEach-Object { Join-Path $_.FullName 'target/classes' }
    $cp = (@($checkDir) + $modules + @((Join-Path (Resolve-Path -LiteralPath $LibDirectory).Path '*'))) -join ';'
    $system = 'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/'
    $sources = @('domain/CrmMarketPromotion.java','mapper/CrmMarketPromotionMapper.java','service/CrmMarketPromotionService.java','utils/CrmRecordSort.java',
        'utils/CrmBusinessPromotionPermissionUtils.java','utils/CrmResponsibleUserUtils.java','utils/CrmNamedDataExemption.java','utils/CrmDataScopeUtils.java','utils/CrmRoleLevelUtils.java','utils/CrmFieldWorkbookRules.java','mapper/SysUserMapper.java') | ForEach-Object { $system + $_ }
    $sources += @('RuoYi-Vue-master/ruoyi-common/src/main/java/com/ruoyi/common/utils/poi/CrmExcelDates.java',
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmImportUtils.java',
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmMarketPromotionController.java',
        'RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/controller/CrmMarketPromotionCheck.java')
    & javac -encoding UTF-8 -cp $cp -d $checkDir @sources
    if ($LASTEXITCODE -ne 0) { throw 'Market promotion targeted compilation failed' }
    $checkArgs = @()
    if ($Database) {
        if (-not $env:MYSQL_PWD) { throw 'Set MYSQL_PWD for temporary-table database checks' }
        $checkArgs = @('jdbc:mysql://localhost:3306/crm_db?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true')
    }
    & java '-Dfile.encoding=UTF-8' -ea -cp $cp com.ruoyi.system.controller.CrmMarketPromotionCheck @checkArgs
    if ($LASTEXITCODE -ne 0) { throw 'Market promotion check failed' }
    & node scripts/check-market-promotion.cjs
    if ($LASTEXITCODE -ne 0) { throw 'Market promotion UI check failed' }
    & python scripts/check_field_schema.py
    if ($LASTEXITCODE -ne 0) { throw 'Field schema check failed' }
} finally { Pop-Location }
