param([string]$LibDirectory = 'tmp/record-sort-check/lib')
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    & node scripts/check-current.cjs check_java_module_boundaries.py
    if ($LASTEXITCODE -ne 0) { throw 'Java module boundary check failed' }
    $out = Join-Path $repo 'tmp/operation-log-check'
    New-Item -ItemType Directory -Force -Path $out | Out-Null
    $libs = Get-ChildItem -LiteralPath $LibDirectory -Filter '*.jar' |
        Where-Object { $_.Name -notlike 'ruoyi-*' } | ForEach-Object FullName
    $classpath = (@($out, 'RuoYi-Vue-master/ruoyi-framework/target/classes',
        'RuoYi-Vue-master/ruoyi-system/target/classes', 'RuoYi-Vue-master/ruoyi-common/target/classes') + $libs) -join ';'
    & javac -encoding UTF-8 -proc:none -cp $classpath -d $out `
        'RuoYi-Vue-master/ruoyi-framework/src/main/java/com/ruoyi/framework/aspectj/CrmFallbackOperationLogAspect.java' `
        'RuoYi-Vue-master/ruoyi-framework/src/test/java/com/ruoyi/framework/aspectj/CrmFallbackOperationLogAspectTest.java'
    if ($LASTEXITCODE -ne 0) { throw 'Framework isolated compilation failed' }
    & java '-Dfile.encoding=UTF-8' -ea -cp $classpath com.ruoyi.framework.aspectj.CrmFallbackOperationLogAspectTest
    if ($LASTEXITCODE -ne 0) { throw 'Operation log regression failed' }
} finally { Pop-Location }
