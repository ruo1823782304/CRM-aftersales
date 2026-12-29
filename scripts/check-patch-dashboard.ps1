param([string]$LibDirectory = 'tmp/record-sort-check/lib', [switch]$MojiadiOnly)
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    $checkDir = Join-Path $repo 'tmp/patch-batch3-check'
    New-Item -ItemType Directory -Force -Path $checkDir | Out-Null
    $libs = Get-ChildItem -LiteralPath $LibDirectory -Filter '*.jar' | Where-Object { $_.Name -notlike 'ruoyi-*' } | ForEach-Object FullName
    $classpath = (@($checkDir, 'RuoYi-Vue-master/ruoyi-system/target/classes', 'RuoYi-Vue-master/ruoyi-common/target/classes') + $libs) -join ';'
    $sources = @(
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/mapper/CrmDashboardMapper.java'
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/impl/CrmDashboardServiceImpl.java'
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/impl/CrmDashboardDetailServiceImpl.java'
        'RuoYi-Vue-master/ruoyi-system/src/test/java/com/ruoyi/system/service/impl/CrmPatchDashboardAndMojiadiCheck.java'
    )
    & javac -encoding UTF-8 -proc:none -cp $classpath -sourcepath 'RuoYi-Vue-master/ruoyi-system/src/main/java' -d $checkDir @sources
    if ($LASTEXITCODE -ne 0) { throw 'Patch dashboard targeted compilation failed' }
    if (-not $env:MYSQL_PWD) { throw 'Set MYSQL_PWD before running the temporary-table database check' }
    $mode = if ($MojiadiOnly) { '--mojiadi-only' } else { '--patch-only' }
    & java '-Dfile.encoding=UTF-8' -ea -cp $classpath com.ruoyi.system.service.impl.CrmPatchDashboardAndMojiadiCheck 'jdbc:mysql://localhost:3306/crm_db?useSSL=false&serverTimezone=Asia/Shanghai&allowPublicKeyRetrieval=true' root $mode
    if ($LASTEXITCODE -ne 0) { throw 'Patch dashboard check failed' }
} finally { Pop-Location }
