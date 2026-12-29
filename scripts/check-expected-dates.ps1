param([string]$LibDirectory = 'tmp/record-sort-check/lib')
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    & node scripts/check-current.cjs check_java_module_boundaries.py check-business-date-display.cjs
    if ($LASTEXITCODE -ne 0) { throw 'Expected date source checks failed' }
    $out = Join-Path $repo 'tmp/expected-date-check'
    $common = Join-Path $out 'common'
    $system = Join-Path $out 'system'
    $framework = Join-Path $out 'framework'
    $admin = Join-Path $out 'admin'
    New-Item -ItemType Directory -Force -Path $common, $system, $framework, $admin | Out-Null
    $libs = Get-ChildItem -LiteralPath $LibDirectory -Filter '*.jar' | Where-Object { $_.Name -notlike 'ruoyi-*' } | ForEach-Object FullName
    $cp = (@($common, 'RuoYi-Vue-master/ruoyi-common/target/classes') + $libs) -join ';'
    & javac -encoding UTF-8 -proc:none -cp $cp -d $common 'RuoYi-Vue-master/ruoyi-common/src/main/java/com/ruoyi/common/utils/poi/CrmExcelDates.java'
    if ($LASTEXITCODE -ne 0) { throw 'Common-only date compilation failed' }
    $cp = (@($system, $common, 'RuoYi-Vue-master/ruoyi-system/target/classes', 'RuoYi-Vue-master/ruoyi-common/target/classes') + $libs) -join ';'
    & javac -encoding UTF-8 -proc:none -cp $cp -sourcepath 'RuoYi-Vue-master/ruoyi-system/src/main/java' -d $system 'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/impl/CrmBusinessPromotionServiceImpl.java'
    if ($LASTEXITCODE -ne 0) { throw 'System-only date compilation failed' }
    $cp = (@($framework, $system, $common, 'RuoYi-Vue-master/ruoyi-framework/target/classes', 'RuoYi-Vue-master/ruoyi-system/target/classes', 'RuoYi-Vue-master/ruoyi-common/target/classes') + $libs) -join ';'
    & javac -encoding UTF-8 -proc:none -cp $cp -d $framework 'RuoYi-Vue-master/ruoyi-framework/src/main/java/com/ruoyi/framework/web/service/CrmEditBodyAdvice.java'
    if ($LASTEXITCODE -ne 0) { throw 'Framework-only date compilation failed' }
    $cp = (@($admin, $framework, $system, $common, 'RuoYi-Vue-master/ruoyi-admin/target/classes', 'RuoYi-Vue-master/ruoyi-framework/target/classes', 'RuoYi-Vue-master/ruoyi-system/target/classes', 'RuoYi-Vue-master/ruoyi-common/target/classes') + $libs) -join ';'
    & javac -encoding UTF-8 -proc:none -cp $cp -d $admin 'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmImportUtils.java' 'RuoYi-Vue-master/ruoyi-admin/src/main/java/com/ruoyi/controller/CrmBusinessPromotionController.java' 'RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/framework/web/service/CrmExpectedDateCheck.java' 'RuoYi-Vue-master/ruoyi-admin/src/test/java/com/ruoyi/framework/web/service/CrmHttpBusinessDateCheck.java'
    if ($LASTEXITCODE -ne 0) { throw 'Admin-only date compilation failed' }
    & java '-Dfile.encoding=UTF-8' -ea -cp $cp com.ruoyi.framework.web.service.CrmExpectedDateCheck
    if ($LASTEXITCODE -ne 0) { throw 'Expected date regression failed' }
    & java '-Dfile.encoding=UTF-8' -ea -cp $cp com.ruoyi.framework.web.service.CrmHttpBusinessDateCheck
    if ($LASTEXITCODE -ne 0) { throw 'HTTP business date regression failed' }
} finally { Pop-Location }
