param([string]$LibDirectory = 'tmp/record-sort-check/lib')
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    $checkDir = Join-Path $repo 'tmp/login-timeout-check'
    $frameworkDir = Join-Path $checkDir 'framework'
    $adminDir = Join-Path $checkDir 'admin'
    New-Item -ItemType Directory -Force -Path $frameworkDir, $adminDir | Out-Null
    $libs = Join-Path (Resolve-Path -LiteralPath $LibDirectory).Path '*'
    $frameworkCp = (@($frameworkDir, 'RuoYi-Vue-master/ruoyi-framework/target/classes',
        'RuoYi-Vue-master/ruoyi-system/target/classes', 'RuoYi-Vue-master/ruoyi-common/target/classes', $libs)) -join ';'
    & javac -encoding UTF-8 -cp $frameworkCp -d $frameworkDir 'RuoYi-Vue-master/ruoyi-framework/src/main/java/com/ruoyi/framework/web/service/TokenService.java'
    if ($LASTEXITCODE -ne 0) { throw 'Framework-only token service compilation failed' }
    $adminCp = (@($adminDir, $frameworkCp, 'RuoYi-Vue-master/ruoyi-admin/target/classes')) -join ';'
    & javac -encoding UTF-8 -cp $adminCp -d $adminDir 'RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/framework/web/service/TokenServiceIdleTimeoutTest.java'
    if ($LASTEXITCODE -ne 0) { throw 'Login timeout test compilation failed' }
    & java '-Dfile.encoding=UTF-8' -ea -cp $adminCp com.ruoyi.framework.web.service.TokenServiceIdleTimeoutTest
    if ($LASTEXITCODE -ne 0) { throw 'Login timeout checks failed' }
} finally { Pop-Location }
