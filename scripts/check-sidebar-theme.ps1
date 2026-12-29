param([string]$LibDirectory = 'tmp/record-sort-check/lib')
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    & node scripts/check-current.cjs check_java_module_boundaries.py
    if ($LASTEXITCODE -ne 0) { throw 'Java module boundary check failed' }
    $checkDir = Join-Path $repo 'tmp/sidebar-theme-check'
    $systemDir = Join-Path $checkDir 'system'
    $adminDir = Join-Path $checkDir 'admin'
    New-Item -ItemType Directory -Force -Path $systemDir, $adminDir | Out-Null
    $libs = Get-ChildItem -LiteralPath $LibDirectory -Filter '*.jar' | Where-Object { $_.Name -notlike 'ruoyi-*' } | ForEach-Object FullName
    $systemCp = (@($systemDir, 'RuoYi-Vue-master/ruoyi-system/target/classes', 'RuoYi-Vue-master/ruoyi-common/target/classes') + $libs) -join ';'
    & javac -encoding UTF-8 -cp $systemCp -d $systemDir `
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/ISysConfigService.java' `
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/impl/SysConfigServiceImpl.java'
    if ($LASTEXITCODE -ne 0) { throw 'System-only configuration compilation failed' }
    $adminCp = (@($adminDir, $systemDir, 'RuoYi-Vue-master/ruoyi-admin/target/classes',
        'RuoYi-Vue-master/ruoyi-framework/target/classes', 'RuoYi-Vue-master/ruoyi-system/target/classes',
        'RuoYi-Vue-master/ruoyi-common/target/classes') + $libs) -join ';'
    & javac -encoding UTF-8 -cp $adminCp -d $adminDir `
        'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmAppearanceController.java' `
        'RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/controller/CrmSidebarThemeCheck.java'
    if ($LASTEXITCODE -ne 0) { throw 'Admin appearance compilation failed' }
    & java '-Dfile.encoding=UTF-8' -ea -cp $adminCp com.ruoyi.system.controller.CrmSidebarThemeCheck
    if ($LASTEXITCODE -ne 0) { throw 'Sidebar theme checks failed' }
} finally { Pop-Location }
