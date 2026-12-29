param([string]$LibDirectory = 'tmp/record-sort-check/lib')
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    $checkDir = Join-Path $repo 'tmp/patch-excel-header-check'
    New-Item -ItemType Directory -Force -Path $checkDir | Out-Null
    $modules = Get-ChildItem -LiteralPath 'RuoYi-Vue-master' -Directory | ForEach-Object { Join-Path $_.FullName 'target/classes' }
    $cp = (@($checkDir) + $modules + @((Join-Path (Resolve-Path -LiteralPath $LibDirectory).Path '*'))) -join ';'
    $sources = @('domain/CrmPatch.java', 'mapper/SysUserMapper.java', 'utils/CrmRoleLevelUtils.java', 'utils/CrmNamedDataExemption.java', 'utils/CrmDataScopeUtils.java', 'utils/CrmFieldWorkbookRules.java') |
        ForEach-Object { 'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/' + $_ }
    $sources += @('RuoYi-Vue-master/ruoyi-common/src/main/java/com/ruoyi/common/utils/poi/ExcelUtil.java',
        'RuoYi-Vue-master/ruoyi-common/src/main/java/com/ruoyi/common/utils/poi/CrmFieldWorkbookHook.java',
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmPatchController.java',
        'RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/controller/CrmPatchExcelHeaderCheck.java')
    & javac -encoding UTF-8 -cp $cp -d $checkDir @sources
    if ($LASTEXITCODE -ne 0) { throw 'Patch Excel header targeted compilation failed' }
    & java '-Dfile.encoding=UTF-8' -ea -cp $cp com.ruoyi.system.controller.CrmPatchExcelHeaderCheck
    if ($LASTEXITCODE -ne 0) { throw 'Patch Excel header check failed' }
} finally { Pop-Location }
