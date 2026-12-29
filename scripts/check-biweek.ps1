param([string]$LibDirectory = 'tmp/record-sort-check/lib')
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    & node scripts/check-current.cjs check_java_module_boundaries.py
    if ($LASTEXITCODE -ne 0) { throw 'Java module boundary check failed' }
    & node scripts/check-biweek.cjs
    if ($LASTEXITCODE -ne 0) { throw 'Frontend biweek check failed' }
    $checkDir = Join-Path $repo 'tmp/biweek-check'
    New-Item -ItemType Directory -Force -Path $checkDir | Out-Null
    $libs = Get-ChildItem -LiteralPath $LibDirectory -Filter '*.jar' |
        Where-Object { $_.Name -notlike 'ruoyi-*' } | ForEach-Object FullName
    $classpath = (@($checkDir, 'RuoYi-Vue-master/ruoyi-system/target/classes', 'RuoYi-Vue-master/ruoyi-common/target/classes') + $libs) -join ';'
    & javac -encoding UTF-8 -proc:none -cp $classpath -sourcepath 'RuoYi-Vue-master/ruoyi-system/src/main/java' -d $checkDir @(
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/impl/CrmDashboardServiceImpl.java',
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/impl/CrmDashboardDetailServiceImpl.java',
        'RuoYi-Vue-master/ruoyi-system/src/test/java/com/ruoyi/system/service/impl/CrmBiWeekCheck.java'
    )
    if ($LASTEXITCODE -ne 0) { throw 'Biweek targeted compilation failed' }
    & java '-Dfile.encoding=UTF-8' -ea -cp $classpath com.ruoyi.system.service.impl.CrmBiWeekCheck
    if ($LASTEXITCODE -ne 0) { throw 'Backend biweek check failed' }
} finally { Pop-Location }
