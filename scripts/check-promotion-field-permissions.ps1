param([string]$LibDirectory = 'tmp/record-sort-check/lib')
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    & node scripts/check-current.cjs check_java_module_boundaries.py check-promotion-field-permissions.cjs
    if ($LASTEXITCODE -ne 0) { throw 'Promotion permission source checks failed' }
    $out = Join-Path $repo 'tmp/promotion-field-permissions-check'
    New-Item -ItemType Directory -Force -Path $out | Out-Null
    $libs = Get-ChildItem -LiteralPath $LibDirectory -Filter '*.jar' |
        Where-Object { $_.Name -notlike 'ruoyi-*' } | ForEach-Object FullName
    $cp = (@($out, 'RuoYi-Vue-master/ruoyi-system/target/classes', 'RuoYi-Vue-master/ruoyi-common/target/classes') + $libs) -join ';'
    $sources = @('domain/CrmBusinessPromotion.java', 'service/impl/CrmBusinessPromotionServiceImpl.java', 'utils/CrmRoleLevelUtils.java') |
        ForEach-Object { 'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/' + $_ }
    $sources += 'RuoYi-Vue-master/ruoyi-system/src/test/java/com/ruoyi/system/service/impl/CrmBusinessPromotionServiceImplTest.java'
    & javac -encoding UTF-8 -cp $cp -d $out @sources
    if ($LASTEXITCODE -ne 0) { throw 'Promotion permission system-only compilation failed' }
    & java '-Dfile.encoding=UTF-8' -ea -cp $cp com.ruoyi.system.service.impl.CrmBusinessPromotionServiceImplTest
    if ($LASTEXITCODE -ne 0) { throw 'Promotion permission regression failed' }
} finally { Pop-Location }
