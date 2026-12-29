param([switch]$Database)
$ErrorActionPreference = 'Stop'
$repo = Split-Path $PSScriptRoot -Parent
Push-Location $repo
try {
    # 打包取得当前依赖；main 自检不依赖测试框架。
    & mvn -f (Join-Path $repo 'RuoYi-Vue-master/pom.xml') -pl ruoyi-admin -am package '-DskipTests'
    if ($LASTEXITCODE -ne 0) { throw 'Backend build failed' }
    $checkDir = Join-Path $repo ('tmp/service-check-' + [guid]::NewGuid().ToString('N'))
    $libDir = Join-Path $checkDir 'lib'
    New-Item -ItemType Directory -Path $libDir -Force | Out-Null
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $jar = [System.IO.Compression.ZipFile]::OpenRead((Join-Path $repo 'RuoYi-Vue-master/ruoyi-admin/target/ruoyi-admin.jar'))
    try {
        foreach ($entry in $jar.Entries) {
            if ($entry.FullName.StartsWith('BOOT-INF/lib/') -and $entry.Name.EndsWith('.jar')) {
                [System.IO.Compression.ZipFileExtensions]::ExtractToFile($entry, (Join-Path $libDir $entry.Name), $true)
            }
        }
    } finally { $jar.Dispose() }
    $classpath = "RuoYi-Vue-master/ruoyi-system/target/test-classes;RuoYi-Vue-master/ruoyi-system/target/classes;RuoYi-Vue-master/ruoyi-common/target/classes;$libDir/*"
    $checks = @('utils.CrmCustomerServiceTaskPlannerTest', 'service.impl.CrmCustomerServiceTaskServiceTest',
        'service.impl.CrmCustomerServiceDoneServiceImplTest', 'service.impl.CrmDispatchServiceImplTest')
    if ($Database) { $checks += 'service.impl.CrmCustomerServiceDatabaseTest' }
    foreach ($check in $checks) {
        & java '-Dfile.encoding=UTF-8' -cp $classpath "com.ruoyi.system.$check"
        if ($LASTEXITCODE -ne 0) { throw "Check failed: $check" }
    }
    Write-Output 'Customer service checks passed'
} finally { Pop-Location }
