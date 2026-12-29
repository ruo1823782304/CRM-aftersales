$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    $out = 'tmp/bid-reconciliation-check'
    New-Item -ItemType Directory -Force -Path $out | Out-Null
    $modules = @('ruoyi-system', 'ruoyi-common') | ForEach-Object { "RuoYi-Vue-master/$_/target/classes" }
    $libraries = Get-ChildItem -LiteralPath 'tmp/record-sort-check/lib' -Filter '*.jar' | Where-Object { $_.Name -notlike 'ruoyi-*' } | ForEach-Object FullName
    $classpath = (@($out) + $modules + $libraries) -join ';'
    $system = 'RuoYi-Vue-master/ruoyi-system/src/main/java/com/ruoyi/system/'
    $sources = @('domain/CrmBusinessLead.java', 'domain/CrmBidInfo.java', 'service/impl/CrmBusinessLeadServiceImpl.java', 'service/impl/CrmBidInfoServiceImpl.java') |
        ForEach-Object { $system + $_ }
    $sources += 'RuoYi-Vue-master/ruoyi-system/src/test/java/com/ruoyi/system/service/impl/CrmBusinessLeadServiceImplTest.java'
    & javac -encoding UTF-8 -proc:none -cp $classpath -sourcepath 'RuoYi-Vue-master/ruoyi-system/src/main/java' -d $out @sources
    if ($LASTEXITCODE -ne 0) { throw 'Bid reconciliation targeted compilation failed' }
    & java '-Dfile.encoding=UTF-8' -ea -cp $classpath com.ruoyi.system.service.impl.CrmBusinessLeadServiceImplTest --bid-reconciliation
    if ($LASTEXITCODE -ne 0) { throw 'Bid reconciliation checks failed' }
} finally { Pop-Location }
