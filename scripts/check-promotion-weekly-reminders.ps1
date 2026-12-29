param([string]$LibDirectory = 'tmp/record-sort-check/lib')
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    & node scripts/check-current.cjs check_java_module_boundaries.py check-data-validation-notice.cjs check-table-guides.cjs check-weekly-submit.cjs
    if ($LASTEXITCODE -ne 0) { throw 'Promotion weekly reminder source checks failed' }
    $out = Join-Path $repo 'tmp/promotion-weekly-reminders-check'
    New-Item -ItemType Directory -Force -Path $out | Out-Null
    $libs = Get-ChildItem -LiteralPath $LibDirectory -Filter '*.jar' |
        Where-Object { $_.Name -notlike 'ruoyi-*' } | ForEach-Object FullName
    $cp = (@($out, 'RuoYi-Vue-master/ruoyi-system/target/classes', 'RuoYi-Vue-master/ruoyi-common/target/classes') + $libs) -join ';'
    & javac -encoding UTF-8 -proc:none -cp $cp -sourcepath 'RuoYi-Vue-master/ruoyi-system/src/main/java' -d $out `
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/utils/CrmPromotionWeeklySubmission.java' `
        'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/service/impl/CrmWeeklyReportServiceImpl.java' `
        'RuoYi-Vue-master/ruoyi-system/src/test/java/com/ruoyi/system/utils/CrmPromotionWeeklySubmissionCheck.java'
    if ($LASTEXITCODE -ne 0) { throw 'Promotion weekly reminder system-only compilation failed' }
    & java '-Dfile.encoding=UTF-8' -ea -cp $cp com.ruoyi.system.utils.CrmPromotionWeeklySubmissionCheck
    if ($LASTEXITCODE -ne 0) { throw 'Promotion weekly reminder regression failed' }
} finally { Pop-Location }
