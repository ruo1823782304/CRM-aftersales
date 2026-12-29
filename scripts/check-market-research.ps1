param([string]$LibDirectory='tmp/record-sort-check/lib',[switch]$Database)
$ErrorActionPreference='Stop'
$repo=Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    & node scripts/check-current.cjs check_java_module_boundaries.py
    if ($LASTEXITCODE -ne 0) { throw 'Java module boundary check failed' }
    $out=Join-Path $repo 'tmp/market-research-check'
    $common=Join-Path $out 'common'
    $system=Join-Path $out 'system'
    $admin=Join-Path $out 'admin'
    New-Item -ItemType Directory -Force -Path $common,$system,$admin | Out-Null
    $libs=Get-ChildItem -LiteralPath $LibDirectory -Filter '*.jar' | Where-Object { $_.Name -notlike 'ruoyi-*' } | ForEach-Object FullName
    $cp=(@($common,'RuoYi-Vue-master/ruoyi-common/target/classes')+$libs)-join ';'
    & javac -encoding UTF-8 -proc:none -cp $cp -d $common 'RuoYi-Vue-master/ruoyi-common/src/main/java/com/ruoyi/common/utils/poi/ExcelUtil.java' 'RuoYi-Vue-master/ruoyi-common/src/main/java/com/ruoyi/common/utils/poi/CrmExcelDates.java'
    if ($LASTEXITCODE -ne 0) { throw 'Common-only compilation failed' }
    $cp=(@($system,$common,'RuoYi-Vue-master/ruoyi-system/target/classes','RuoYi-Vue-master/ruoyi-common/target/classes')+$libs)-join ';'
    $base='RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/'
    $sources=@('service/CrmMarketResearchService.java','service/CrmMarketPromotionService.java','service/impl/CrmWeeklyReportServiceImpl.java','service/impl/CrmBusinessPromotionServiceImpl.java','service/impl/CrmDashboardDetailServiceImpl.java','utils/CrmDashboardQueryScope.java','utils/CrmNamedDataExemption.java') | ForEach-Object { $base+$_ }
    $sources+='RuoYi-Vue-master/ruoyi-system/src/test/java/com/ruoyi/system/utils/CrmMarketResearchCheck.java'
    & javac -encoding UTF-8 -proc:none -cp $cp -sourcepath 'RuoYi-Vue-master/ruoyi-system/src/main/java' -d $system @sources
    if ($LASTEXITCODE -ne 0) { throw 'System-only compilation failed' }
    & java '-Dfile.encoding=UTF-8' -ea -cp $cp com.ruoyi.system.utils.CrmMarketResearchCheck
    if ($LASTEXITCODE -ne 0) { throw 'Market research workbook regression failed' }
    $cp=(@($admin,$system,$common,'RuoYi-Vue-master/ruoyi-admin/target/classes','RuoYi-Vue-master/ruoyi-framework/target/classes','RuoYi-Vue-master/ruoyi-system/target/classes','RuoYi-Vue-master/ruoyi-common/target/classes')+$libs)-join ';'
    & javac -encoding UTF-8 -proc:none -cp $cp -sourcepath 'RuoYi-Vue-master/ruoyi-admin/src/main/java' -d $admin 'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmMarketResearchController.java' 'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmDashboardController.java' 'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmDepartmentReportController.java' 'RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/controller/CrmMarketResearchIntegrationCheck.java'
    if ($LASTEXITCODE -ne 0) { throw 'Admin-only compilation failed' }
    if ($Database) {
        if (-not $env:MYSQL_PWD) { throw 'Set MYSQL_PWD for connection-local temporary-table checks' }
        & java '-Dfile.encoding=UTF-8' -ea -cp $cp com.ruoyi.system.controller.CrmMarketResearchIntegrationCheck 'jdbc:mysql://localhost:3306/crm_db?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true'
        if ($LASTEXITCODE -ne 0) { throw 'Market research transaction/permission integration failed' }
    }
} finally { Pop-Location }
