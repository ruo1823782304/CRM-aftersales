param([string]$LibDirectory = 'tmp/record-sort-check/lib', [switch]$Database)
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    $checkDir = Join-Path $repo 'tmp/issue-import-policy-check'
    New-Item -ItemType Directory -Force -Path $checkDir | Out-Null
    $modules = Get-ChildItem -LiteralPath 'RuoYi-Vue-master' -Directory | ForEach-Object { Join-Path $_.FullName 'target/classes' }
    $classpath = (@($checkDir) + $modules + @((Join-Path (Resolve-Path -LiteralPath $LibDirectory).Path '*'))) -join ';'
    $sources = @('domain/CrmIssue.java', 'mapper/SysUserMapper.java', 'mapper/CrmIssueMapper.java', 'service/ICrmIssueService.java', 'service/impl/CrmIssueServiceImpl.java', 'utils/CrmNamedDataExemption.java', 'utils/CrmDataScopeUtils.java', 'utils/CrmRoleLevelUtils.java') |
        ForEach-Object { 'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/' + $_ }
    $sources += @('RuoYi-Vue-master/ruoyi-system/src/test/java/com/ruoyi/system/service/impl/CrmIssueImportPolicyTest.java',
        'RuoYi-Vue-master/ruoyi-system/src/test/java/com/ruoyi/system/service/impl/CrmIssueImportDatabaseCheck.java',
        'RuoYi-Vue-master/ruoyi-common/src/main/java/com/ruoyi/common/utils/poi/CrmExcelDates.java',
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/utils/CrmFieldWorkbookRules.java',
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmImportUtils.java',
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmIssueController.java',
        'RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/controller/CrmIssueControllerTest.java')
    & javac -encoding UTF-8 -cp $classpath -d $checkDir @sources
    if ($LASTEXITCODE -ne 0) { throw 'Issue import targeted compilation failed' }
    foreach ($test in @('com.ruoyi.system.service.impl.CrmIssueImportPolicyTest', 'com.ruoyi.system.controller.CrmIssueControllerTest')) {
        & java '-Dfile.encoding=UTF-8' -ea -cp $classpath $test
        if ($LASTEXITCODE -ne 0) { throw "Issue import regression failed: $test" }
    }
    if ($Database) {
        if (-not $env:MYSQL_PWD) { throw 'Set MYSQL_PWD for connection-local temporary-table checks' }
        & java '-Dfile.encoding=UTF-8' -ea -cp $classpath com.ruoyi.system.service.impl.CrmIssueImportDatabaseCheck 'jdbc:mysql://localhost:3306/crm_db?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true'
        if ($LASTEXITCODE -ne 0) { throw 'Issue import SQL regression failed' }
    }
} finally { Pop-Location }
