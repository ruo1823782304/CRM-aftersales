param([string]$LibDirectory = 'tmp/record-sort-check/lib')
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    & node scripts/check-current.cjs check_java_module_boundaries.py
    if ($LASTEXITCODE -ne 0) { throw 'Java module boundary check failed' }
    $outputDir = Join-Path $repo 'tmp/forecast-key-check'
    New-Item -ItemType Directory -Force -Path $outputDir | Out-Null
    $libs = Get-ChildItem -LiteralPath $LibDirectory -Filter '*.jar' |
        Where-Object { $_.Name -notlike 'ruoyi-*' } | ForEach-Object FullName
    $classpath = (@($outputDir, 'RuoYi-Vue-master/ruoyi-system/target/classes',
        'RuoYi-Vue-master/ruoyi-common/target/classes') + $libs) -join ';'
    & javac -encoding UTF-8 -proc:none -cp $classpath -sourcepath 'RuoYi-Vue-master/ruoyi-system/src/main/java' -d $outputDir `
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/impl/CrmForecastServiceImpl.java' `
        'RuoYi-Vue-master/ruoyi-system/src/test/java/com/ruoyi/system/service/impl/CrmForecastImportKeyTest.java'
    if ($LASTEXITCODE -ne 0) { throw 'Forecast key system-only compilation failed' }
    & java '-Dfile.encoding=UTF-8' -ea -cp $classpath com.ruoyi.system.service.impl.CrmForecastImportKeyTest
    if ($LASTEXITCODE -ne 0) { throw 'Forecast key regression failed' }
} finally { Pop-Location }
