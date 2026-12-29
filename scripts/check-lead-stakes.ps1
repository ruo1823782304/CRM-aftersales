param([switch]$Database, [string]$LibDirectory = 'tmp/record-sort-check/lib')
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    $checkDir = Join-Path $repo 'tmp/lead-stakes-check'
    New-Item -ItemType Directory -Force -Path $checkDir | Out-Null
    $moduleDirs = Get-ChildItem -LiteralPath 'RuoYi-Vue-master' -Directory | ForEach-Object { Join-Path $_.FullName 'target/classes' }
    $cp = (@($checkDir) + $moduleDirs + @((Join-Path (Resolve-Path -LiteralPath $LibDirectory).Path '*'))) -join ';'
    $sources = @('domain/CrmBusinessLead.java','domain/CrmSigningChange.java','utils/CrmSigningChangeRules.java','utils/CrmRecordSort.java','utils/CrmWeeklyDataValidator.java','service/impl/CrmBusinessLeadServiceImpl.java','service/impl/CrmSigningChangeServiceImpl.java','service/impl/CrmDashboardDetailServiceImpl.java') | ForEach-Object { 'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/' + $_ }
    $sources += @('CrmBusinessLeadController.java','CrmSigningChangeController.java') | ForEach-Object { 'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/' + $_ }
    $sources += 'RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/controller/CrmLeadStakesCheck.java'
    $sources += 'RuoYi-Vue-master/ruoyi-common/src/main/java/com/ruoyi/common/utils/poi/CrmExcelDates.java'
    & javac -encoding UTF-8 -cp $cp -d $checkDir @sources
    if ($LASTEXITCODE -ne 0) { throw 'Lead stakes compilation failed' }
    $checkArgs = @()
    if ($Database) {
        if (-not $env:MYSQL_PWD) { throw 'Set MYSQL_PWD for connection-local temporary-table checks' }
        $checkArgs = @('jdbc:mysql://localhost:3306/crm_db?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true')
    }
    & java '-Dfile.encoding=UTF-8' -ea -cp $cp com.ruoyi.system.controller.CrmLeadStakesCheck @checkArgs
    if ($LASTEXITCODE -ne 0) { throw 'Lead stakes checks failed' }
    & node scripts/check-lead-stakes.cjs
    if ($LASTEXITCODE -ne 0) { throw 'Lead stakes frontend checks failed' }
} finally { Pop-Location }
